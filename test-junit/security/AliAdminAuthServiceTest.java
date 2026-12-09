package security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;
import static security.AdminAuthService.Factor.CODE;
import static security.AdminAuthService.Factor.PASSWORD;

class AliAdminAuthServiceTest {
    @TempDir Path directory;
    private AdminAuthService auth;
    private char[] password;
    private char[] code;

    @BeforeEach
    void createIsolatedService() {
        auth = reopen();
        password = "QA-password-fixture".toCharArray();
        code = "QA-auth-code-fixture".toCharArray();
    }

    private AdminAuthService reopen() {
        return new AdminAuthService(new AdminCredentialRepository(directory));
    }

    @AfterEach
    void eraseTestSecrets() {
        Arrays.fill(password, '\0');
        Arrays.fill(code, '\0');
    }

    @Test
    void acceptsProvisionedPassword() throws IOException {
        auth.provision(password, code);
        assertTrue(auth.verify(PASSWORD, password));
    }

    @Test
    void rejectsIncorrectPassword() throws IOException {
        auth.provision(password, code);
        assertFalse(auth.verify(PASSWORD, "incorrect".toCharArray()));
    }

    @Test
    void rejectsEmptyPassword() throws IOException {
        auth.provision(password, code);
        assertFalse(auth.verify(PASSWORD, new char[0]));
    }

    @Test
    void rejectsMissingPassword() throws IOException {
        auth.provision(password, code);
        assertFalse(auth.verify(PASSWORD, null));
    }

    @Test
    void verificationRequiresProvisionedCredentials() {
        assertThrows(IOException.class, () -> auth.verify(PASSWORD, password));
    }

    @Test
    void rejectsBlankPasswordAtSetup() {
        assertThrows(IllegalArgumentException.class, () -> auth.provision(" ".repeat(12).toCharArray(), code));
        assertFalse(auth.isProvisioned());
    }

    @Test
    void passwordFailureConsumesOnlyOnePasswordAttempt() throws IOException {
        auth.provision(password, code);
        auth.verify(PASSWORD, code);
        assertEquals(4, auth.attempts(PASSWORD).remaining());
        assertEquals(5, auth.attempts(CODE).remaining());
    }

    @Test
    void fifthFailureStartsFiveMinuteLockout() throws IOException {
        auth.provision(password, code);
        for (int i = 0; i < 4; i++) auth.verify(PASSWORD, code);
        assertEquals(0, auth.attempts(PASSWORD).lockedSeconds());
        auth.verify(PASSWORD, code);
        long seconds = auth.attempts(PASSWORD).lockedSeconds();
        assertTrue(seconds > 0 && seconds <= 300);
    }

    @Test
    void correctPasswordCannotOverrideActiveLockoutAfterRestart() throws IOException {
        auth.provision(password, code);
        new AdminLockoutRepository(directory.resolve("admin.lockout")).save(0, Long.MAX_VALUE / 2);
        assertThrows(IOException.class, () -> reopen().verify(PASSWORD, password));
    }

    @Test
    void acceptsPasswordAfterLockoutExpires() throws IOException {
        auth.provision(password, code);
        new AdminLockoutRepository(directory.resolve("admin.lockout")).save(0, 1);
        assertTrue(auth.verify(PASSWORD, password));
    }

    @Test
    void bothFactorsSurviveReopeningTheLocalStore() throws IOException {
        auth.provision(password, code);
        AdminAuthService restarted = reopen();
        assertTrue(restarted.verify(PASSWORD, password));
        assertTrue(restarted.verify(CODE, code));
    }

    @Test
    void corruptedAccountCannotAuthenticateOrBeAutomaticallyReplaced() throws IOException {
        Files.writeString(directory.resolve("admin.credentials"), "damaged");
        assertThrows(IOException.class, () -> auth.verify(PASSWORD, password));
        assertThrows(IOException.class, () -> auth.provision(password, code));
    }

    @Test
    void incompleteTwoFactorRecordFailsClosed() throws IOException {
        auth.provision(password, code);
        Path file = directory.resolve("admin.credentials");
        Files.write(file, Files.readAllLines(file).subList(0, 3));
        assertThrows(IOException.class, () -> auth.verify(PASSWORD, password));
    }

    @Test
    void successfulVerificationClearsPreviousFailures() throws IOException {
        auth.provision(password, code);
        auth.verify(PASSWORD, code);
        auth.verify(PASSWORD, password);
        assertEquals(5, auth.attempts(PASSWORD).remaining());
    }
}
