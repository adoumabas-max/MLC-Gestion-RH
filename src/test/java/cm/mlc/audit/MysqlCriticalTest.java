package cm.mlc.audit;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="CI_MYSQL_URL", matches=".+")
class MysqlCriticalTest {
    static JdbcTemplate jdbc;
    static Flyway flyway;

    @BeforeAll
    static void prepare() {
        String url = System.getenv("CI_MYSQL_URL");
        assertTrue(url.matches("jdbc:mysql://127\\.0\\.0\\.1:3306/mlc_rh_ci(\\?.*)?"));
        assertEquals("mlc_ci", System.getenv("CI_MYSQL_USER"));
        var ds = new DriverManagerDataSource(url, System.getenv("CI_MYSQL_USER"),
            System.getenv("CI_MYSQL_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        flyway = Flyway.configure().dataSource(ds).locations("classpath:db/migration")
            .baselineOnMigrate(false).cleanDisabled(true).validateOnMigrate(true).load();
        flyway.migrate();
        flyway.validate();
    }

    @Test void realMysql() {
        assertTrue(jdbc.queryForObject("SELECT VERSION()", String.class).startsWith("8."));
    }
    @Test void migrationsValid() {
        assertTrue(flyway.validateWithResult().validationSuccessful);
        assertEquals(0, flyway.info().pending().length);
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1 AND version IN ('1','2')", Integer.class));
    }
    @Test void migrationsIdempotent() {
        assertEquals(0, flyway.migrate().migrationsExecuted);
    }
    @Test void tablesExist() {
        for (String table : new String[]{"societe","poste","salarie","contrat","bulletin","conge","discipline","depart","parametre","utilisateur","audit"}) {
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name=?", Integer.class, table), table);
        }
    }
    @Test void companiesExist() {
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM societe WHERE code IN ('MLC','MLC RCA','TRANSEXPRESS')", Integer.class));
    }
    @Test void duplicateEmployeeRejected() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("INSERT INTO salarie(societe,matricule,nom,salaire_base) VALUES ('MLC','MLC-001','TEST',350000)"));
    }
    @Test void unknownCompanyRejected() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("INSERT INTO salarie(societe,matricule,nom,salaire_base) VALUES ('UNKNOWN_CI','TEST-CI','TEST',350000)"));
    }
    @Test void orphanPayrollRejected() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("INSERT INTO bulletin(salarie_id,periode) VALUES (-1,'2026-12')"));
    }
    @Test void referenceEmployeeExists() {
        assertEquals(350000L, jdbc.queryForObject("SELECT salaire_base FROM salarie WHERE societe='MLC' AND matricule='MLC-001'", Long.class));
    }
    @Test void passwordsHashed() {
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM utilisateur WHERE mot_de_passe IS NULL OR mot_de_passe NOT REGEXP '^[$]2[aby][$]'", Integer.class));
    }
}
