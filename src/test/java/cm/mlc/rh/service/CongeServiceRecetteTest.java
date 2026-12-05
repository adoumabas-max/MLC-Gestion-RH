package cm.mlc.rh.service;

import cm.mlc.rh.domain.Salarie;
import cm.mlc.rh.repository.CongeRepository;
import cm.mlc.rh.repository.SalarieRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Invariants de recette du solde, sans qualification juridique des taux. */
class CongeServiceRecetteTest {
    private static final long ID = 42L;
    private final SalarieRepository salaries = mock(SalarieRepository.class);
    private final CongeRepository conges = mock(CongeRepository.class);
    private final CongeService service = new CongeService(salaries, conges);

    private void fixture(int joursValides) {
        Salarie salarie = mock(Salarie.class);
        when(salarie.getEmbauche()).thenReturn(LocalDate.now().withDayOfMonth(1).minusMonths(12));
        when(salaries.findById(ID)).thenReturn(Optional.of(salarie));
        when(conges.sommeCongesAnnuelsValides(ID)).thenReturn(joursValides);
    }

    @Test void douzeMoisSansConge() {
        fixture(0);
        assertEquals(18, service.solde(ID));
        verify(conges).sommeCongesAnnuelsValides(ID);
    }

    @Test void joursValidesDeduits() {
        fixture(5);
        assertEquals(13, service.solde(ID));
    }

    @Test void soldeNonNegatif() {
        fixture(25);
        assertEquals(0, service.solde(ID));
    }

    @Test void totalNegatifNeCreePasDeDroits() {
        fixture(-3);
        // Refuser l'anomalie ou ne pas créditer artificiellement le salarié.
        // Le traitement des corrections historiques doit être validé par RH.
        int solde;
        try {
            solde = service.solde(ID);
        } catch (IllegalArgumentException | IllegalStateException rejetExplicite) {
            return;
        }
        assertTrue(solde >= 0 && solde <= 18, "Total négatif : aucun droit supplémentaire");
    }
}
