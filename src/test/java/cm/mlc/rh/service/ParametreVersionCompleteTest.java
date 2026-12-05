package cm.mlc.rh.service;

import cm.mlc.rh.domain.Parametre;
import cm.mlc.rh.domain.Utilisateur;
import cm.mlc.rh.repository.ParametreRepository;
import cm.mlc.rh.repository.UtilisateurRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ParametreVersionCompleteTest {
    private final ParametreRepository repo = mock(ParametreRepository.class);
    private final UtilisateurRepository users = mock(UtilisateurRepository.class);
    private final AuditService audit = mock(AuditService.class);
    private final ParametreService lecture = new ParametreService(repo);
    private final ParametreEditionService edition = new ParametreEditionService(repo, users, audit);
    private final LocalDate date = YearMonth.from(ParametreService.aujourdHui()).plusMonths(1).atDay(1);

    @AfterEach void nettoyer() { SecurityContextHolder.clearContext(); }

    private void acteur(String societe) {
        var u = new Utilisateur(); u.setSociete(societe); u.setRole("DRH");
        when(users.findByLogin("fictif")).thenReturn(Optional.of(u));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "fictif", null, List.of(new SimpleGrantedAuthority("ROLE_DRH"))));
    }
    private Parametre ligne(String cle, String valeur, LocalDate d) {
        var p = new Parametre(); p.setCle(cle); p.setValeur(valeur); p.setDateEffet(d); return p;
    }
    @Test void historiqueNeCompletePasLesValeursManquantes() {
        when(repo.findByDateEffetLessThanEqualOrderByDateEffetAscIdAsc(date))
                .thenReturn(List.of(ligne("smig", "60000", date)));
        assertThrows(IllegalStateException.class, () -> lecture.aLaDate(date));
    }
    @Test void jeuCompletReluSansSubstitution() {
        var p = Parametres.defaut(); p.smig = 71000; p.pvidPat = .03;
        when(repo.findByDateEffetLessThanEqualOrderByDateEffetAscIdAsc(date)).thenReturn(
                ParametresCodec.encoder(p).entrySet().stream().map(e -> ligne(e.getKey(), e.getValue(), date)).toList());
        assertEquals(ParametresCodec.encoder(p), ParametresCodec.encoder(lecture.aLaDate(date)));
    }
    @Test void ecritureCompletePuisJournal() {
        acteur("MLC");
        edition.ajouterVersion(Parametres.defaut(), date, "RECETTE-FICTIVE");
        var ordre = inOrder(repo, audit);
        ordre.verify(repo).findByDateEffet(date);
        ordre.verify(repo).saveAllAndFlush(argThat(v -> java.util.stream.StreamSupport.stream(v.spliterator(), false).count() == 15));
        ordre.verify(audit).tracer(eq("fictif"), anyString(), contains("RECETTE-FICTIVE"), eq("MLC"));
    }
    @Test void datesEnCoursDeMoisRefuseesAvantEcritureEtJournal() {
        acteur("MLC");
        YearMonth premier = YearMonth.from(date);
        for (int mois = 0; mois < 12; mois++) {
            YearMonth periode = premier.plusMonths(mois);
            for (int jour = 2; jour <= periode.lengthOfMonth(); jour++) {
                LocalDate effet = periode.atDay(jour);
                assertThrows(IllegalArgumentException.class,
                        () -> edition.ajouterVersion(Parametres.defaut(), effet, "FICTIF"));
            }
        }
        verifyNoInteractions(repo, audit);
    }
    @Test void dateExistanteEtSocieteEtrangereRefusees() {
        acteur("MLC"); when(repo.findByDateEffet(date)).thenReturn(List.of(ligne("smig", "60000", date)));
        assertThrows(IllegalStateException.class, () -> edition.ajouterVersion(Parametres.defaut(), date, "FICTIF"));
        acteur("AUTRE");
        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> edition.ajouterVersion(Parametres.defaut(), date, "FICTIF"));
        verify(repo, never()).saveAllAndFlush(anyList()); verifyNoInteractions(audit);
    }
    @Test void remplacementNonAuditeInterdit() {
        assertThrows(IllegalStateException.class, () -> lecture.remplacer(Parametres.defaut()));
        verifyNoInteractions(repo, audit);
    }
}
