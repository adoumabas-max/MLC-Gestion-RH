package cm.mlc.rh.security;

import java.nio.charset.StandardCharsets;

/** Contrôle sans journalisation des valeurs confidentielles. */
final class InstallationSecretPolicy {
    private InstallationSecretPolicy() {}

    static boolean testMemoireAutorise(boolean testSeul, boolean h2Disponible,
                                       String url, boolean flywayActif) {
        return testSeul && h2Disponible && !flywayActif && url != null
                && url.matches("jdbc:h2:mem:[A-Za-z0-9_]+(?:;MODE=MySQL)?(?:;DB_CLOSE_DELAY=-1)?");
    }

    static void verifier(String dbEnv, String jwtEnv, String dbEffectif, String jwtEffectif) {
        if (dbEnv == null || dbEnv.isBlank()) {
            throw new IllegalStateException("Configuration MLC : DB_PASSWORD obligatoire.");
        }
        if (jwtEnv == null || jwtEnv.isBlank()
                || jwtEnv.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("Configuration MLC : JWT_SECRET obligatoire, au moins 32 octets.");
        }
        if (dbEnv.equals(jwtEnv)) {
            throw new IllegalStateException("Configuration MLC : secrets SQL et JWT distincts requis.");
        }
        if (!dbEnv.equals(dbEffectif) || !jwtEnv.equals(jwtEffectif)) {
            throw new IllegalStateException("Configuration MLC : secrets effectifs non conformes aux variables d'environnement.");
        }
    }
}
