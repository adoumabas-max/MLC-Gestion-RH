package cm.mlc.rh.web;

import cm.mlc.rh.domain.Salarie;
import cm.mlc.rh.repository.*;
import cm.mlc.rh.service.AuditService;
import cm.mlc.rh.service.CongeService;
import cm.mlc.rh.service.DepartService;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.security.Principal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Contrôles directs des requêtes forgées ; ne prouvent pas le rollback JPA. */
class ValidationRhP0Test {
    private final SalarieRepository salaries = mock(SalarieRepository.class);
    private final CongeRepository conges = mock(CongeRepository.class);
    private final DisciplineRepository disciplines = mock(DisciplineRepository.class);
    private final DepartRepository departs = mock(DepartRepository.class);
    private final ContratRepository contrats = mock(ContratRepository.class);
    private final AuditService audit = mock(AuditService.class);
    private final DepartService departService = mock(DepartService.class);
    private final CongeService congeService = mock(CongeService.class);
    private final CongeController conge = new CongeController(conges, salaries, congeService, audit);
    private final DisciplineController discipline = new DisciplineController(disciplines, salaries, audit);
    private final DepartController depart = new DepartController(departs, salaries, contrats, departService, audit);
    private final Principal acteur = () -> "fixture-rh";

    private void salarie(String societe, String statut) {
        Salarie s = new Salarie(); s.setSociete(societe); s.setStatut(statut);
        s.setEmbauche(LocalDate.of(2020, 1, 1));
        when(salaries.findById(1L)).thenReturn(Optional.of(s));
        when(salaries.verrouillerParId(1L)).thenReturn(Optional.of(s));
    }

    @Test void congesNegatifsOuNulsRefusesAvantEcriture() {
        for (int jours : new int[]{-3, 0}) assertThrows(ResponseStatusException.class,
                () -> conge.valider(1L, "Congé annuel", "2026-12-05", jours, acteur));
        verifyNoInteractions(conges, audit);
    }

    @Test void disciplineSansMotifOuSanctionInconnueRefusee() {
        assertThrows(ResponseStatusException.class, () -> discipline.enregistrer(1L, "2026-12-05", "  ", null, "Blâme", acteur));
        assertThrows(ResponseStatusException.class, () -> discipline.enregistrer(1L, "2026-12-05", "Faits fictifs", null, "Autre", acteur));
        verifyNoInteractions(disciplines, audit);
    }

    @Test void ecrituresHorsMlcRefusees() {
        salarie("AUTRE", "Actif");
        assertThrows(AccessDeniedException.class, () -> conge.valider(1L, "Congé annuel", "2026-12-05", 1, acteur));
        assertThrows(AccessDeniedException.class, () -> discipline.enregistrer(1L, "2026-12-05", "Faits fictifs", null, "Blâme", acteur));
        assertThrows(AccessDeniedException.class, () -> depart.valider(1L, "Démission", "2026-12-05", acteur));
        verifyNoInteractions(conges, disciplines, departs, contrats, audit, departService);
    }

    @Test void departDateInvalideOuAnterieureRefuseAvantCalcul() {
        salarie("MLC", "Actif");
        for (String date : new String[]{"2026-02-30", "2019-12-31"}) assertThrows(ResponseStatusException.class,
                () -> depart.valider(1L, "Démission", date, acteur));
        verifyNoInteractions(departs, contrats, audit, departService);
    }

    @Test void departDejaSortiRefuse() {
        salarie("MLC", "Sorti");
        assertThrows(AccessDeniedException.class, () -> depart.valider(1L, "Démission", "2026-12-05", acteur));
        verifyNoInteractions(departs, contrats, audit, departService);
    }

    @Test void frontieresTransactionnellesDeclarees() throws Exception {
        assertNotNull(DepartController.class.getMethod("valider", Long.class, String.class, String.class, Principal.class).getAnnotation(Transactional.class));
        assertNotNull(CongeController.class.getMethod("valider", Long.class, String.class, String.class, int.class, Principal.class).getAnnotation(Transactional.class));
        assertNotNull(DisciplineController.class.getMethod("enregistrer", Long.class, String.class, String.class, String.class, String.class, Principal.class).getAnnotation(Transactional.class));
    }
    @Test void congeAnnuelAuDelaDuSoldeRefuse() {
        salarie("MLC", "Actif");
        when(congeService.solde(1L)).thenReturn(18);
        var ex = assertThrows(ResponseStatusException.class,
                () -> conge.valider(1L, "Congé annuel", "2026-12-05", 25, acteur));
        assertEquals(409, ex.getStatusCode().value());
        verifyNoInteractions(conges, audit);
    }

    @Test void consultationSoldeHorsMlcRefusee() {
        salarie("AUTRE", "Actif");
        assertThrows(AccessDeniedException.class, () -> conge.solde(1L));
        verifyNoInteractions(congeService);
    }

    @Test void departFuturOuRetroactifRefuseSansEcriture() {
        salarie("MLC", "Actif");
        var aujourdHui = LocalDate.now(java.time.ZoneId.of("Africa/Douala"));
        for (var date : java.util.List.of(aujourdHui.plusDays(1), aujourdHui.minusDays(1))) {
            var ex = assertThrows(ResponseStatusException.class,
                    () -> depart.valider(1L, "Démission", date.toString(), acteur));
            assertEquals(409, ex.getStatusCode().value());
        }
        verifyNoInteractions(departs, contrats, audit, departService);
    }
}
