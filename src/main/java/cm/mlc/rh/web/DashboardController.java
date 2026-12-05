package cm.mlc.rh.web;

import cm.mlc.rh.repository.*;
import cm.mlc.rh.service.*;
import cm.mlc.rh.security.AccountAccess;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
@PreAuthorize("@accountAccess.autorise(authentication, 'DRH,PAIE,MANAGER,AUDITEUR')")
public class DashboardController {

    private final SalarieRepository salaries;
    private final BulletinRepository bulletins;
    private final PaieService paie;

    public DashboardController(SalarieRepository salaries, BulletinRepository bulletins, PaieService paie) {
        this.salaries = salaries; this.bulletins = bulletins; this.paie = paie;
    }

    @GetMapping({"/", "/dashboard"})
    public String dashboard(Model model) {
        var tous = AccountAccess.salariesMlc(salaries);
        var actifs = tous.stream().filter(s -> "Actif".equals(s.getStatut())).toList();
        var ids = tous.stream().map(cm.mlc.rh.domain.Salarie::getId).filter(java.util.Objects::nonNull).toList();
        long masse = actifs.stream().mapToLong(s -> s.getSalaireBase() == null ? 0 : s.getSalaireBase()).sum();
        long cout = actifs.stream().mapToLong(s -> paie.calculer(s.getSalaireBase()).coutEmployeur()).sum();
        // Auto-test paie (cas de référence)
        PaieResult ref = paie.calculer(350_000);
        boolean conforme = ref.netAPayer() == 302_792 && ref.coutEmployeur() == 406_700;

        model.addAttribute("nbActifs", actifs.size());
        model.addAttribute("masse", masse);
        model.addAttribute("cout", cout);
        model.addAttribute("nbBulletins", ids.isEmpty() ? 0L : bulletins.countBySalarieIdIn(ids));
        model.addAttribute("conforme", conforme);
        model.addAttribute("refNet", ref.netAPayer());
        model.addAttribute("refCout", ref.coutEmployeur());
        return "dashboard";
    }
}
