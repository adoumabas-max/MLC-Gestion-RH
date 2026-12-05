package cm.mlc.rh.service;

import java.time.YearMonth;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PaiePeriodeM15Test {
    @Test void utiliseLeJeuDuMoisEtNonLeJeuCourant() {
        var historique = mock(ParametreService.class);
        var mois = YearMonth.of(2026, 6);
        var p = Parametres.defaut();
        when(historique.aLaDate(mois.atDay(1))).thenReturn(p);
        var moteur = new PaieService(historique);
        var r = moteur.calculerPourPeriode(mois, 350_000, 20_000, 25_000, 15_000);
        assertEquals(new PaieService(p).calculer(350_000, 20_000, 25_000, 15_000), r.resultat());
        assertEquals(64, r.empreinteM15().length());
        assertEquals(r, moteur.calculerPourPeriode(mois, 350_000, 20_000, 25_000, 15_000));
        p.pvidSal = 0.05; // fixture uniquement
        assertNotEquals(r.empreinteM15(), moteur.calculerPourPeriode(mois, 350_000, 20_000, 25_000, 15_000).empreinteM15());
        verify(historique, never()).courant();
    }

    @Test void aucunRepliSiVersionAbsente() {
        var historique = mock(ParametreService.class);
        var mois = YearMonth.of(2026, 6);
        when(historique.aLaDate(mois.atDay(1))).thenThrow(new IllegalStateException("M15 incomplet"));
        var moteur = new PaieService(historique);
        assertThrows(IllegalStateException.class, () -> moteur.calculerPourPeriode(mois, 350_000, 0, 0, 0));
        verify(historique, never()).courant();
    }

    @Test void refuseComposanteNegativeEtSalaireSousSmig() {
        var historique = mock(ParametreService.class);
        var mois = YearMonth.of(2026, 6);
        when(historique.aLaDate(mois.atDay(1))).thenReturn(Parametres.defaut());
        var moteur = new PaieService(historique);
        assertThrows(IllegalArgumentException.class, () -> moteur.calculerPourPeriode(mois, 350_000, -1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> moteur.calculerPourPeriode(mois, 1, 0, 0, 0));
    }
}
