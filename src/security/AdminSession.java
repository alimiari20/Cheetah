package security;

import java.util.function.BooleanSupplier;

public final class AdminSession {
    private boolean authenticated;
    private long signInGeneration;

    public boolean signIn(boolean passwordAccepted, BooleanSupplier verifyCode) {
        return signIn(() -> passwordAccepted, verifyCode);
    }

    public boolean signIn(BooleanSupplier verifyPassword, BooleanSupplier verifyCode) {
        logout();
        long generation = signInGeneration;
        if (!verifyPassword.getAsBoolean() || generation != signInGeneration
                || !verifyCode.getAsBoolean() || generation != signInGeneration) {
            return false;
        }
        authenticated = true;
        return true;
    }

    public boolean isAuthenticated() {
        return authenticated;
    }

    public void requireAuthenticated() {
        if (!authenticated) {
            throw new SecurityException("Administrator authentication is required.");
        }
    }

    /** A capability for work started by the currently authenticated EDT session. */
    public BooleanSupplier captureAuthorization() {
        requireAuthenticated();
        long generation = signInGeneration;
        return () -> authenticated && generation == signInGeneration;
    }

    /** Reject deferred writes if logout or another sign-in interrupted a modal prompt. */
    public Runnable guardCurrentGeneration() {
        long generation = signInGeneration;
        return () -> {
            if (generation != signInGeneration) {
                throw new SecurityException("Administrator authentication is required.");
            }
        };
    }

    public void logout() {
        signInGeneration++;
        authenticated = false;
    }
}
