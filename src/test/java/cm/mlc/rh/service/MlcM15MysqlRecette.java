package cm.mlc.rh.service;

import cm.mlc.rh.domain.Utilisateur;
import cm.mlc.rh.repository.UtilisateurRepository;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Extension de la fixture MySQL opt-in ; dépend du correctif M15 immuable. */
public final class MlcM15MysqlRecette {
    private MlcM15MysqlRecette() {}
    private static final String ACTION = "M15 — Version complète";
    private static final class PanneJournal extends RuntimeException {
        PanneJournal() { super("Panne volontaire après écriture réelle du journal"); }
    }
    public record Scenario(LocalDate annulee, LocalDate premiere, LocalDate seconde,
                           String marqueur, Map<String, String> v1, Map<String, String> v2) {}

    /** Le vrai AuditService écrit avant la panne ; aucun changement du code de production. */
    public static void installerPanne(ConfigurableApplicationContext ctx, String marqueur) {
        ctx.getBeanFactory().addBeanPostProcessor(new BeanPostProcessor() {
            @Override public Object postProcessAfterInitialization(Object bean, String name) {
                if (!(bean instanceof AuditService audit)) return bean;
                AuditService espion = spy(audit);
                doAnswer(invocation -> {
                    invocation.callRealMethod();
                    JdbcTemplate jdbc = ctx.getBean(JdbcTemplate.class);
                    assertTrue(TransactionSynchronizationManager.isActualTransactionActive(),
                            "L'édition et le journal doivent partager une transaction active");
                    String detail = invocation.getArgument(2);
                    LocalDate date = LocalDate.parse(detail.substring("Date=".length(), "Date=".length()+10));
                    assertEquals(15, lire(jdbc, date).size(), "Le jeu doit déjà être écrit");
                    assertEquals(1L, traces(jdbc, marqueur + "-echec"), "Le journal doit déjà être écrit");
                    throw new PanneJournal();
                }).when(espion).tracer(anyString(), eq(ACTION), contains(marqueur + "-echec"), eq("MLC"));
                return espion;
            }
        });
    }

    /** Aucun @Transactional de test : c'est le proxy de l'édition qui doit annuler. */
    public static Scenario exercer(ConfigurableApplicationContext ctx, String marqueur) {
        JdbcTemplate jdbc = ctx.getBean(JdbcTemplate.class);
        ParametreEditionService edition = ctx.getBean(ParametreEditionService.class);
        var u = new Utilisateur();
        u.setLogin(marqueur); u.setRole("DRH"); u.setSociete("MLC");
        u.setMotDePasse(new BCryptPasswordEncoder().encode(UUID.randomUUID().toString()));
        ctx.getBean(UtilisateurRepository.class).saveAndFlush(u);
        var auth = new UsernamePasswordAuthenticationToken(u.getLogin(), null,
                List.of(new SimpleGrantedAuthority("ROLE_DRH")));
        var security = SecurityContextHolder.createEmptyContext();
        security.setAuthentication(auth);
        SecurityContextHolder.setContext(security);
        YearMonth mois = YearMonth.now(ZoneId.of("Africa/Douala")).plusMonths(2);
        LocalDate annulee = mois.atDay(1), premiere = mois.plusMonths(1).atDay(1),
                seconde = mois.plusMonths(2).atDay(1);
        Parametres p1 = Parametres.defaut(); p1.smig = 72_000;
        Parametres p2 = Parametres.defaut(); p2.smig = 81_000;
        Scenario s = new Scenario(annulee, premiere, seconde, marqueur,
                Map.copyOf(ParametresCodec.encoder(p1)), Map.copyOf(ParametresCodec.encoder(p2)));
        try {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            assertTrue(lire(jdbc, annulee).isEmpty());
            assertTrue(lire(jdbc, premiere).isEmpty());
            assertTrue(lire(jdbc, seconde).isEmpty());
            assertThrows(PanneJournal.class, () -> edition.ajouterVersion(p1, annulee, marqueur + "-echec"));
            assertTrue(lire(jdbc, annulee).isEmpty(), "Rollback des 15 paramètres requis");
            assertEquals(0L, traces(jdbc, marqueur + "-echec"), "Rollback du journal requis");
            edition.ajouterVersion(p1, premiere, marqueur + "-v1");
            edition.ajouterVersion(p2, seconde, marqueur + "-v2");
            assertThrows(IllegalStateException.class,
                    () -> edition.ajouterVersion(p2, premiere, marqueur + "-doublon"));
            verifier(ctx, s);
            return s;
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /** Rejoué après fermeture et redémarrage du contexte, sans session DRH. */
    public static void verifier(ConfigurableApplicationContext ctx, Scenario s) {
        JdbcTemplate jdbc = ctx.getBean(JdbcTemplate.class);
        ParametreService service = ctx.getBean(ParametreService.class);
        assertTrue(lire(jdbc, s.annulee()).isEmpty());
        assertEquals(15, s.v1().size());
        assertEquals(15, s.v2().size());
        assertEquals(s.v1(), lire(jdbc, s.premiere()));
        assertEquals(s.v2(), lire(jdbc, s.seconde()));
        assertEquals(s.v1(), ParametresCodec.encoder(service.aLaDate(s.premiere().plusDays(10))));
        assertEquals(s.v2(), ParametresCodec.encoder(service.aLaDate(s.seconde().plusDays(10))));
        assertEquals(0L, traces(jdbc, s.marqueur() + "-echec"));
        assertEquals(1L, traces(jdbc, s.marqueur() + "-v1"));
        assertEquals(1L, traces(jdbc, s.marqueur() + "-v2"));
        assertEquals(0L, traces(jdbc, s.marqueur() + "-doublon"));
    }

    private static Map<String, String> lire(JdbcTemplate jdbc, LocalDate date) {
        return jdbc.query("SELECT cle,valeur FROM parametre WHERE date_effet=?",
                (rs, row) -> Map.entry(rs.getString(1), rs.getString(2)), Date.valueOf(date))
                .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }
    private static long traces(JdbcTemplate jdbc, String reference) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM audit WHERE societe='MLC' AND action=? AND detail LIKE ?",
                Long.class, ACTION, "%validation=" + reference + " ;%" );
    }
}
