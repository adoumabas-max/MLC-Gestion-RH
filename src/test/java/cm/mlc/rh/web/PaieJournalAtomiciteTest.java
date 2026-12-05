package cm.mlc.rh.web;

import cm.mlc.rh.domain.Salarie;
import cm.mlc.rh.repository.AuditRepository;
import cm.mlc.rh.repository.BulletinRepository;
import cm.mlc.rh.repository.UtilisateurRepository;
import cm.mlc.rh.domain.Utilisateur;
import cm.mlc.rh.security.AccountAccess;
import cm.mlc.rh.repository.SalarieRepository;
import cm.mlc.rh.service.AuditService;
import cm.mlc.rh.service.PaieService;
import cm.mlc.rh.service.Parametres;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;
import java.time.YearMonth;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/** Recette JPA fictive : aucune transaction englobante du test ne doit masquer le défaut. */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create",
        "spring.datasource.url=jdbc:h2:mem:mlc_paie_atomicite",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@Import({PaieController.class, AuditService.class, AccountAccess.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@WithMockUser(username = "fixture-paie", roles = "DRH")
class PaieJournalAtomiciteTest {
    private static final String PERIODE = "2026-06";
    @Autowired PaieController controller;
    @Autowired SalarieRepository salaries;
    @Autowired UtilisateurRepository utilisateurs;
    @Autowired BulletinRepository bulletins;
    @Autowired AuditRepository audits;
    @MockBean PaieService paie;
    @SpyBean AuditService audit;

    private Salarie salarieFictif() {
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        Utilisateur compte = utilisateurs.findByLogin("fixture-paie").orElseGet(Utilisateur::new);
        compte.setLogin("fixture-paie"); compte.setRole("DRH"); compte.setSociete("MLC");
        compte.setMotDePasse("non-authentifiable-fixture");
        utilisateurs.saveAndFlush(compte);
        Salarie s = new Salarie();
        s.setSociete("MLC");
        s.setMatricule("TEST-" + UUID.randomUUID());
        s.setNom("FIXTURE");
        s.setSalaireBase(350_000L);
        s.setStatut("Actif");
        when(paie.calculerPourPeriode(YearMonth.parse(PERIODE), 350_000L, 0L, 0L, 0L))
                .thenReturn(new PaieService.CalculVersionne(new PaieService(Parametres.defaut()).calculer(350_000L), "fixture-m15"));
        return salaries.saveAndFlush(s);
    }

    private long traces(Salarie s) {
        return audits.findAll().stream()
                .filter(a -> "MLC".equals(a.getSociete()) && a.getDetail() != null
                        && a.getDetail().contains(s.getMatricule()))
                .count();
    }

    private String valider(Salarie s) {
        var session = new MockHttpSession();
        var model = new ExtendedModelMap();
        controller.calculer(s.getId(), PERIODE, 0, 0, 0, model, () -> "fixture-paie", session);
        return controller.valider(s.getId(), PERIODE, (String) model.get("simulationId"), () -> "fixture-paie", session);
    }

    @Test
    void panneApresEcritureAudit_annuleBulletinEtTrace() {
        Salarie s = salarieFictif();
        doAnswer(invocation -> {
            invocation.callRealMethod(); // véritable insertion JPA, puis panne volontaire
            assertEquals(1L, traces(s));
            throw new IllegalStateException("PANNE_FICTIVE_APRES_AUDIT");
        }).when(audit).tracer(anyString(), anyString(), anyString(), anyString());

        IllegalStateException panne = assertThrows(IllegalStateException.class, () -> valider(s));
        assertEquals("PANNE_FICTIVE_APRES_AUDIT", panne.getMessage());
        assertTrue(bulletins.findBySalarieIdOrderByPeriodeDesc(s.getId()).isEmpty());
        assertEquals(0L, traces(s));
    }

    @Test
    void validationReussie_conserveBulletinEtTrace() {
        Salarie s = salarieFictif();
        assertEquals("redirect:/paie", valider(s));
        var bs = bulletins.findBySalarieIdOrderByPeriodeDesc(s.getId());
        assertEquals(1, bs.size());
        assertEquals(302_792L, bs.get(0).getNetAPayer().longValue());
        assertEquals(406_700L, bs.get(0).getCoutEmployeur().longValue());
        assertEquals(1L, traces(s));
    }

    @Test
    void secondeValidationNeCreeNiBulletinNiTraceSupplementaire() {
        Salarie s = salarieFictif();
        valider(s);
        assertThrows(DataIntegrityViolationException.class, () -> valider(s));
        assertEquals(1, bulletins.findBySalarieIdOrderByPeriodeDesc(s.getId()).size());
        assertEquals(1L, traces(s));
    }
    @Test
    void validationSansSimulationRefusee() {
        Salarie s = salarieFictif();
        assertThrows(ResponseStatusException.class, () -> controller.valider(s.getId(), PERIODE,
                "inconnue", () -> "fixture-paie", new MockHttpSession()));
        assertTrue(bulletins.findBySalarieIdOrderByPeriodeDesc(s.getId()).isEmpty());
        assertEquals(0L, traces(s));
    }

    @Test
    void primesSimuleesConserveesDansBulletin() {
        Salarie s = salarieFictif();
        var attendu = new PaieService(Parametres.defaut()).calculer(350_000L, 20_000L, 25_000L, 15_000L);
        when(paie.calculerPourPeriode(YearMonth.parse(PERIODE), 350_000L, 20_000L, 25_000L, 15_000L))
                .thenReturn(new PaieService.CalculVersionne(attendu, "fixture-m15"));
        var session = new MockHttpSession(); var model = new ExtendedModelMap();
        controller.calculer(s.getId(), PERIODE, 20_000L, 25_000L, 15_000L, model, () -> "fixture-paie", session);
        controller.valider(s.getId(), PERIODE, (String) model.get("simulationId"), () -> "fixture-paie", session);
        var b = bulletins.findBySalarieIdOrderByPeriodeDesc(s.getId()).get(0);
        assertEquals(attendu.netAPayer(), b.getNetAPayer().longValue());
        assertEquals(attendu.coutEmployeur(), b.getCoutEmployeur().longValue());
        assertEquals(1L, traces(s));
    }
    @Test
    void ancienneSimulationEtChangementM15Refuses() {
        Salarie s = salarieFictif();
        var session = new MockHttpSession();
        var premier = new ExtendedModelMap(); var second = new ExtendedModelMap();
        controller.calculer(s.getId(), PERIODE, 0, 0, 0, premier, () -> "fixture-paie", session);
        controller.calculer(s.getId(), PERIODE, 0, 0, 0, second, () -> "fixture-paie", session);
        assertThrows(ResponseStatusException.class, () -> controller.valider(s.getId(), PERIODE,
                (String) premier.get("simulationId"), () -> "fixture-paie", session));
        when(paie.calculerPourPeriode(YearMonth.parse(PERIODE), 350_000L, 0L, 0L, 0L))
                .thenReturn(new PaieService.CalculVersionne(new PaieService(Parametres.defaut()).calculer(350_000L), "autre-m15"));
        assertThrows(ResponseStatusException.class, () -> controller.valider(s.getId(), PERIODE,
                (String) second.get("simulationId"), () -> "fixture-paie", session));
        assertTrue(bulletins.findBySalarieIdOrderByPeriodeDesc(s.getId()).isEmpty());
        assertEquals(0L, traces(s));
    }
}
