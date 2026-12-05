package cm.mlc.rh.web;

import cm.mlc.rh.domain.Conge;
import cm.mlc.rh.security.AccountAccess;
import cm.mlc.rh.repository.*;
import cm.mlc.rh.service.AuditService;
import cm.mlc.rh.service.CongeService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Set;

/** W3 — Congés (Art. 89 acquisition 1,5 j/mois ; Art. 84 maternité 14 semaines). */
@Controller
@PreAuthorize("@accountAccess.autorise(authentication, 'DRH,MANAGER,AUDITEUR')")
@RequestMapping("/conges")
public class CongeController {

    private final CongeRepository conges;
    private final SalarieRepository salaries;
    private final CongeService service;
    private final AuditService audit;

    public CongeController(CongeRepository conges, SalarieRepository salaries,
                           CongeService service, AuditService audit) {
        this.conges = conges; this.salaries = salaries; this.service = service; this.audit = audit;
    }

    @GetMapping
    public String liste(Model model) {
        var ids = AccountAccess.idsMlc(salaries);
        model.addAttribute("conges", ids.isEmpty() ? java.util.List.of() : conges.findBySalarieIdIn(ids));
        model.addAttribute("salaries", AccountAccess.salariesMlc(salaries).stream().filter(s -> "Actif".equals(s.getStatut())).toList());
        model.addAttribute("solde", null);
        return "conges/wizard";
    }

    @GetMapping("/solde")
    @ResponseBody
    public int solde(@RequestParam Long salarieId) {
        if (salaries.findById(salarieId).filter(s -> "MLC".equals(s.getSociete())).isEmpty())
            throw new AccessDeniedException("Salarié inaccessible");
        return service.solde(salarieId);
    }

    private static final Set<String> TYPES = Set.of("Congé annuel", "Maternité (14 sem.)", "Absence exceptionnelle");

    @PostMapping
    @PreAuthorize("@accountAccess.autorise(authentication, 'DRH,MANAGER')")
    @Transactional
    public String valider(@RequestParam Long salarieId, @RequestParam String type,
                          @RequestParam String debut, @RequestParam int jours, Principal principal) {
        if (principal == null) throw new AccessDeniedException("Compte requis");
        if (salarieId == null || type == null || !TYPES.contains(type) || jours <= 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Salarié, type et durée positive requis");
        if (salaries.verrouillerParId(salarieId).filter(s -> "MLC".equals(s.getSociete()) && "Actif".equals(s.getStatut())).isEmpty())
            throw new AccessDeniedException("Salarié inaccessible");
        LocalDate date;
        try {
            if (debut == null) throw new DateTimeParseException("Date manquante", "", 0);
            date = LocalDate.parse(debut);
        } catch (DateTimeParseException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date de début invalide");
        }
        // Refus conservatoire des congés annuels anticipés, en attente du visa RH.
        // Le verrou du salarié sérialise les demandes concurrentes.
        if ("Congé annuel".equals(type) && jours > service.solde(salarieId))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solde de congés annuels insuffisant");
        Conge c = new Conge();
        c.setSalarieId(salarieId); c.setType(type);
        c.setDebut(date); c.setJours(jours); c.setStatut("Validé");
        conges.save(c);
        audit.tracer(principal.getName(),
                "Congé validé (W3)", type + " — " + jours + " j", "MLC");
        return "redirect:/conges";
    }
}
