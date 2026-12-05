package cm.mlc.rh.service;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Contrats arithmétiques, pas une certification des taux légaux. */
class PaieComposantesRecetteTest {
    private final PaieService paie = new PaieService(Parametres.defaut());

    @Test void primesImposablesEtHeuresMajoreesEntrentDansAssiette() {
        assertEquals(paie.calculer(385_000), paie.calculer(350_000, 20_000, 0, 15_000));
    }

    @Test void primeNonImposableAugmenteNetSansChangerRetenuesNiCharges() {
        PaieResult sans = paie.calculer(350_000, 20_000, 0, 15_000);
        PaieResult avec = paie.calculer(350_000, 20_000, 25_000, 15_000);
        assertEquals(sans.sbt(), avec.sbt());
        assertEquals(sans.totalRetenues(), avec.totalRetenues());
        assertEquals(sans.totalPatronal(), avec.totalPatronal());
        assertEquals(sans.netAPayer() + 25_000, avec.netAPayer());
    }

    @Test void coutEmployeurInclutTouteRemunerationEtCharges() {
        PaieResult r = paie.calculer(350_000, 20_000, 25_000, 15_000);
        assertEquals(r.netAPayer() + r.totalRetenues() + r.totalPatronal(), r.coutEmployeur());
    }

    @Test void plafondPvidSalarialEtPatronalInclutPrimesEtMajorations() {
        Parametres p = Parametres.defaut();
        // Paramètres de test volontairement fictifs, jamais persistés.
        p.plafondCnps = 100_000;
        p.pvidSal = 0.10;
        p.pvidPat = 0.20;
        PaieService moteur = new PaieService(p);
        PaieResult dessous = moteur.calculer(90_000, 5_000, 50_000, 4_000);
        PaieResult dessus = moteur.calculer(90_000, 5_000, 50_000, 6_000);
        assertEquals(9_900, dessous.pvidSal());
        assertEquals(19_800, dessous.pvidPat());
        assertEquals(10_000, dessus.pvidSal());
        assertEquals(20_000, dessus.pvidPat());
    }
    @Test void plafondPrestationsFamilialesSansPlafonnerAccidents() {
        var p = Parametres.defaut();
        var moteur = new PaieService(p);
        assertEquals(52_500L, moteur.calculer(750_000).allocFam());
        assertEquals(52_500L, moteur.calculer(1_000_000).allocFam());
        assertEquals(25_000L, moteur.calculer(1_000_000).accident());
        p.plafondCnps = 600_000L;
        assertEquals(42_000L, moteur.calculer(900_000).allocFam());
    }
}
