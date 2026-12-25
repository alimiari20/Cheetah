package com.cheetahludo;
import view.Dialogs;
import controller.GameController;
import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.HistoryRepository;
import model.QuestionRepository;
import view.GameFrame;
import security.AdminSetup;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import view.Theme;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

/** Entry point for the Java Swing version of Cheetah Ludo. */
public final class Main {

    private Main() {
        // Utility class: no instances.
    }

    public static void main(String[] args) {
        if (args.length == 2 && "--create-evaluation-verifiers".equals(args[0])) {
            AdminSetup.createEvaluationBundle(Path.of(args[1]));
            return;
        }
        if (args.length == 1 && "--setup-admin".equals(args[0])) {
            AdminSetup.main(new String[0]);
            return;
        }

        boolean check = args.length > 0 && "--check".equals(args[0]);
        // Keep the installation diagnostic independent of the macOS window server.
        if (check) System.setProperty("java.awt.headless", "true");
        try {
            database.DatabaseManager.start(Path.of(System.getProperty("user.home"), ".cheetah-ludo"));
            Theme.initializeSettings();
            new HistoryRepository().reconcile();
        } catch (IOException | java.util.prefs.BackingStoreException error) {
            if (check) throw new IllegalStateException("Database check failed", error);
            System.getLogger(Main.class.getName()).log(System.Logger.Level.WARNING,
                    "Database synchronization unavailable. Existing local files are preserved.", error);
        }
        if (check) {
            checkInstallation();
            return;
        }

        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("Cheetah Ludo requires a graphical desktop to display Swing.");
            System.err.println("Use --check to verify the installation without opening a window.");
            return;
        }

        boolean captureLab = args.length == 1 && "--capture-lab".equals(args[0]);
        String bankNotice = captureLab ? null : prepareQuestionBank();
        SwingUtilities.invokeLater(() -> {
            try {
                Theme.install();
                GameFrame frame = new GameFrame();
                GameEngine engine = new GameEngine(new BoardRepository());
                if (captureLab) {
                    frame.openCaptureLab(engine);
                    return;
                }
                GameController controller = new GameController(
                        frame, engine, new HistoryRepository(), new Random());

                controller.start();
                frame.toFront();
                frame.requestFocus();
                SwingUtilities.invokeLater(frame::showWelcome);
                System.out.println("Cheetah Ludo Swing launched successfully.");
                if (bankNotice != null) {
                    Dialogs.showMessageDialog(frame, bankNotice, "Question bank", JOptionPane.WARNING_MESSAGE);
                }
                database.ProfileSync.notices(notice -> SwingUtilities.invokeLater(() ->
                        Dialogs.showMessageDialog(frame, notice, "Backups", JOptionPane.WARNING_MESSAGE)));
            } catch (Exception error) {
                error.printStackTrace();
                Dialogs.showMessageDialog(null,
                        "Cannot start Cheetah Ludo:\n" + error.getMessage(),
                        "Startup Error", JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    private static String prepareQuestionBank() {
        try {
            var bank = new QuestionRepository();
            var loaded = bank.loadForPlay();
            var db = database.DatabaseManager.forFile(bank.workbookPath());
            if (db != null) database.ProfileSync.startBackups(db);
            return questionBankNotice(db != null, loaded.recovered());
        } catch (IOException failure) {
            return failure.getMessage();
        }
    }

    // One startup dialog, even when workbook recovery and offline mode coincide.
    static String questionBankNotice(boolean sqliteActive, boolean recovered) {
        String recovery = "The question workbook was recovered from its authenticated backup.";
        if (sqliteActive) return recovered ? recovery : null;
        String offline = "SQLite is unavailable. The game is using the local Excel question bank. "
                + "Question changes will be saved only in Excel. Check the SQLite installation before editing.";
        return recovered ? recovery + "\n\n" + offline : offline;
    }

    /** Copy of the evaluation verifiers packaged inside the JAR (salted PBKDF2 verifiers only, never the secrets). */
    private static final String PACKAGED_BUNDLE = "/security/admin-evaluation.verifiers";

    public static Path evaluationBundlePath() throws IOException {
        Path beside;
        try {
            Path application = Path.of(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path directory = Files.isDirectory(application) ? application : application.getParent();
            beside = directory.resolve("admin-evaluation.verifiers");
        } catch (URISyntaxException | IllegalArgumentException ex) {
            throw new IOException("Unable to locate the evaluation credential bundle.", ex);
        }
        if (Files.isRegularFile(beside)) return beside;   // a bundle next to the JAR still comes first
        try (var input = Main.class.getResourceAsStream(PACKAGED_BUNDLE)) {
            if (input == null) return beside;             // nothing packaged: the usual "missing" message
            Path copy = Files.createTempFile("cheetah-evaluation-", ".verifiers");
            copy.toFile().deleteOnExit();
            Files.write(copy, input.readNBytes(1025));
            return copy;
        }
    }

    /** Optional command-line diagnostic: java -jar CheetahLudo.jar --check */
    private static void checkInstallation() {
        if (Runtime.version().feature() < 17) {
            throw new IllegalStateException("Java 17 or later is required.");
        }

        BoardRepository repository = new BoardRepository();
        for (Difficulty difficulty : Difficulty.values()) {
            var board = repository.load(difficulty);
            System.out.println(difficulty + " board: OK (" + board.size() + " x " + board.size() + ")");
        }
        var questions = new QuestionRepository();
        try {
            System.out.println("Bundled factory workbook rows: " + questions.readExcel().size());
        } catch (IOException missingFactory) {
            System.out.println("Bundled factory workbook unavailable.");
        }
        System.out.println("Authoritative workbook: " + questions.workbookPath());
        System.out.println("Recovery workbook: " + questions.backupPath());
        try {
            var active = questions.loadForPlay();
            database.DatabaseBackup.rotate(database.DatabaseManager.forFile(questions.workbookPath()));
            System.out.println("Questions loaded: " + active.questions().size());
            System.out.println("Recovered from backup: " + active.recovered());
        } catch (IOException invalid) {
            throw new IllegalStateException("Question bank check failed: " + invalid.getMessage(), invalid);
        }
        System.out.println("CHECK PASSED");
    }
}
