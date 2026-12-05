package cm.mlc.rh.service;

import org.springframework.stereotype.Service;

/**
 * M12 — Temps de travail. Durée légale 40 h/semaine (Art. 80 CT) ≈ 173,33 h/mois.
 * Majorations heures supplémentaires (décret n° 95/677) : 8 premières +20 %, suivantes +30 %,
 * nuit +50 %, dimanche / jour férié +40 %.
 * Le moteur est aligné sur la variante mono-fichier (HTML).
 */
@Service
public class TempsService {

    public static final double HEURES_MOIS = 173.33;

    public long tauxHoraire(long salaireBase) {
        return Math.round(salaireBase / HEURES_MOIS);
    }

    public void validerPeriode(String periode) {
        if (periode == null || !periode.matches("[0-9]{4}-(0[1-9]|1[0-2])") || periode.startsWith("0000-"))
            throw new IllegalArgumentException("Période invalide (AAAA-MM)");
    }

    public int totalHeures(int hs1, int hs2, int nuit, int dim) {
        if (hs1 < 0 || hs2 < 0 || nuit < 0 || dim < 0) throw new IllegalArgumentException("Heures négatives interdites");
        long total = (long) hs1 + hs2 + nuit + dim;
        if (total > Integer.MAX_VALUE) throw new IllegalArgumentException("Total des heures hors capacité");
        return (int) total;
    }

    /** Majoration totale (en FCFA entiers) à reporter dans le salaire brut taxable. */
    public long majoration(long salaireBase, int hs1, int hs2, int nuit, int dim) {
        totalHeures(hs1, hs2, nuit, dim);
        if (salaireBase < 0) throw new IllegalArgumentException("Salaire de base négatif");
        double th = salaireBase / HEURES_MOIS;
        double montant = th * (hs1 * 1.20 + hs2 * 1.30 + nuit * 1.50 + dim * 1.40);
        if (!Double.isFinite(montant) || montant >= 0x1.0p63) throw new IllegalArgumentException("Majoration hors capacité");
        return Math.round(montant);
    }
}
