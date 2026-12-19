package security;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static security.AdminAuthService.Factor.*;

class AdminStateRecoveryTest {
    @TempDir Path dir;
    final char[] password = "local-test-password".toCharArray();
    final char[] code = "independent-test-code".toCharArray();

    AdminAuthService open() {
        return new AdminAuthService(new AdminCredentialRepository(dir));
    }

    @Test void deletedOrRewrittenMirrorsCannotResetEitherFactorWithoutDatabase() throws Exception {
        assertFalse(open().isProvisioned());
        open().provision(password, code);
        for (int i = 0; i < 5; i++) assertFalse(open().verify(PASSWORD, code));
        assertFalse(open().verify(CODE, password));
        var seconds = open().attempts(PASSWORD).lockedSeconds();
        assertTrue(seconds > 0 && seconds <= 300);
        Files.delete(dir.resolve("admin.lockout"));
        Files.writeString(dir.resolve("admin.code.lockout"), "broken");
        Files.delete(dir.resolve("admin.credentials"));
        assertTrue(open().isProvisioned());
        assertThrows(IOException.class, () -> open().provision(code, password));
        assertThrows(IOException.class, () -> open().verify(PASSWORD, password));
        Files.writeString(dir.resolve("admin.lockout"), "0\n0");
        assertThrows(IOException.class, () -> open().verify(PASSWORD, password));
        assertEquals(4, open().attempts(CODE).remaining());
        assertTrue(open().verify(CODE, code));
        assertTrue(open().attempts(PASSWORD).lockedSeconds() > 0);
        assertTrue(open().attempts(PASSWORD).lockedSeconds() <= seconds);
    }

    @Test void legacyCountersMigrateBeforeAuthentication() throws Exception {
        var auth = open();
        var encoder = java.util.Base64.getEncoder();
        var salt = auth.generateSalt();
        Files.write(dir.resolve("admin.credentials"), List.of("PBKDF2WithHmacSHA256",
                encoder.encodeToString(salt), encoder.encodeToString(auth.hashPassword(password, salt))));
        Files.writeString(dir.resolve("admin.lockout"), "4\n0");
        assertEquals(1, auth.attempts(PASSWORD).remaining());
        Files.delete(dir.resolve("admin.lockout"));
        assertEquals(1, open().attempts(PASSWORD).remaining());
        assertTrue(open().verify(PASSWORD, password));
        open().replaceCode(null, code);
        Files.delete(dir.resolve("admin.credentials"));
        assertTrue(open().verify(CODE, code));
    }

    @Test void invalidStateCannotDowngradeToLegacyOrImport() throws Exception {
        open().provision(password, code);
        Path state = dir.resolve("admin.state");
        var original = Files.readString(state);
        Files.writeString(state, original.replace("SECURITY-1\n0", "SECURITY-1\n1"));
        assertThrows(IOException.class, () -> open().verify(PASSWORD, password));
        Files.delete(state);
        Files.delete(dir.resolve("admin.credentials"));
        assertTrue(open().isProvisioned());
        assertThrows(IOException.class, () -> open().provision(password, code));
        open().importEvaluationBundle(dir.resolve("absent"));
        assertFalse(Files.exists(dir.resolve("admin.credentials")));
        Files.writeString(state, original);
        assertTrue(open().verify(PASSWORD, password));
    }
}
