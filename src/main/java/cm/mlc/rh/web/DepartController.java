package cm.mlc.rh.web;

import cm.mlc.rh.domain.Depart;
import cm.mlc.rh.security.AccountAccess;
import cm.mlc.rh.domain.Salarie;
import cm.mlc.rh.repository.*;
import cm.mlc.rh.service.AuditService;
import cm.mlc.rh.service.DepartService;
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

/** W5 — Départ / licenciement (préavis arrêté 016/MTPS, indemnité Art. 37). */
@Controller
@PreAuthorize("@accountAccess.autorise(authentication, 'DRH,PAIE,AUDITEUR')")
@RequestMapping("/departs")
public class DepartController {

    private final DepartRepository departs;
    private final SalarieRepository salaries;
    private final ContratRepository contrats;
    private final DepartService service;
    private final AuditService audit;

    public DepartController(DepartRepository departs, SalarieRepository salaries,
                            ContratRepository contrats, DepartService service, AuditService audit) {
        this.departs = departs; this.salaries = salaries; this.contrats = contrats;
        this.service = service; this.audit = audit;
    }

    private static final Set<String> MOTIFS = Set.of("Licenciement (motif personnel)",
            "Licenciement (motif économique)", "Démission", "Fin de CDD", "Licenciement (Faute lourde)");

    private Salarie salarieActif(Long id, String motif, boolean verrou) {
        if (id == null || motif == null || !MOTIFS.contains(motif))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Salarié et motif de départ requis");
        return (verrou ? salaries.verrouillerParId(id) : salaries.findById(id)).filter(s -> "MLC".equals(s.getSociete()) && "Actif".equals(s.getStatut()))
                .orElseThrow(() -> new AccessDeniedException("Salarié inaccessible"));
    }

    @GetMapping
    public String liste(Model model) {
        var ids = AccountAccess.idsMlc(salaries);
        model.addAttribute("departs", ids.isEmpty() ? java.util.List.of() : departs.findBySalarieIdIn(ids));
        model.addAttribute("salaries", AccountAccess.salariesMlc(salaries).stream().filter(x -> "Actif".equals(x.getStatut())).toList());
        return "departs/wizard";
    }

    @PostMapping("/calculer")
    @PreAuthorize("@accountAccess.autorise(authentication, 'DRH')")
    public String calculer(@RequestParam Long salarieId, @RequestParam String motif, Model model) {
        Salarie s = salarieActif(salarieId, motif, false);
        model.addAttribute("droits", service.calculer(s, motif));
        model.addAttribute("salarie", s);
        model.addAttribute("motif", motif);
        var ids = AccountAccess.idsMlc(salaries);
        model.addAttribute("departs", ids.isEmpty() ? java.util.List.of() : departs.findBySalarieIdIn(ids));
        model.addAttribute("salaries", AccountAccess.salariesMlc(salaries).stream().filter(x -> "Actif".equals(x.getStatut())).toList());
        return "departs/wizard";
    }

    @PostMapping("/valider")
    @PreAuthorize("@accountAccess.autorise(authentication, 'DRH')")
    @Transactional
    public String valider(@RequestParam Long salarieId, @RequestParam String motif,
                          @RequestParam String dateDepart, Principal principal) {
        if (principal == null) throw new AccessDeniedException("Compte requis");
        Salarie s = salarieActif(salarieId, motif, true);
        LocalDate date;
        try {
            if (dateDepart == null) throw new DateTimeParseException("Date manquante", "", 0);
            date = LocalDate.parse(dateDepart);
        } catch (DateTimeParseException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date de départ invalide");
        }
        if (s.getEmbauche() == null || date.isBefore(s.getEmbauche()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date de départ antérieure à l’embauche ou embauche inconnue");
        // Le calcul existant est établi à la date du jour. Pas de clôture anticipée/rétroactive.
        if (!date.equals(LocalDate.now(java.time.ZoneId.of("Africa/Douala"))))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Départ à une autre date : recette métier préalable requise");
        var dr = service.calculer(s, motif);
        Depart d = new Depart();
        d.setSalarieId(salarieId); d.setDateDepart(date);
        d.setMotif(motif); d.setIndemnite(dr.total());
        departs.save(d);
        s.setStatut("Sorti"); salaries.save(s);
        contrats.findBySalarieId(salarieId).forEach(c -> { c.setStatut("Clôturé"); contrats.save(c); });
        audit.tracer(principal.getName(),
                "Départ validé (W5)", motif + " — " + dr.total() + " FCFA", s.getSociete());
        return "redirect:/departs";
    }
}
