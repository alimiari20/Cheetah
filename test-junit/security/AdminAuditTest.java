package security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static security.AdminAudit.Method.CODE;
import static security.AdminAudit.Method.PASSWORD;
import static security.AdminAudit.Type.BLOCKED;
import static security.AdminAudit.Type.ERROR;
import static security.AdminAudit.Type.LOGIN_CHECK;
import static security.AdminAudit.Type.REAUTH_CHECK;

/** Raghad Tarabeh / Iteration 3: the log of administrator sign-ins and its statistics (US14). */
class AdminAuditTest {
    private static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");

    @TempDir Path directory;
    private AdminAuthService auth;
    private AdminAudit audit;
    private AdminSession admin;

    @BeforeEach
    void setUp() {
        auth = new AdminAuthService(new AdminCredentialRepository(directory));
        audit = auditIn(directory.resolve("audit.tsv"));
        admin = new AdminSession();
        admin.signIn(true, () -> true);
    }

    private static AdminAudit auditIn(Path file) {
        return new AdminAudit(new SecurityEventRepository(file), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private void createAccount() throws IOException {
        auth.provision(password(), "test-code-for-audit".toCharArray());
    }

    /** A made-up value that exists only in the temporary folder of the test. */
    private static char[] password() { return "test-password-for-audit".toCharArray(); }

    private static AdminAudit.Event login(Duration ago, boolean success) {
        return new AdminAudit.Event(NOW.minus(ago), LOGIN_CHECK, PASSWORD, success);
    }

    // UT-RT-129
    @Test
    void aCorrectPasswordIsWrittenAsASuccess() throws IOException {
        createAccount();
        assertTrue(audit.verify(auth, AdminAuthService.Factor.PASSWORD, password(), true));
        assertEquals(List.of(new AdminAudit.Event(NOW, LOGIN_CHECK, PASSWORD, true)), audit.read(admin).events());
    }

    // UT-RT-130
    @Test
    void aWrongCodeIsWrittenAsAFailure() throws IOException {
        createAccount();
        assertFalse(audit.verify(auth, AdminAuthService.Factor.CODE, "wrong".toCharArray(), false));
        assertEquals(List.of(new AdminAudit.Event(NOW, REAUTH_CHECK, CODE, false)), audit.read(admin).events());
    }

    // UT-RT-131
    @Test
    void aCheckThatCannotRunIsWrittenAsAnError() throws IOException {
        // no account was created, so the check itself fails
        assertThrows(IOException.class,
                () -> audit.verify(auth, AdminAuthService.Factor.PASSWORD, password(), true));
        assertEquals(List.of(new AdminAudit.Event(NOW, ERROR, PASSWORD, false)), audit.read(admin).events());
    }

    // UT-RT-132
    @Test
    void aBlockedAttemptIsWritten() throws IOException {
        audit.blocked(AdminAuthService.Factor.CODE);
        assertEquals(List.of(new AdminAudit.Event(NOW, BLOCKED, CODE, false)), audit.read(admin).events());
    }

    // UT-RT-133
    @Test
    void theLogNeverContainsThePassword() throws IOException {
        createAccount();
        audit.verify(auth, AdminAuthService.Factor.PASSWORD, password(), true);
        assertFalse(Files.readString(directory.resolve("audit.tsv")).contains(new String(password())));
    }

    // UT-RT-134
    @Test
    void theLogIsClosedWithoutAnAdministrator() {
        assertThrows(SecurityException.class, () -> audit.read(new AdminSession()));
    }

    // UT-RT-135
    @Test
    void aBrokenLogDoesNotChangeTheSignInResult() throws IOException {
        createAccount();
        Path notAFolder = Files.writeString(directory.resolve("file"), "");
        AdminAudit broken = auditIn(notAFolder.resolve("audit.tsv"));
        assertTrue(broken.verify(auth, AdminAuthService.Factor.PASSWORD, password(), true));
        assertTrue(broken.read(admin).incomplete());
    }

    // UT-RT-136
    @Test
    void theStatisticsCountSuccessesAndFailures() {
        var statistics = AdminAudit.statistics(List.of(login(Duration.ofHours(3), true),
                login(Duration.ofHours(2), false), login(Duration.ofHours(1), true), login(Duration.ofHours(4), true)), NOW);
        assertEquals(new AdminAudit.Statistics(3, 1, 1, NOW.minus(Duration.ofHours(1)), NOW.minus(Duration.ofHours(2))),
                statistics);
    }

    // UT-RT-137
    @Test
    void theSuccessRateIsTheShareOfSuccessfulSignIns() {
        assertEquals(.75, new AdminAudit.Statistics(3, 1, 0, null, null).successRate(), 1e-9);
    }

    // UT-RT-138
    @Test
    void theSuccessRateIsZeroWithoutSignIns() {
        assertEquals(0, AdminAudit.statistics(List.of(), NOW).successRate(), 1e-9);
    }

    // UT-RT-139
    @Test
    void onlyTheLast24HoursCountAsRecentFailures() {
        var events = List.of(login(Duration.ofHours(24), false), login(Duration.ofHours(24).plusSeconds(1), false));
        assertEquals(1, AdminAudit.statistics(events, NOW).failuresLastDay());
    }

    // UT-RT-140
    @Test
    void checksAfterTheSignInAreNotCountedAsSignIns() {
        var events = List.of(new AdminAudit.Event(NOW, REAUTH_CHECK, CODE, false));
        assertEquals(0, AdminAudit.statistics(events, NOW).total());
    }
}
