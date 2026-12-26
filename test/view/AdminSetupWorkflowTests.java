package view;

import com.cheetahludo.Main;
import security.AdminAuthService;

import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Scanner;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Exercises the application entry point in two JVMs with one disposable home. */
public final class AdminSetupWorkflowTests {
    private static final String EVALUATION_EMAIL = "evaluation-profile@example.invalid";
    private static final String LOGIN = "Admin Login";
    private static final String CODE = "Authentication Code";

    public static void main(String[] args) throws Exception {
        if (args.length != 0) {
            try (var input = new Scanner(System.in)) {
                String password = input.nextLine();
                String code = input.nextLine();
                if ("create".equals(args[0])) create(password, code);
                else restart(password, code);
                System.exit(0);
            } catch (Throwable error) {
                error.printStackTrace();
                System.exit(1);
            }
        }
        Path home = Files.createTempDirectory("cheetah-admin-setup-");
        try {
            String password = UUID.randomUUID().toString();
            String code = UUID.randomUUID().toString();
            Path bundle = home.resolve("admin-evaluation.verifiers");
            var auth = new AdminAuthService();
            auth.writeEvaluationBundle(bundle, password.toCharArray(), code.toCharArray());
            Path application = home.resolve("Cheetah evaluation.jar");
            copyApplication(application);
            exercise(home, application, "create", password, code);
            byte[] saved = Files.readAllBytes(home.resolve(".cheetah-ludo/admin.credentials"));
            Files.delete(bundle);
            auth.writeEvaluationBundle(bundle, UUID.randomUUID().toString().toCharArray(),
                    UUID.randomUUID().toString().toCharArray());
            copyApplication(application);
            exercise(home, application, "restart", password, code);
            check(Arrays.equals(saved, Files.readAllBytes(home.resolve(".cheetah-ludo/admin.credentials"))),
                    "Replacing the application and its bundle preserved the existing account");
            System.out.println("Evaluation administrator workflow passed (fresh installation and replacement).");
        } finally {
            try (var paths = Files.walk(home)) {
                for (Path file : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private static void copyApplication(Path destination) throws Exception {
        Path application = Path.of(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        if (Files.isRegularFile(application)) {
            Files.copy(application, destination, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return;
        }
        // Anchor the class that finds the bundle to a disposable installation when production classes are exploded.
        try (var out = new java.util.jar.JarOutputStream(Files.newOutputStream(destination));
             var finder = security.EvaluationBundle.class.getResourceAsStream("EvaluationBundle.class")) {
            out.putNextEntry(new java.util.jar.JarEntry("security/EvaluationBundle.class"));
            finder.transferTo(out);
        }
    }

    private static void exercise(Path home, Path application, String phase, String password, String code) throws Exception {
        Path executable = Path.of(System.getProperty("java.home"), "bin", "java");
        var process = new ProcessBuilder(executable.toString(), "-Duser.home=" + home,
                "-cp", application + java.io.File.pathSeparator + System.getProperty("java.class.path"), AdminSetupWorkflowTests.class.getName(), phase)
                .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try (var input = new PrintWriter(process.getOutputStream())) {
            input.println(password);
            input.println(code);
        }
        try {
            check(process.waitFor(90, TimeUnit.SECONDS), "Timed out in " + phase);
            check(process.exitValue() == 0, "Desktop phase failed: " + phase);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                process.waitFor();
            }
        }
    }

    private static void create(String password, String code) throws Exception {
        var auth = new AdminAuthService();
        check(!auth.isProvisioned(), "Fresh profile");
        GameFrame frame = launch();

        for (boolean dark : new boolean[]{false, true}) {
            for (boolean hebrew : new boolean[]{false, true}) {
                edt(() -> { Theme.applyAppearance(dark); Messages.apply(hebrew); return null; });
                click(frame, "ADMIN LOGIN");
                JDialog login = dialog("Cheetah Ludo — " + LOGIN);
                edt(() -> {
                    check(auth.isProvisioned(), "Normal login opened with an imported account");
                    check(login.getComponentOrientation().isLeftToRight() != hebrew, "Login direction");
                    check(Theme.isDarkMode() == dark, "Login theme");
                    JPasswordField input = find(login, JPasswordField.class).get(0);
                    check(input.echoCharIsSet() && input.getPassword().length == 0, "Empty masked login");
                    return null;
                });
                click(login, "CANCEL");
                until("Login closed", () -> !login.isShowing());
            }
        }
        edt(() -> { Messages.apply(false); return null; });
        click(frame, "ADMIN LOGIN");
        JDialog login = dialog("Cheetah Ludo — " + LOGIN);

        enter(login, password);
        enter(dialog("Cheetah Ludo — " + CODE), code);
        until("Administrator dashboard", () -> button(frame, "QUESTION MANAGEMENT") != null);
        String initial = Files.readString(profileEmail());
        check(!initial.isBlank() && !initial.equals(EVALUATION_EMAIL), "Default profile was initialized");
        click(frame, "ACCOUNT SETTINGS");
        JDialog account = dialog("Cheetah Ludo — Account Settings");
        edt(() -> {
            var email = find(account, JTextField.class).get(0);
            check(initial.equals(email.getText()), "Configured default is shown");
            email.setText("invalid");
            return null;
        });
        click(account, "Save profile email");
        feedback(account, "Enter a valid email address.");
        check(initial.equals(Files.readString(profileEmail())), "Invalid input preserves the saved address");
        edt(() -> { find(account, JTextField.class).get(0).setText(EVALUATION_EMAIL); return null; });
        click(account, "Save profile email");
        feedback(account, "Profile email saved.");
        check(EVALUATION_EMAIL.equals(Files.readString(profileEmail())), "Profile saved locally");
        click(account, "CLOSE");
        until("Account Settings closed", () -> !account.isShowing());
        click(frame, "QUESTION MANAGEMENT");
        until("Question Management", frame::isQuestionAdminVisible);
        edt(() -> { frame.showMainMenu(); return null; });
        click(frame, "SECURITY DASHBOARD");
        until("Security Dashboard", () -> !find(frame, JTable.class).stream().filter(Component::isShowing).toList().isEmpty());
        edt(() -> { frame.showMainMenu(); return null; });
        click(frame, "PLAYER MODE");
        until("Logout", () -> button(frame, "ADMIN LOGIN") != null);
        check(edt(() -> button(frame, "QUESTION MANAGEMENT") == null), "Admin tools hidden after logout");
    }

    private static void restart(String password, String code) throws Exception {
        Path credentials = Path.of(System.getProperty("user.home"), ".cheetah-ludo", "admin.credentials");
        byte[] before = Files.readAllBytes(credentials);
        GameFrame frame = launch();
        click(frame, "ADMIN LOGIN");
        enter(dialog("Cheetah Ludo — " + LOGIN), password);
        enter(dialog("Cheetah Ludo — " + CODE), code);
        until("Persisted credentials accepted", () -> button(frame, "PLAYER MODE") != null);
        click(frame, "ACCOUNT SETTINGS");
        JDialog account = dialog("Cheetah Ludo — Account Settings");
        check(edt(() -> EVALUATION_EMAIL.equals(find(account, JTextField.class).get(0).getText())),
                "Updated address survived restart and replacement");
        click(account, "CLOSE");
        until("Account Settings closed", () -> !account.isShowing());
        click(frame, "PLAYER MODE");
        until("Restart logout", () -> button(frame, "ADMIN LOGIN") != null);
        click(frame, "ADMIN LOGIN");
        enter(dialog("Cheetah Ludo — " + LOGIN), password);
        lock(dialog("Cheetah Ludo — " + CODE), UUID.randomUUID().toString(), "code");
        click(frame, "ADMIN LOGIN");
        enter(dialog("Cheetah Ludo — " + LOGIN), password);
        dismissLock();
        click(frame, "ADMIN LOGIN");
        lock(dialog("Cheetah Ludo — " + LOGIN), UUID.randomUUID().toString(), "password");
        click(frame, "ADMIN LOGIN");
        dismissLock();
        check(Arrays.equals(before, Files.readAllBytes(credentials)), "Existing credentials unchanged");
    }

    private static Path profileEmail() {
        return Path.of(System.getProperty("user.home"), ".cheetah-ludo", "admin.email");
    }

    private static void lock(JDialog dialog, String wrong, String factor) throws Exception {
        for (int remaining = 4; remaining >= 0; remaining--) {
            enter(dialog, wrong);
            if (remaining > 0) feedback(dialog, "Incorrect " + factor + ". Attempts remaining: " + remaining);
        }
        dismissLock();
        until("Locked login closed", () -> !dialog.isShowing());
    }

    private static void dismissLock() throws Exception {
        JDialog locked = dialog("Admin Account Locked");
        edt(() -> { locked.dispose(); return null; });
        until("Lockout notice closed", () -> !locked.isShowing());
    }

    private static GameFrame launch() throws Exception {
        Main.main(new String[0]);
        until("Application launched", () -> frame() != null && button(frame(), "ADMIN LOGIN") != null);
        return edt(AdminSetupWorkflowTests::frame);
    }

    private static GameFrame frame() {
        for (Window window : Window.getWindows())
            if (window instanceof GameFrame frame && frame.isShowing()) return frame;
        return null;
    }

    private static JDialog dialog(String title) throws Exception {
        until(title, () -> shownDialog(title) != null);
        return edt(() -> shownDialog(title));
    }

    private static JDialog shownDialog(String title) {
        for (Window window : Window.getWindows()) {
            if (window instanceof JDialog found && found.isShowing()
                    && found.getTitle().equals(Messages.get(title))) return found;
        }
        return null;
    }

    private static void feedback(JDialog dialog, String text) throws Exception {
        until(text, () -> find(dialog, JLabel.class).stream().anyMatch(l -> Messages.get(text).equals(l.getText())));
    }

    private static void enter(JDialog dialog, String value) throws Exception {
        fill(dialog, value);
        click(dialog, "LOGIN");
    }

    private static void fill(JDialog dialog, String... values) throws Exception {
        edt(() -> {
            var fields = find(dialog, JPasswordField.class);
            for (int i = 0; i < values.length; i++) fields.get(i).setText(values[i]);
            return null;
        });
    }

    private static void click(Container parent, String name) throws Exception {
        until(name, () -> button(parent, name) != null && button(parent, name).isEnabled());
        JButton button = edt(() -> button(parent, name));
        SwingUtilities.invokeLater(() -> button.doClick(0));
    }

    private static JButton button(Container parent, String name) {
        return find(parent, JButton.class).stream()
                .filter(b -> b.isShowing() && Messages.get(name).equalsIgnoreCase(b.getText()))
                .findFirst().orElse(null);
    }

    private static <T> List<T> find(Container parent, Class<T> type) {
        var result = new ArrayList<T>();
        for (Component child : parent.getComponents()) {
            if (type.isInstance(child)) result.add(type.cast(child));
            if (child instanceof Container container) result.addAll(find(container, type));
        }
        return result;
    }

    private static void until(String description, Callable<Boolean> condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        while (System.nanoTime() < deadline) {
            if (edt(condition)) return;
            Thread.sleep(40);
        }
        throw new AssertionError("Timed out waiting for " + description);
    }

    private static <T> T edt(Callable<T> task) throws Exception {
        var future = new FutureTask<>(task);
        SwingUtilities.invokeLater(future);
        return future.get(12, TimeUnit.SECONDS);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
