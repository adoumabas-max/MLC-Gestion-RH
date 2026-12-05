package cm.mlc.rh.security;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class InstallationSecretGuardTest {
    private static final String SQL = "fixture-" + "a".repeat(20);
    private static final String JWT = "fixture-" + "b".repeat(40);

    private StandardEnvironment environment(Map<String,Object> explicit, String... profiles) {
        var env = new StandardEnvironment() {
            @Override public Map<String,Object> getSystemEnvironment() { return explicit; }
        };
        env.setActiveProfiles(profiles);
        env.getPropertySources().addFirst(new MapPropertySource("fictif", Map.of(
                "spring.datasource.url", "jdbc:h2:mem:mlc;MODE=MySQL;DB_CLOSE_DELAY=-1",
                "spring.flyway.enabled", "false", "spring.datasource.password", SQL, "app.jwt.secret", JWT)));
        return env;
    }

    private void verifier(StandardEnvironment env) {
        InstallationSecretGuard.installationSecretCheck(env)
                .postProcessBeanFactory(new DefaultListableBeanFactory());
    }
    @Test void profilImpliciteSansVariablesRefuse() {
        assertThrows(IllegalStateException.class, () -> verifier(environment(Map.of())));
    }
    @Test void profilTestH2SeulAccepte() {
        assertDoesNotThrow(() -> verifier(environment(Map.of(), "test")));
    }
    @Test void profilTestEtProdNeContournePasLeControle() {
        assertThrows(IllegalStateException.class, () -> verifier(environment(Map.of(), "test", "prod")));
    }
    @Test void variablesExplicitesAcceptees() {
        assertDoesNotThrow(() -> verifier(environment(Map.of("DB_PASSWORD", SQL, "JWT_SECRET", JWT), "prod")));
    }
    @Test void profilTestMysqlSansVariablesRefuse() {
        var env = environment(Map.of(), "test");
        env.getPropertySources().addFirst(new MapPropertySource("mysql-fictif", Map.of(
                "spring.datasource.url", "jdbc:mysql://127.0.0.1/mlc_fixture")));
        assertThrows(IllegalStateException.class, () -> verifier(env));
    }
}
