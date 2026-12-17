package security;

import com.cheetahludo.Main;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Raghad Tarabeh / Iteration 3: the prepared administrator account that comes with the JAR (US14, US16).
 * All passwords and codes here are made up for the test.
 */
class EvaluationAccountTest {
    @TempDir Path directory;
    private AdminAuthService auth;
    private Path bundle;

    @BeforeEach
    void setUp() {
        auth = new AdminAuthService(new AdminCredentialRepository(directory.resolve("profile")));
        bundle = directory.resolve("test.verifiers");
    }

    private static char[] password() { return "bundle-test-password".toCharArray(); }
    private static char[] code() { return "bundle-test-code-1".toCharArray(); }

    // UT-RT-141
    @Test
    void theAccountFromTheBundleAcceptsItsPassword() throws IOException {
        auth.writeEvaluationBundle(bundle, password(), code());
        auth.importEvaluationBundle(bundle);
        assertTrue(auth.verify(AdminAuthService.Factor.PASSWORD, password()));
    }

    // UT-RT-142
    @Test
    void theAccountFromTheBundleAcceptsItsCode() throws IOException {
        auth.writeEvaluationBundle(bundle, password(), code());
        auth.importEvaluationBundle(bundle);
        assertTrue(auth.verify(AdminAuthService.Factor.CODE, code()));
    }

    // UT-RT-143
    @Test
    void theBundleDoesNotContainThePassword() throws IOException {
        auth.writeEvaluationBundle(bundle, password(), code());
        assertFalse(Files.readString(bundle).contains(new String(password())));
    }

    // UT-RT-144
    @Test
    void anExistingAccountIsNotReplaced() throws IOException {
        auth.provision("own-account-password".toCharArray(), "own-account-code-1".toCharArray());
        auth.writeEvaluationBundle(bundle, password(), code());
        auth.importEvaluationBundle(bundle);
        assertFalse(auth.verify(AdminAuthService.Factor.PASSWORD, password()));
    }

    // UT-RT-145
    @Test
    void aMissingBundleGivesAClearMessage() {
        var error = assertThrows(IOException.class, () -> auth.importEvaluationBundle(bundle));
        assertEquals("Evaluation credentials are missing from this installation.", error.getMessage());
    }

    // UT-RT-146
    @Test
    void aDamagedBundleCreatesNoAccount() throws IOException {
        Files.writeString(bundle, "damaged");
        assertThrows(IOException.class, () -> auth.importEvaluationBundle(bundle));
        assertFalse(auth.isProvisioned());
    }

    // UT-RT-147
    @Test
    void theBundleOfTheGameCreatesAnAccount() throws IOException {
        auth.importEvaluationBundle(Main.evaluationBundlePath());
        assertTrue(auth.isProvisioned());
    }

    // UT-RT-148
    @Test
    void aGeneratedCodeHas32HexadecimalCharacters() {
        assertTrue(new String(auth.generateCode()).matches("[0-9a-f]{32}"));
    }

    // UT-RT-149
    @Test
    void aNewCodeIsGeneratedEveryTime() {
        assertNotEquals(new String(auth.generateCode()), new String(auth.generateCode()));
    }
}
