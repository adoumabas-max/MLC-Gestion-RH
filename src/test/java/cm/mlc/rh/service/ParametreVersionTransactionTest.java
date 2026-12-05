package cm.mlc.rh.service;

import cm.mlc.rh.domain.Utilisateur;
import cm.mlc.rh.repository.ParametreRepository;
import cm.mlc.rh.repository.UtilisateurRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@ActiveProfiles("test")
@Import({ParametreService.class, ParametreEditionService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ParametreVersionTransactionTest {
    @Autowired ParametreRepository repo;
    @Autowired UtilisateurRepository users;
    @Autowired ParametreEditionService edition;
    @Autowired ParametreService lecture;
    @MockBean AuditService audit;

    @Test void panneDuJournalAnnuleToutLeJeu() {
        var u = new Utilisateur(); u.setLogin("fixture-m15-transaction");
        u.setRole("DRH"); u.setSociete("MLC"); users.saveAndFlush(u);
        var date = YearMonth.from(ParametreService.aujourdHui()).plusMonths(2).atDay(1);
        assertTrue(repo.findByDateEffet(date).isEmpty());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                u.getLogin(), null, List.of(new SimpleGrantedAuthority("ROLE_DRH"))));
        try {
            doThrow(new IllegalStateException("panne fictive")).when(audit)
                    .tracer(anyString(), anyString(), anyString(), eq("MLC"));
            assertThrows(IllegalStateException.class,
                    () -> edition.ajouterVersion(Parametres.defaut(), date, "FICTIF"));
            assertTrue(repo.findByDateEffet(date).isEmpty());
            reset(audit);
            var p = Parametres.defaut(); p.smig = 72000;
            edition.ajouterVersion(p, date, "FICTIF");
            assertEquals(15, repo.findByDateEffet(date).size());
            assertEquals(72000, lecture.aLaDate(date).smig);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
