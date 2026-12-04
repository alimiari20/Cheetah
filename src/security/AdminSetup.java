package security;

import java.io.Console;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;

public final class AdminSetup {
    private AdminSetup() {}

    public static void main(String[] args) {
        run(null);
    }

    public static void createEvaluationBundle(Path destination) {
        run(destination);
    }

    private static void run(Path destination) {
        Console console = System.console();
        if (console == null) {
            System.err.println("Administrator credential setup requires an interactive terminal.");
            return;
        }

        AdminAuthService auth = new AdminAuthService();
        if (destination == null && auth.isProvisioned()) {
            console.printf("An administrator account already exists.%n");
            return;
        }

        console.printf("%s%n", destination == null
                ? "Set up administrator access for this operating-system account."
                : "Enter dedicated evaluation credentials. Use different, randomly generated secrets.");
        char[] password = readConfirmed(console, "Administrator password (12+ characters): ", "Confirm password: ");
        if (password == null) {
            return;
        }

        try {
            char[] code = readConfirmed(console, "Authentication Code (16 to 128 characters): ", "Confirm code: ");
            if (code == null) {
                return;
            }
            try {
                if (destination == null) {
                    auth.provision(password, code);
                    console.printf("Administrator account created. Open the JAR and select Admin Login.%n");
                } else {
                    auth.writeEvaluationBundle(destination, password, code);
                    console.printf("Evaluation verifier bundle created.%n");
                }
            } finally {
                Arrays.fill(code, '\0');
            }
        } catch (IOException | IllegalArgumentException ex) {
            System.err.println("Administrator setup failed. " + ex.getMessage());
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private static char[] readConfirmed(Console console, String prompt, String confirmPrompt) {
        char[] secret = console.readPassword("%s", prompt);
        if (secret == null) {
            return null;
        }
        char[] confirm = console.readPassword("%s", confirmPrompt);
        try {
            if (Arrays.equals(secret, confirm)) {
                return secret;
            }
            Arrays.fill(secret, '\0');
            console.printf("Entries did not match. Run setup again.%n");
            return null;
        } finally {
            if (confirm != null) {
                Arrays.fill(confirm, '\0');
            }
        }
    }
}
