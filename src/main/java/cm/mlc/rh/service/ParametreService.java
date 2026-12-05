package cm.mlc.rh.service;

import cm.mlc.rh.domain.Parametre;
import cm.mlc.rh.repository.ParametreRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** M15 : un jeu complet et immuable par date d'effet, pour la base dédiée MLC. */
@Service
public class ParametreService {
    private static final ZoneId ZONE = ZoneId.of("Africa/Douala");
    private static final Set<String> LEGACY = Set.of("smig", "plafond_cnps", "pvid", "cac");
    private static final Set<String> CLES = Set.copyOf(ParametresCodec.encoder(Parametres.defaut()).keySet());
    private final ParametreRepository repo;
    private volatile Map<String, String> autonome;

    public ParametreService() {
        repo = null;
        autonome = Map.copyOf(ParametresCodec.encoder(Parametres.defaut()));
    }

    @Autowired
    public ParametreService(ParametreRepository repo) { this.repo = Objects.requireNonNull(repo); }

    static LocalDate aujourdHui() { return LocalDate.now(ZONE); }

    @Transactional(readOnly = true)
    public Parametres courant() {
        return repo == null ? ParametresCodec.decoder(autonome) : charger(aujourdHui(), false);
    }

    /** Jamais de valeurs actuelles ou indicatives pour une paie historique. */
    @Transactional(readOnly = true)
    public Parametres aLaDate(LocalDate date) {
        if (repo == null) throw new IllegalStateException("Historique M15 indisponible sans base");
        return charger(Objects.requireNonNull(date), true);
    }

    private Parametres charger(LocalDate date, boolean strict) {
        Map<LocalDate, Map<String, String>> versions = new LinkedHashMap<>();
        for (Parametre p : repo.findByDateEffetLessThanEqualOrderByDateEffetAscIdAsc(date)) {
            Map<String, String> v = versions.computeIfAbsent(p.getDateEffet(), k -> new LinkedHashMap<>());
            if (v.putIfAbsent(p.getCle(), p.getValeur()) != null)
                throw new IllegalStateException("Version M15 dupliquée");
        }
        Map<String, String> dernier = Map.of();
        boolean jeuComplet = false;
        Map<String, String> historiqueV2 = new LinkedHashMap<>();
        for (Map<String, String> v : versions.values()) {
            if (v.keySet().equals(CLES)) {
                // Contrôler aussi les valeurs du jeu complet, sans compléter les clés manquantes.
                ParametresCodec.decoder(v);
                dernier = v;
                jeuComplet = true;
            } else if (!jeuComplet && LEGACY.containsAll(v.keySet())) {
                historiqueV2.putAll(v);
            } else {
                throw new IllegalStateException("Version M15 incomplète ou clés inconnues");
            }
        }
        if (jeuComplet) return ParametresCodec.decoder(dernier);
        if (strict) throw new IllegalStateException("Aucun jeu M15 complet et approuvé à cette date");
        // Compatibilité transitoire V2 uniquement ; pas une validation réglementaire.
        String pvid = historiqueV2.remove("pvid");
        if (pvid != null) {
            historiqueV2.put("pvid_sal", pvid);
            historiqueV2.put("pvid_pat", pvid);
        }
        return ParametresCodec.decoder(historiqueV2);
    }

    /** En Spring, interdire les écritures silencieuses ou l'écrasement du passé. */
    public void remplacer(Parametres p) {
        if (repo != null) throw new IllegalStateException("Utiliser l'édition M15 auditée et versionnée");
        Map<String, String> v = ParametresCodec.encoder(p);
        ParametresCodec.decoder(v);
        autonome = Map.copyOf(v);
    }
}
