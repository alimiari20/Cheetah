package security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AdminAuthorizationLifetimeTest {
    @Test
    void logoutDuringPasswordPromptEndsThePendingLogin() {
        var session = new AdminSession();
        assertFalse(session.signIn(() -> {
            session.logout();
            return true;
        }, () -> fail("Interrupted sign-in must stop before code verification")));
        assertFalse(session.isAuthenticated());
    }

    @Test
    void pendingEnrollmentCannotWriteAfterNestedSignIn() {
        var session = new AdminSession();
        Runnable pending = session.guardCurrentGeneration();
        assertDoesNotThrow(pending::run);
        assertTrue(session.signIn(true, () -> true));
        assertThrows(SecurityException.class, pending::run);
    }

    @Test
    void logoutAndReloginDoNotReactivateOldWork() {
        var session = new AdminSession();
        assertThrows(SecurityException.class, session::captureAuthorization);
        assertTrue(session.signIn(true, () -> true));
        var first = session.captureAuthorization();
        assertTrue(first.getAsBoolean());
        session.logout();
        assertFalse(first.getAsBoolean());
        assertFalse(session.signIn(true, () -> false));
        assertFalse(first.getAsBoolean());
        assertTrue(session.signIn(true, () -> true));
        assertFalse(first.getAsBoolean());
        assertTrue(session.captureAuthorization().getAsBoolean());
    }
}
