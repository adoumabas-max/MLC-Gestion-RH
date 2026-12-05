package cm.mlc.rh.web;

import cm.mlc.rh.domain.Poste;
import cm.mlc.rh.domain.Utilisateur;
import cm.mlc.rh.repository.PosteRepository;
import cm.mlc.rh.repository.UtilisateurRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.ui.ExtendedModelMap;

import java.security.Principal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PosteCompanyAccessTest {
    private final PosteRepository postes = mock(PosteRepository.class);
    private final UtilisateurRepository utilisateurs = mock(UtilisateurRepository.class);
    private final PosteController controller = new PosteController(postes, utilisateurs);
    private final Principal principal = () -> "fixture";

    @BeforeEach
    void compteMlc() { compte("MLC", "DRH"); }

    private void compte(String societe, String role) {
        var u = new Utilisateur();
        u.setLogin("fixture"); u.setSociete(societe); u.setRole(role);
        when(utilisateurs.findByLogin("fixture")).thenReturn(Optional.of(u));
    }

    @Test
    void listeUniquementMlc() {
        var p = new Poste(); p.setSociete("MLC");
        when(postes.findBySociete("MLC")).thenReturn(List.of(p));
        var model = new ExtendedModelMap();
        assertEquals("postes/list", controller.liste(model, principal));
        assertEquals(List.of(p), model.get("postes"));
        verify(postes).findBySociete("MLC");
        verifyNoMoreInteractions(postes);
    }

    @Test
    void compteExterieurRefuseAvantTouteOperation() {
        compte("AUTRE", "DRH");
        assertThrows(AccessDeniedException.class, () -> controller.liste(new ExtendedModelMap(), principal));
        assertThrows(AccessDeniedException.class, () -> controller.ajouter("P", null, null, principal));
        assertThrows(AccessDeniedException.class, () -> controller.supprimer(1L, principal));
        verifyNoInteractions(postes);
    }

    @Test
    void compteAbsentOuSocieteIndefinieRefuses() {
        when(utilisateurs.findByLogin("fixture")).thenReturn(Optional.empty());
        assertThrows(AccessDeniedException.class, () -> controller.liste(new ExtendedModelMap(), principal));
        compte(null, "DRH");
        assertThrows(AccessDeniedException.class, () -> controller.liste(new ExtendedModelMap(), principal));
        compte("", "DRH");
        assertThrows(AccessDeniedException.class, () -> controller.liste(new ExtendedModelMap(), principal));
        assertThrows(AccessDeniedException.class, () -> controller.liste(new ExtendedModelMap(), null));
        verifyNoInteractions(postes);
    }

    @Test
    void roleActuelContrôleLesEcritures() {
        compte("MLC", "SALARIE");
        assertThrows(AccessDeniedException.class, () -> controller.ajouter("P", null, null, principal));
        assertThrows(AccessDeniedException.class, () -> controller.supprimer(1L, principal));
        compte("MLC", "MANAGER");
        assertThrows(AccessDeniedException.class, () -> controller.supprimer(1L, principal));
        verifyNoInteractions(postes);
    }

    @Test
    void creationFixeeAMlc() {
        compte("MLC", "MANAGER");
        assertEquals("redirect:/postes", controller.ajouter("P", "S", "C", principal));
        var captor = ArgumentCaptor.forClass(Poste.class);
        verify(postes).save(captor.capture());
        assertEquals("MLC", captor.getValue().getSociete());
        assertEquals("P", captor.getValue().getIntitule());
        verifyNoMoreInteractions(postes);
    }

    @Test
    void suppressionFiltréeEtSansDivulgation() {
        when(postes.supprimerDansSociete(1L, "MLC")).thenReturn(1);
        assertEquals("redirect:/postes", controller.supprimer(1L, principal));
        var etranger = assertThrows(AccessDeniedException.class, () -> controller.supprimer(2L, principal));
        var absent = assertThrows(AccessDeniedException.class, () -> controller.supprimer(3L, principal));
        assertEquals(etranger.getMessage(), absent.getMessage());
        verify(postes).supprimerDansSociete(1L, "MLC");
        verify(postes).supprimerDansSociete(2L, "MLC");
        verify(postes).supprimerDansSociete(3L, "MLC");
        verifyNoMoreInteractions(postes);
    }
}
