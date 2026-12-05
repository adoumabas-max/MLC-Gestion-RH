package cm.mlc.rh.security;

import cm.mlc.rh.domain.Bulletin;
import cm.mlc.rh.domain.Salarie;
import cm.mlc.rh.domain.Utilisateur;
import cm.mlc.rh.repository.BulletinRepository;
import cm.mlc.rh.repository.SalarieRepository;
import cm.mlc.rh.repository.UtilisateurRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountAccessTest {
    @Test
    void compteCourantEtRoleDoiventCorrespondre() {
        var repo = mock(UtilisateurRepository.class);
        var access = new AccountAccess(repo);
        var auth = new UsernamePasswordAuthenticationToken("fixture", null,
                List.of(new SimpleGrantedAuthority("ROLE_DRH")));
        assertFalse(access.autorise(null, "DRH"));
        when(repo.findByLogin("fixture")).thenReturn(Optional.empty());
        assertFalse(access.autorise(auth, "DRH"));
        var u = new Utilisateur(); u.setSociete("MLC"); u.setRole("DRH");
        when(repo.findByLogin("fixture")).thenReturn(Optional.of(u));
        assertTrue(access.autorise(auth, "DRH,PAIE"));
        assertFalse(access.autorise(auth, "PAIE"));
        u.setRole("PAIE");
        assertFalse(access.autorise(auth, "DRH,PAIE"));
        u.setRole("DRH"); u.setSociete("AUTRE");
        assertFalse(access.autorise(auth, "DRH"));
        u.setSociete("mlc");
        assertFalse(access.autorise(auth, "DRH"));
        u.setSociete("MLC");
        assertFalse(access.autorise(auth, null));
    }

    @Test
    void filtreSocieteAvantRequeteBulletins() {
        var salaries = mock(SalarieRepository.class);
        var bulletins = mock(BulletinRepository.class);
        var a = new Salarie(); a.setId(1L); a.setSociete("MLC");
        var b = new Salarie(); b.setId(2L); b.setSociete("AUTRE");
        var c = new Salarie(); c.setId(3L); c.setSociete("mlc");
        when(salaries.findBySociete("MLC")).thenReturn(List.of(a,b,c));
        var bulletin = new Bulletin(); bulletin.setSalarieId(1L);
        when(bulletins.findBySalarieIdIn(List.of(1L))).thenReturn(List.of(bulletin));
        assertEquals(List.of(a), AccountAccess.salariesMlc(salaries));
        assertEquals(List.of(bulletin), AccountAccess.bulletinsMlc(bulletins,salaries));
        verify(bulletins).findBySalarieIdIn(List.of(1L));
        verifyNoMoreInteractions(bulletins);
        when(salaries.findBySociete("MLC")).thenReturn(List.of(b,c));
        assertTrue(AccountAccess.bulletinsMlc(bulletins,salaries).isEmpty());
        verifyNoMoreInteractions(bulletins);
    }
    @Test void comptesDemoSontToujoursRefuses() {
        var comptes = mock(UtilisateurRepository.class);
        var access = new AccountAccess(comptes);
        for (String login : java.util.List.of("drh", "PAIE", "audit")) {
            var auth = new UsernamePasswordAuthenticationToken(login, null,
                    java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_DRH")));
            assertFalse(access.autorise(auth, "DRH,PAIE,AUDITEUR"));
        }
        verifyNoInteractions(comptes);
        assertFalse(AccountAccess.compteDemo("fixture-nominative"));
    }
}
