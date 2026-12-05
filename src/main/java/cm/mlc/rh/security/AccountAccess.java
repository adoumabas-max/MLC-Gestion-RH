package cm.mlc.rh.security;

import cm.mlc.rh.domain.Bulletin;
import cm.mlc.rh.domain.Salarie;
import cm.mlc.rh.repository.BulletinRepository;
import cm.mlc.rh.repository.SalarieRepository;
import cm.mlc.rh.repository.UtilisateurRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

/** Périmètre MLC : le rôle courant et la société du compte priment sur le rôle de session/JWT. */
@Component("accountAccess")
public class AccountAccess {
    private static final String MLC = "MLC";
    private final UtilisateurRepository comptes;

    public AccountAccess(UtilisateurRepository comptes) { this.comptes = comptes; }

    public boolean autorise(Authentication auth, String roles) {
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null
                || auth.getName().isBlank() || roles == null || roles.isBlank()) return false;
        return comptes.findByLogin(auth.getName())
                .filter(u -> MLC.equals(u.getSociete()) && u.getRole() != null
                        && Arrays.asList(roles.split(",")).contains(u.getRole())
                        && auth.getAuthorities().stream().anyMatch(a -> ("ROLE_" + u.getRole()).equals(a.getAuthority())))
                .isPresent();
    }

    /** Vérification Java exacte même si la collation SQL ignore la casse du code société. */
    public static List<Salarie> salariesMlc(SalarieRepository salaries) {
        return salaries.findBySociete(MLC).stream().filter(s -> MLC.equals(s.getSociete())).toList();
    }

    /** Le bulletin n'a pas de société : ne sélectionner que les identifiants des salariés MLC. */
    public static List<Bulletin> bulletinsMlc(BulletinRepository bulletins, SalarieRepository salaries) {
        List<Long> ids = salariesMlc(salaries).stream().map(Salarie::getId).toList();
        return ids.isEmpty() ? List.of() : bulletins.findBySalarieIdIn(ids);
    }
}
