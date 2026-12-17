package security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Raghad Tarabeh / Iteration 3: the administrator files are saved although another task reads them.
 * Windows refuses to replace a file that is open, and the database copy reads these files in the background.
 */
class BusySecurityFileTest {
    @TempDir Path directory;

    // UT-RT-161
    @Test
    void theEmailIsSavedWhenTheFileIsReadForAMoment() throws Exception {
        var email = new AdminEmailRepository(directory);
        email.saveFirstEmail("first@example.com");
        whileReading("admin.email", () -> email.updateEmail("second@example.com"));
        assertEquals(Optional.of("second@example.com"), email.load());
    }

    // UT-RT-162
    @Test
    void theAttemptCounterIsSavedWhenTheFileIsReadForAMoment() throws Exception {
        var lockout = new AdminLockoutRepository(directory.resolve("admin.lockout"));
        lockout.save(1, 0);
        whileReading("admin.lockout", () -> lockout.save(2, 0));
        assertEquals(2, lockout.load().failedAttempts());
    }

    // UT-RT-163
    @Test
    void theAccountIsSavedWhenTheFileIsReadForAMoment() throws Exception {
        var credentials = new AdminCredentialRepository(directory);
        var auth = new AdminAuthService(credentials);
        auth.provision("test-password-for-files".toCharArray(), "test-code-for-files".toCharArray());
        var account = credentials.load();
        whileReading("admin.credentials", () -> credentials.save(account));
        assertTrue(auth.verify(AdminAuthService.Factor.CODE, "test-code-for-files".toCharArray()));
    }

    // UT-RT-164
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void aFileThatStaysOpenIsReportedAndKeepsItsOldContent() throws Exception {
        var email = new AdminEmailRepository(directory);
        email.saveFirstEmail("first@example.com");
        try (InputStream reader = Files.newInputStream(directory.resolve("admin.email"))) {
            assertThrows(IOException.class, () -> email.updateEmail("second@example.com"));
        }
        assertEquals(Optional.of("first@example.com"), email.load());
        try (var files = Files.list(directory)) {
            assertEquals(1, files.count(), "no temporary file is left");
        }
    }

    private interface Save { void run() throws IOException; }

    /** Saves while another task has the file open for 300 ms. */
    private void whileReading(String name, Save save) throws Exception {
        InputStream reader = Files.newInputStream(directory.resolve(name));
        var closing = CompletableFuture.runAsync(() -> {
            try (reader) {
                Thread.sleep(300);
            } catch (IOException | InterruptedException failure) {
                throw new IllegalStateException(failure);
            }
        });
        try {
            save.run();
        } finally {
            closing.get(5, TimeUnit.SECONDS);
        }
    }
}
