package cm.mlc.rh.web;

import cm.mlc.rh.domain.Poste;
import cm.mlc.rh.repository.PosteRepository;
import cm.mlc.rh.repository.UtilisateurRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;

@Controller
@RequestMapping("/postes")
public class PosteController {
    private static final String SOCIETE = "MLC";
    private final PosteRepository repo;
    private final UtilisateurRepository utilisateurs;
    public PosteController(PosteRepository repo, UtilisateurRepository utilisateurs) {
        this.repo = repo;
        this.utilisateurs = utilisateurs;
    }

    // Ne jamais déduire la société d'un paramètre HTTP ni d'un rôle de session.
    private void verifierCompte(Principal principal, String... roles) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            throw new AccessDeniedException("Accès refusé");
        }
        var compte = utilisateurs.findByLogin(principal.getName())
                .filter(u -> SOCIETE.equals(u.getSociete()))
                .orElseThrow(() -> new AccessDeniedException("Accès refusé"));
        if (roles.length > 0 && java.util.Arrays.stream(roles).noneMatch(r -> r.equals(compte.getRole()))) {
            throw new AccessDeniedException("Accès refusé");
        }
    }

    @GetMapping
    public String liste(Model model, Principal principal) {
        verifierCompte(principal);
        model.addAttribute("postes", repo.findBySociete(SOCIETE));
        return "postes/list";
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('DRH','MANAGER')")
    public String ajouter(@RequestParam String intitule, @RequestParam(required=false) String service,
                          @RequestParam(required=false) String categorie, Principal principal) {
        verifierCompte(principal, "DRH", "MANAGER");
        Poste p = new Poste(); p.setSociete(SOCIETE); p.setIntitule(intitule);
        p.setService(service); p.setCategorie(categorie); repo.save(p);
        return "redirect:/postes";
    }

    @PostMapping("/{id}/supprimer")
    @PreAuthorize("hasRole('DRH')")
    public String supprimer(@PathVariable Long id, Principal principal) {
        verifierCompte(principal, "DRH");
        if (repo.supprimerDansSociete(id, SOCIETE) != 1) {
            // Même réponse si l'identifiant est absent ou appartient à une autre société.
            throw new AccessDeniedException("Accès refusé");
        }
        return "redirect:/postes";
    }
}
