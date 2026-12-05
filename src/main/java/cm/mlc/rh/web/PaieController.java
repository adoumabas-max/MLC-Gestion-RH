package cm.mlc.rh.web;

import cm.mlc.rh.domain.Bulletin;
import cm.mlc.rh.security.AccountAccess;
import cm.mlc.rh.domain.Salarie;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import cm.mlc.rh.repository.*;
import cm.mlc.rh.service.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.UUID;

/** Wizard de paie W2 (simplifié) : sélection salarié -> calcul -> validation/bulletin. */
@Controller
@PreAuthorize("@accountAccess.autorise(authentication, 'DRH,PAIE,AUDITEUR')")
@RequestMapping("/paie")
public class PaieController {

    private final SalarieRepository salaries;
    private final BulletinRepository bulletins;
    private final PaieService paie;
    private final AuditService audit;
    private final TempsRepository temps;

    public PaieController(SalarieRepository salaries, BulletinRepository bulletins,
                          PaieService paie, AuditService audit, TempsRepository temps) {
        this.salaries = salaries; this.bulletins = bulletins; this.paie = paie;
        this.audit = audit; this.temps = temps;
    }

    /** Majoration HS pointée en M12 pour ce salarié et cette période (0 si aucun pointage). */
    private long majorationHS(Long salarieId, String periode) {
        return temps.findBySalarieIdAndPeriode(salarieId, periode)
                .map(t -> t.getMontant() == null ? 0L : t.getMontant()).orElse(0L);
    }

    @GetMapping
    public String liste(Model model) {
        model.addAttribute("bulletins", AccountAccess.bulletinsMlc(bulletins, salaries));
        model.addAttribute("salaries", AccountAccess.salariesMlc(salaries).stream().filter(x -> "Actif".equals(x.getStatut())).toList());
        return "paie/wizard";
    }

    private static final String SIMULATION = PaieController.class.getName() + ".simulation";
    private record Simulation(String id, String acteur, Long salarieId, String periode,
            long salaireBase, long primesImposables, long primesNonImposables,
            long hsDemandee, long hsEffective, PaieService.CalculVersionne calcul) {}

    private Salarie salarieMlc(Long id) {
        return salaries.findById(id).filter(s -> "MLC".equals(s.getSociete()) && "Actif".equals(s.getStatut()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Salarié indisponible"));
    }

    private YearMonth periodeValide(String periode) {
        if (periode == null || !periode.matches("[0-9]{4}-(0[1-9]|1[0-2])") || periode.startsWith("0000"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Période AAAA-MM requise");
        return YearMonth.parse(periode);
    }

    private String acteur(Principal principal) {
        if (principal == null) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return principal.getName();
    }

    @PostMapping("/calculer")
    @PreAuthorize("@accountAccess.autorise(authentication, 'DRH,PAIE')")
    public String calculer(@RequestParam Long salarieId, @RequestParam String periode,
                           @RequestParam(defaultValue = "0") long primesImposables,
                           @RequestParam(defaultValue = "0") long primesNonImposables,
                           @RequestParam(defaultValue = "0") long majorationsHS, Model model,
                           Principal principal, HttpSession session) {
        session.removeAttribute(SIMULATION);
        String acteur = acteur(principal);
        YearMonth mois = periodeValide(periode);
        var s = salarieMlc(salarieId);
        long hsEffective = majorationsHS == 0 ? majorationHS(salarieId, periode) : majorationsHS;
        var calcul = paie.calculerPourPeriode(mois, s.getSalaireBase(), primesImposables, primesNonImposables, hsEffective);
        var simulation = new Simulation(UUID.randomUUID().toString(), acteur, salarieId, periode,
                s.getSalaireBase(), primesImposables, primesNonImposables, majorationsHS, hsEffective, calcul);
        session.setAttribute(SIMULATION, simulation);
        PaieResult r = calcul.resultat();
        model.addAttribute("simulationId", simulation.id());
        model.addAttribute("salarie", s);
        model.addAttribute("majorationsHS", hsEffective);
        model.addAttribute("r", r);
        model.addAttribute("periode", periode);
        model.addAttribute("salaries", AccountAccess.salariesMlc(salaries).stream().filter(x -> "Actif".equals(x.getStatut())).toList());
        model.addAttribute("bulletins", AccountAccess.bulletinsMlc(bulletins, salaries));
        return "paie/wizard";
    }

    // Le bulletin et sa trace doivent être validés ou annulés ensemble.
    @Transactional
    @PostMapping("/valider")
    @PreAuthorize("@accountAccess.autorise(authentication, 'DRH,PAIE')")
    public String valider(@RequestParam Long salarieId, @RequestParam String periode,
                          @RequestParam String simulationId, Principal principal, HttpSession session) {
        String acteur = acteur(principal);
        YearMonth mois = periodeValide(periode);
        if (!(session.getAttribute(SIMULATION) instanceof Simulation sim)
                || !sim.id().equals(simulationId) || !sim.acteur().equals(acteur)
                || !sim.salarieId().equals(salarieId) || !sim.periode().equals(periode))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Relancer la simulation");
        var s = salarieMlc(salarieId);
        long hs = sim.hsDemandee() == 0 ? majorationHS(salarieId, periode) : sim.hsDemandee();
        if (s.getSalaireBase() != sim.salaireBase() || hs != sim.hsEffective())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Données modifiées : relancer la simulation");
        var calcul = paie.calculerPourPeriode(mois, s.getSalaireBase(), sim.primesImposables(), sim.primesNonImposables(), hs);
        if (!calcul.equals(sim.calcul()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Calcul modifié : relancer la simulation");
        PaieResult r = calcul.resultat();
        Bulletin b = new Bulletin();
        b.setSalarieId(salarieId); b.setPeriode(periode);
        b.setSbt(r.sbt()); b.setPvidSal(r.pvidSal()); b.setIrpp(r.irpp()); b.setCac(r.cac());
        b.setCfcSal(r.cfcSal()); b.setRav(r.rav()); b.setTdl(r.tdl());
        b.setTotalRetenues(r.totalRetenues()); b.setNetAPayer(r.netAPayer());
        b.setPvidPat(r.pvidPat()); b.setAllocFam(r.allocFam()); b.setAccident(r.accident());
        b.setCfcPat(r.cfcPat()); b.setFne(r.fne()); b.setTotalPatronal(r.totalPatronal());
        b.setCoutEmployeur(r.coutEmployeur()); b.setValideLe(LocalDateTime.now());
        bulletins.save(b);
        audit.tracer(acteur, "Paie validée (W2)", "Période " + periode + " — " + s.getMatricule()
                + " ; base=" + sim.salaireBase() + " ; primesImposables=" + sim.primesImposables()
                + " ; primesNonImposables=" + sim.primesNonImposables() + " ; HS=" + hs
                + " ; M15=" + calcul.empreinteM15(), s.getSociete());
        return "redirect:/paie";
    }
}
