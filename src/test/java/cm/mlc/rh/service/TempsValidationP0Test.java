package cm.mlc.rh.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class TempsValidationP0Test {
    private final TempsService service = new TempsService();

    @ParameterizedTest
    @CsvSource({"-1,0,0,0", "0,-1,0,0", "0,0,-1,0", "0,0,0,-1", "-1,2,0,0"})
    void refusDirectMoteur(int hs1, int hs2, int nuit, int dim) {
        assertThrows(IllegalArgumentException.class, () -> service.totalHeures(hs1, hs2, nuit, dim));
        assertThrows(IllegalArgumentException.class, () -> service.majoration(350_000, hs1, hs2, nuit, dim));
    }

    @Test void capaciteCompteur() {
        assertEquals(Integer.MAX_VALUE, service.totalHeures(Integer.MAX_VALUE, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> service.totalHeures(Integer.MAX_VALUE, 1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> service.majoration(350_000, Integer.MAX_VALUE, 1, 0, 0));
    }

    @Test void capaciteMontant() {
        assertThrows(IllegalArgumentException.class, () -> service.majoration(Long.MAX_VALUE, 0, 0, 200, 0));
        assertThrows(IllegalArgumentException.class, () -> service.majoration(-1, 1, 0, 0, 0));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"2026-00", "2026-13", "2026-1", "2026-12-01", "0000-12", " 2026-12"})
    void refusePeriodeNonCanonique(String periode) {
        assertThrows(IllegalArgumentException.class, () -> service.validerPeriode(periode));
    }

    @Test void temoinsSansModificationDesTaux() {
        assertDoesNotThrow(() -> service.validerPeriode("2026-12"));
        assertEquals(12, service.totalHeures(8, 4, 0, 0));
        assertEquals(29_885L, service.majoration(350_000, 8, 4, 0, 0));
        assertEquals(2_019L, service.tauxHoraire(350_000));
        assertEquals(0L, service.majoration(350_000, 0, 0, 0, 0));
    }
}
