package security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AdminAuthorizationLifetimeTest {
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
