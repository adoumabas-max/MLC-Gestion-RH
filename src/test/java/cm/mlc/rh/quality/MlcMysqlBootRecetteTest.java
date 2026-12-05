package cm.mlc.rh.quality;

import cm.mlc.rh.MlcRhApplication;
import cm.mlc.rh.service.PaieService;
import cm.mlc.rh.service.AuditService;
import cm.mlc.rh.service.MlcM15MysqlRecette;
import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.DriverManager;
import java.util.HashMap;
import java.util.Map;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Recette opt-in sur une instance MySQL 8 jetable, jamais sur une base existante. */
@EnabledIfEnvironmentVariable(named = "MLC_QUALITY_MYSQL", matches = "true")
class MlcMysqlBootRecetteTest {
    private static final String URL = "jdbc:mysql://127.0.0.1:3306/mlc_rh_quality_ci"
            + "?allowPublicKeyRetrieval=true&sslMode=DISABLED";
    private static final String USER = "mlc_quality_ci";
    private static final String SCHEMA = "mlc_rh_quality_ci";

    @Test void demarreContexteReelAvecFlywayEtHibernateValidate() throws Exception {
        String password = System.getenv("DB_PASSWORD");
        String jwt = System.getenv("JWT_SECRET");
        String expectedUuid = System.getenv("MLC_QUALITY_MYSQL_UUID");
        assertTrue(password != null && !password.isBlank(), "Mot de passe de la fixture requis");
        assertTrue(jwt != null && jwt.getBytes(StandardCharsets.UTF_8).length >= 32,
                "Cle JWT fictive explicite de 32 octets minimum requise");
        assertTrue(!password.equals(jwt), "Secrets de recette distincts requis");
        assertTrue(expectedUuid != null && !expectedUuid.isBlank(), "UUID de la fixture requis");
        assertTrue(UUID.fromString(expectedUuid).toString().equalsIgnoreCase(expectedUuid),
                "UUID de fixture non canonique");
        // Précontrôle en lecture seule, AVANT de démarrer Spring/Flyway.
        try (var connection = DriverManager.getConnection(URL, USER, password);
             var stmt = connection.createStatement()) {
            try (var rs = stmt.executeQuery("SELECT DATABASE(), VERSION(), CURRENT_USER(), @@server_uuid")) {
                assertTrue(rs.next());
                assertEquals(SCHEMA, rs.getString(1));
                assertTrue(rs.getString(2).startsWith("8."), "MySQL 8 requis");
                assertTrue(rs.getString(3).startsWith(USER + "@"), "Compte dédié requis");
                assertTrue(expectedUuid.equalsIgnoreCase(rs.getString(4)), "Instance de recette inattendue");
            }
            try (var rs = stmt.executeQuery("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()")) {
                assertTrue(rs.next());
                assertEquals(0L, rs.getLong(1), "Schéma de recette vide requis; aucune purge automatique");
            }
        }

        Map<String, Object> props = new HashMap<>();
        props.put("spring.datasource.url", URL);
        props.put("spring.datasource.username", USER);
        props.put("spring.datasource.password", password);
        props.put("spring.datasource.driver-class-name", "com.mysql.cj.jdbc.Driver");
        props.put("spring.jpa.database-platform", "org.hibernate.dialect.MySQLDialect");
        props.put("spring.jpa.properties.hibernate.dialect", "org.hibernate.dialect.MySQLDialect");
        props.put("spring.jpa.hibernate.ddl-auto", "validate");
        props.put("spring.flyway.enabled", "true");
        props.put("spring.flyway.url", URL);
        props.put("spring.flyway.user", USER);
        props.put("spring.flyway.password", password);
        props.put("spring.flyway.locations", "classpath:db/migration");
        props.put("spring.flyway.schemas", SCHEMA);
        props.put("spring.flyway.default-schema", SCHEMA);
        props.put("spring.flyway.clean-disabled", "true");
        props.put("spring.flyway.baseline-on-migrate", "false");
        props.put("spring.flyway.validate-on-migrate", "true");
        props.put("spring.sql.init.mode", "never");
        props.put("app.jwt.secret", jwt);
        props.put("server.address", "127.0.0.1");
        props.put("server.port", "0");

        String marker = "quality-" + UUID.randomUUID();
        long historyCount;
        MlcM15MysqlRecette.Scenario m15;
        try (var ctx = demarrer(props, marker)) {
            JdbcTemplate jdbc = verifierContexte(ctx, expectedUuid);
            historyCount = historique(jdbc);
            AuditService audit = ctx.getBean(AuditService.class);
            TransactionTemplate tx = new TransactionTemplate(ctx.getBean(PlatformTransactionManager.class));
            assertEquals(0L, compter(jdbc, marker + "-commit"));
            assertEquals(0L, compter(jdbc, marker + "-rollback"));
            tx.executeWithoutResult(status -> {
                audit.tracer("quality-fixture", marker + "-rollback", "Fictif", "MLC");
                // Forcer l'envoi SQL avant le rollback, sans laisser de trace durable.
                var em = org.springframework.orm.jpa.EntityManagerFactoryUtils
                        .getTransactionalEntityManager(ctx.getBean(EntityManagerFactory.class));
                assertNotNull(em);
                em.flush();
                assertEquals(1L, compter(jdbc, marker + "-rollback"));
                status.setRollbackOnly();
            });
            assertEquals(0L, compter(jdbc, marker + "-rollback"));
            tx.executeWithoutResult(status -> audit.tracer(
                    "quality-fixture", marker + "-commit", "Fictif", "MLC"));
            assertEquals(1L, compter(jdbc, marker + "-commit"));
            verifierCongesDistincts(ctx, tx);
            m15 = MlcM15MysqlRecette.exercer(ctx, marker);
        }

        // La fixture n'est plus vide : verifier son identite ET notre marqueur
        // avant le second demarrage. Ne pas accepter un autre schema/serveur.
        try (var connection = DriverManager.getConnection(URL, USER, password);
             var stmt = connection.createStatement()) {
            try (var rs = stmt.executeQuery("SELECT DATABASE(), VERSION(), CURRENT_USER(), @@server_uuid")) {
                assertTrue(rs.next());
                assertEquals(SCHEMA, rs.getString(1));
                assertTrue(rs.getString(2).startsWith("8."));
                assertTrue(rs.getString(3).startsWith(USER + "@"));
                assertTrue(expectedUuid.equalsIgnoreCase(rs.getString(4)));
            }
            try (var check = connection.prepareStatement(
                    "SELECT COUNT(*) FROM audit WHERE societe='MLC' AND action=?")) {
                check.setString(1, marker + "-commit");
                try (var rs = check.executeQuery()) {
                    assertTrue(rs.next());
                    assertEquals(1L, rs.getLong(1));
                }
            }
        }
        try (var ctx = demarrer(props, marker)) {
            JdbcTemplate jdbc = verifierContexte(ctx, expectedUuid);
            assertEquals(historyCount, historique(jdbc), "Aucune migration rejouee au redemarrage");
            assertEquals(1L, compter(jdbc, marker + "-commit"));
            assertEquals(0L, compter(jdbc, marker + "-rollback"));
            MlcM15MysqlRecette.verifier(ctx, m15);
        }
    }

    private static ConfigurableApplicationContext demarrer(Map<String, Object> props, String marker) {
        SpringApplication app = new SpringApplication(MlcRhApplication.class);
        app.addInitializers(context -> {
            context.getEnvironment().getPropertySources()
                    .addFirst(new MapPropertySource("quality-mysql-fixture", props));
            MlcM15MysqlRecette.installerPanne(context, marker);
        });
        return app.run("--spring.config.location=classpath:/application.yml",
                "--spring.profiles.active=quality-mysql", "--spring.main.web-application-type=servlet");
    }

    private static JdbcTemplate verifierContexte(ConfigurableApplicationContext ctx, String expectedUuid) {
        assertTrue(ctx.isActive());
        assertInstanceOf(ServletWebServerApplicationContext.class, ctx);
        assertTrue(((ServletWebServerApplicationContext) ctx).getWebServer().getPort() > 0);
        assertTrue(ctx.getBean(EntityManagerFactory.class).isOpen());
        assertNotNull(ctx.getBean(PaieService.class));
        JdbcTemplate jdbc = ctx.getBean(JdbcTemplate.class);
        assertEquals(SCHEMA, jdbc.queryForObject("SELECT DATABASE()", String.class));
        assertTrue(jdbc.queryForObject("SELECT VERSION()", String.class).startsWith("8."));
        assertTrue(expectedUuid.equalsIgnoreCase(jdbc.queryForObject("SELECT @@server_uuid", String.class)),
                "Spring doit utiliser la meme instance de recette");
        assertTrue(jdbc.queryForObject("SELECT CURRENT_USER()", String.class).startsWith(USER + "@"));
        Flyway flyway = ctx.getBean(Flyway.class);
        assertTrue(flyway.validateWithResult().validationSuccessful);
        assertEquals(0, flyway.info().pending().length);
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history "
                + "WHERE success=1 AND version IN ('1','2','3')", Integer.class));
        return jdbc;
    }

    private static long historique(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history", Long.class);
    }

    private static long compter(JdbcTemplate jdbc, String action) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM audit WHERE societe='MLC' AND action=?",
                Long.class, action);
    }
    /** Contrôle réel des requêtes JPA de congés et du verrou salarié dans une fixture jetable. */
    private static void verifierCongesDistincts(ConfigurableApplicationContext ctx, TransactionTemplate tx) {
        var salaries = ctx.getBean(cm.mlc.rh.repository.SalarieRepository.class);
        var conges = ctx.getBean(cm.mlc.rh.repository.CongeRepository.class);
        var service = ctx.getBean(cm.mlc.rh.service.CongeService.class);
        tx.executeWithoutResult(status -> {
            var salarie = new cm.mlc.rh.domain.Salarie();
            salarie.setSociete("MLC");
            salarie.setMatricule("CI-" + UUID.randomUUID().toString().substring(0, 12));
            salarie.setNom("Fixture conges");
            salarie.setSalaireBase(350_000L);
            salarie.setEmbauche(java.time.LocalDate.now().withDayOfMonth(1).minusMonths(12));
            salaries.saveAndFlush(salarie);
            Long id = salarie.getId();
            assertEquals(id, salaries.verrouillerParId(id).orElseThrow().getId());
            for (var scenario : java.util.Map.of("Congé annuel", 5, "Maternité (14 sem.)", 98,
                    "Absence exceptionnelle", 2).entrySet()) {
                var c = new cm.mlc.rh.domain.Conge();
                c.setSalarieId(id); c.setType(scenario.getKey()); c.setJours(scenario.getValue());
                c.setDebut(java.time.LocalDate.now()); c.setStatut("Validé");
                conges.save(c);
            }
            conges.flush();
            assertEquals(5, conges.sommeCongesAnnuelsValides(id));
            assertEquals(13, service.solde(id));
            assertEquals(3, conges.findBySalarieIdIn(java.util.List.of(id)).size());
            var invalide = new cm.mlc.rh.domain.Conge();
            invalide.setSalarieId(id); invalide.setType("Congé annuel");
            invalide.setJours(-1); invalide.setDebut(java.time.LocalDate.now());
            invalide.setStatut("Validé"); conges.saveAndFlush(invalide);
            assertThrows(IllegalStateException.class, () -> service.solde(id));
            status.setRollbackOnly();
        });
    }
}
