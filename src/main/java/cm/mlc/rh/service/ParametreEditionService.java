package cm.mlc.rh.service;

import cm.mlc.rh.domain.Parametre;
import cm.mlc.rh.security.AccountAccess;
import cm.mlc.rh.repository.ParametreRepository;
import cm.mlc.rh.repository.UtilisateurRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Map;

/** Point d'entrée interne, sans endpoint HTTP ; base et comptes MLC dédiés. */
@Service
public class ParametreEditionService {
    private final ParametreRepository repo;
    private final UtilisateurRepository users;
    private final AuditService audit;

    public ParametreEditionService(ParametreRepository repo, UtilisateurRepository users, AuditService audit) {
        this.repo = repo; this.users = users; this.audit = audit;
    }

    @PreAuthorize("hasRole('DRH')")
    @Transactional
    public void ajouterVersion(Parametres p, LocalDate date, String referenceValidation) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || AccountAccess.compteDemo(auth.getName()) || auth.getAuthorities().stream()
                .noneMatch(a -> "ROLE_DRH".equals(a.getAuthority()))
                || users.findByLogin(auth.getName()).filter(u -> "MLC".equals(u.getSociete()) && !AccountAccess.compteDemo(u.getLogin())
                        && "DRH".equals(u.getRole())).isEmpty()) {
            throw new AccessDeniedException("Accès M15 refusé");
        }
        if (date == null || !date.isAfter(ParametreService.aujourdHui()) || date.getDayOfMonth() != 1
                || referenceValidation == null
                || referenceValidation.isBlank() || referenceValidation.length() > 200
                || referenceValidation.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Premier jour d’un mois futur et référence de validation requis");
        }
        Map<String, String> v = ParametresCodec.encoder(p);
        ParametresCodec.decoder(v); // refuser le jeu entier avant toute écriture
        if (!repo.findByDateEffet(date).isEmpty()) throw new IllegalStateException("Date M15 déjà versionnée");
        var lignes = new ArrayList<Parametre>();
        v.forEach((cle, valeur) -> {
            Parametre ligne = new Parametre();
            ligne.setCle(cle); ligne.setValeur(valeur); ligne.setDateEffet(date);
            lignes.add(ligne);
        });
        // La contrainte unique (cle,date_effet) arbitre les créations concurrentes.
        repo.saveAllAndFlush(lignes);
        audit.tracer(auth.getName(), "M15 — Version complète", "Date=" + date
                + " ; validation=" + referenceValidation + " ; paramètres=" + v.size(), "MLC");
    }
}
