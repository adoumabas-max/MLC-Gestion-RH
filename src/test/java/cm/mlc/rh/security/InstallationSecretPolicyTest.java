package cm.mlc.rh.security;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InstallationSecretPolicyTest {
    private static final String SQL = "fixture-" + "x".repeat(20);
    private static final String JWT = "fixture-" + "y".repeat(40);
    private static final String H2 = "jdbc:h2:mem:mlc;MODE=MySQL;DB_CLOSE_DELAY=-1";

    @Test void configurationExpliciteAcceptee() {
        assertDoesNotThrow(() -> InstallationSecretPolicy.verifier(SQL, JWT, SQL, JWT));
    }
    @Test void replisInterditsSansVariables() {
        assertThrows(IllegalStateException.class, () -> InstallationSecretPolicy.verifier(null, JWT, SQL, JWT));
        assertThrows(IllegalStateException.class, () -> InstallationSecretPolicy.verifier(SQL, null, SQL, JWT));
        assertThrows(IllegalStateException.class, () -> InstallationSecretPolicy.verifier(" ", JWT, SQL, JWT));
        assertThrows(IllegalStateException.class, () -> InstallationSecretPolicy.verifier(SQL, " ", SQL, JWT));
    }
    @Test void cleCourteOuPartageeInterdite() {
        assertThrows(IllegalStateException.class, () -> InstallationSecretPolicy.verifier(SQL, "x", SQL, "x"));
        assertThrows(IllegalStateException.class, () -> InstallationSecretPolicy.verifier(JWT, JWT, JWT, JWT));
    }
    @Test void surchargesEffectivesRefuseesSansExposerLesValeurs() {
        var e = assertThrows(IllegalStateException.class,
                () -> InstallationSecretPolicy.verifier(SQL, JWT, "autre-fixture", JWT));
        assertFalse(e.getMessage().contains(SQL));
        assertFalse(e.getMessage().contains(JWT));
        assertFalse(e.getMessage().contains("autre-fixture"));
        assertThrows(IllegalStateException.class, () -> InstallationSecretPolicy.verifier(SQL, JWT, SQL, "autre-fixture"));
    }
    @Test void exceptionLimiteeAuxTestsMemoire() {
        assertTrue(InstallationSecretPolicy.testMemoireAutorise(true, true, H2, false));
        assertFalse(InstallationSecretPolicy.testMemoireAutorise(false, true, H2, false));
        assertFalse(InstallationSecretPolicy.testMemoireAutorise(true, false, H2, false));
        assertFalse(InstallationSecretPolicy.testMemoireAutorise(true, true, H2, true));
        assertFalse(InstallationSecretPolicy.testMemoireAutorise(true, true, "jdbc:mysql://localhost/fixture", false));
        assertFalse(InstallationSecretPolicy.testMemoireAutorise(true, true, H2 + ";INIT=RUNSCRIPT", false));
        assertFalse(InstallationSecretPolicy.testMemoireAutorise(true, true, null, false));
    }
}
