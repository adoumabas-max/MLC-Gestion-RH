package cm.mlc.rh.web;

import cm.mlc.rh.domain.Discipline;
import cm.mlc.rh.security.AccountAccess;
import cm.mlc.rh.repository.*;
import cm.mlc.rh.service.AuditService;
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

/** W4 — Discipline (Art. 29 CT : règlement intérieur ; mise à pied ≤ 8 jours). */
@Controller
@PreAuthorize("@accountAccess.autorise(authentication, 'DRH,MANAGER,AUDITEUR')")
@RequestMapping("/discipline")
public class DisciplineController {

    private final DisciplineRepository disciplines;
    private final SalarieRepository salaries;
    private final AuditService audit;

    public DisciplineController(DisciplineRepository disciplines, SalarieRepository salaries, AuditService audit) {
        this.disciplines = disciplines; this.salaries = salaries; this.audit = audit;
    }

    @GetMapping
    public String liste(Model model) {
        var ids = AccountAccess.idsMlc(salaries);
        model.addAttribute("disciplines", ids.isEmpty() ? java.util.List.of() : disciplines.findBySalarieIdIn(ids));
        model.addAttribute("salaries", AccountAccess.salariesMlc(salaries).stream().filter(s -> "Actif".equals(s.getStatut())).toList());
        return "discipline/wizard";
    }

    private static final Set<String> SANCTIONS = Set.of("Avertissement écrit", "Blâme", "Mise à pied (≤ 8 jours)", "Licenciement");

    @PostMapping
    @PreAuthorize("@accountAccess.autorise(authentication, 'DRH,MANAGER')")
    @Transactional
    public String enregistrer(@RequestParam Long salarieId, @RequestParam String dateFaits,
                              @RequestParam String motif, @RequestParam(required = false) String reponse,
                              @RequestParam String sanction, Principal principal) {
        if (principal == null) throw new AccessDeniedException("Compte requis");
        if (salarieId == null || motif == null || motif.isBlank() || sanction == null || !SANCTIONS.contains(sanction))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Salarié, motif et sanction requis");
        if (salaries.findById(salarieId).filter(s -> "MLC".equals(s.getSociete()) && "Actif".equals(s.getStatut())).isEmpty())
            throw new AccessDeniedException("Salarié inaccessible");
        LocalDate date;
        try {
            if (dateFaits == null) throw new DateTimeParseException("Date manquante", "", 0);
            date = LocalDate.parse(dateFaits);
        } catch (DateTimeParseException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Date des faits invalide");
        }
        Discipline d = new Discipline();
        d.setSalarieId(salarieId); d.setDateFaits(date);
        d.setMotif(motif); d.setReponse(reponse); d.setSanction(sanction);
        disciplines.save(d);
        audit.tracer(principal.getName(),
                "Sanction disciplinaire (W4)", sanction, "MLC");
        return "redirect:/discipline";
    }
}
