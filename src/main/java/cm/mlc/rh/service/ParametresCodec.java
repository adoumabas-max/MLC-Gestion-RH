package cm.mlc.rh.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** Format explicite, limité à la taille VARCHAR(255) existante. Aucun taux modifié. */
final class ParametresCodec {
    private ParametresCodec() {}

    static Map<String, String> encoder(Parametres p) {
        Objects.requireNonNull(p);
        Map<String, String> v = new LinkedHashMap<>();
        v.put("pvid_sal", Double.toString(p.pvidSal));
        v.put("pvid_pat", Double.toString(p.pvidPat));
        v.put("alloc_fam", Double.toString(p.allocFam));
        v.put("accident_travail", Double.toString(p.accidentTravail));
        v.put("cfc_sal", Double.toString(p.cfcSal));
        v.put("cfc_pat", Double.toString(p.cfcPat));
        v.put("fne", Double.toString(p.fne));
        v.put("cac", Double.toString(p.cac));
        v.put("part_frais_pro", Double.toString(p.partFraisPro));
        v.put("plafond_cnps", Long.toString(p.plafondCnps));
        v.put("abatt_forfait_irpp", Long.toString(p.abattForfaitIRPP));
        v.put("smig", Long.toString(p.smig));
        v.put("bareme_irpp", p.baremeIRPP.stream().map(t -> t.plafond() + ":" + t.taux()).collect(Collectors.joining(",")));
        v.put("bareme_rav", encoderPaliers(p.baremeRav));
        v.put("bareme_tdl", encoderPaliers(p.baremeTdl));
        v.forEach((k, val) -> {
            if (val.isEmpty() || val.length() > 255) throw new IllegalArgumentException("Format M15 invalide : " + k);
        });
        return v;
    }

    private static String encoderPaliers(List<Parametres.Palier> tab) {
        return tab.stream().map(t -> t.max() + ":" + t.valeur()).collect(Collectors.joining(","));
    }

    static Parametres decoder(Map<String, String> v) {
        Parametres p = Parametres.defaut();
        p.pvidSal = taux(v, "pvid_sal", p.pvidSal);
        p.pvidPat = taux(v, "pvid_pat", p.pvidPat);
        p.allocFam = taux(v, "alloc_fam", p.allocFam);
        p.accidentTravail = taux(v, "accident_travail", p.accidentTravail);
        p.cfcSal = taux(v, "cfc_sal", p.cfcSal);
        p.cfcPat = taux(v, "cfc_pat", p.cfcPat);
        p.fne = taux(v, "fne", p.fne);
        p.cac = taux(v, "cac", p.cac);
        p.partFraisPro = taux(v, "part_frais_pro", p.partFraisPro);
        p.plafondCnps = montant(v, "plafond_cnps", p.plafondCnps, 1);
        p.abattForfaitIRPP = montant(v, "abatt_forfait_irpp", p.abattForfaitIRPP, 0);
        p.smig = montant(v, "smig", p.smig, 1);
        if (v.containsKey("bareme_irpp")) {
            List<Parametres.Tranche> t = new ArrayList<>();
            long precedent = -1;
            for (String[] x : lignes(v.get("bareme_irpp"))) {
                long borne = Long.parseLong(x[0]);
                double taux = Double.parseDouble(x[1]);
                verifierBorne(borne, precedent);
                verifierTaux(taux, "bareme_irpp");
                t.add(new Parametres.Tranche(borne, taux));
                precedent = borne;
            }
            verifierDerniere(precedent);
            p.baremeIRPP = List.copyOf(t);
        }
        if (v.containsKey("bareme_rav")) p.baremeRav = paliers(v.get("bareme_rav"));
        if (v.containsKey("bareme_tdl")) p.baremeTdl = paliers(v.get("bareme_tdl"));
        return p;
    }

    private static double taux(Map<String, String> v, String k, double defaut) {
        double t = v.containsKey(k) ? Double.parseDouble(v.get(k)) : defaut;
        verifierTaux(t, k);
        return t;
    }

    private static void verifierTaux(double t, String k) {
        if (!Double.isFinite(t) || t < 0 || t > 1) throw new IllegalArgumentException("Taux M15 invalide : " + k);
    }

    private static long montant(Map<String, String> v, String k, long defaut, long min) {
        long n = v.containsKey(k) ? Long.parseLong(v.get(k)) : defaut;
        if (n < min) throw new IllegalArgumentException("Montant M15 invalide : " + k);
        return n;
    }

    private static List<String[]> lignes(String s) {
        if (s.isEmpty() || s.length() > 255) throw new IllegalArgumentException("Longueur barème M15 invalide");
        List<String[]> r = new ArrayList<>();
        for (String ligne : s.split(",", -1)) {
            String[] x = ligne.split(":", -1);
            if (x.length != 2) throw new IllegalArgumentException("Format barème M15 invalide");
            r.add(x);
        }
        return r;
    }

    private static List<Parametres.Palier> paliers(String s) {
        List<Parametres.Palier> t = new ArrayList<>();
        long precedent = -1;
        for (String[] x : lignes(s)) {
            long borne = Long.parseLong(x[0]);
            long valeur = Long.parseLong(x[1]);
            verifierBorne(borne, precedent);
            if (valeur < 0) throw new IllegalArgumentException("Palier M15 négatif");
            t.add(new Parametres.Palier(borne, valeur));
            precedent = borne;
        }
        verifierDerniere(precedent);
        return List.copyOf(t);
    }

    private static void verifierBorne(long borne, long precedent) {
        if (borne <= precedent) throw new IllegalArgumentException("Bornes M15 non croissantes");
    }

    private static void verifierDerniere(long borne) {
        if (borne != Long.MAX_VALUE) throw new IllegalArgumentException("Barème M15 incomplet");
    }
}
