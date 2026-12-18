package view;

import controller.GameController;
import model.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import security.AdminSession;

import javax.swing.*;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class QuestionEditWorkflowTest {
    @TempDir Path home;
    private String previousHome;
    private String previousModel;
    private GameFrame frame;
    private GameController controller;
    private AdminSession session;
    private QuestionRepository repo;
    private List<Question> bank;

    @BeforeEach
    void openEditor() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        previousHome = System.setProperty("user.home", home.toString());
        previousModel = System.setProperty("cheetah.questionModel", home.resolve("offline").toString());
        repo = new QuestionRepository();
        bank = repo.list();
        SwingUtilities.invokeAndWait(() -> {
            frame = new GameFrame();
            controller = new GameController(frame, new GameEngine(new BoardRepository()),
                    new HistoryRepository(), new Random(1));
            session = (AdminSession) field(controller, "adminSession");
            assertTrue(session.signIn(true, () -> true));
            frame.addNotify();
            frame.setAdminMode(true);
            controller.questionAdmin();
        });
    }

    @AfterEach
    void closeEditor() throws Exception {
        if (previousHome == null) return;
        try {
            if (frame != null) SwingUtilities.invokeAndWait(frame::dispose);
        } finally {
            System.setProperty("user.home", previousHome);
            if (previousModel == null) System.clearProperty("cheetah.questionModel");
            else System.setProperty("cheetah.questionModel", previousModel);
        }
    }

    @Test
    void replacementLoginCannotAuthorizeAnEditAlreadyInFlight() throws Exception {
        byte[] primary = Files.readAllBytes(repo.workbookPath());
        byte[] backup = Files.readAllBytes(repo.backupPath());
        SwingUtilities.invokeAndWait(() -> {
            // The worker cannot complete on the EDT until the session has changed.
            controller.saveQuestion(revised("Pending edit"));
            assertTrue(busy());
            session.logout();
            assertTrue(session.signIn(true, () -> true));
            assertTrue(waitForSave().isEmpty(), "A revoked operation must not report success");
        });
        assertArrayEquals(primary, Files.readAllBytes(repo.workbookPath()));
        assertArrayEquals(backup, Files.readAllBytes(repo.backupPath()));
    }

    private Question revised(String explanation) {
        var q = bank.get(0);
        return new Question(q.id(), q.difficulty(), q.category(), q.text(), q.choices(),
                q.correctIndex(), explanation, q.hebrew());
    }

    private boolean busy() {
        return (boolean) field(controller, "questionAnalysisBusy");
    }

    private List<String> waitForSave() {
        var notices = new ArrayList<String>();
        var loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        long deadline = System.nanoTime() + 15_000_000_000L;
        var poll = new Timer(20, event -> {
            dismissNotices(notices);
            if (!busy() || System.nanoTime() > deadline) loop.exit();
        });
        try {
            poll.start();
            loop.enter();
            assertFalse(busy(), "Edit did not finish before timeout");
            return notices;
        } finally {
            poll.stop();
        }
    }

    private void dismissNotices(List<String> notices) {
        for (var window : frame.getOwnedWindows()) {
            if (window instanceof JDialog dialog && dialog.isShowing()) {
                collectMessages(dialog, notices);
                dialog.dispose();
            }
        }
    }

    private static void collectMessages(Container root, List<String> notices) {
        for (var child : root.getComponents()) {
            if (child instanceof JTextArea text) notices.add(text.getText());
            else if (child instanceof Container nested) collectMessages(nested, notices);
        }
    }

    private static Object field(Object target, String name) {
        try {
            var field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    @Test
    void conflictingEditPreservesNewerDataAndCanBeReappliedAfterReload() throws Exception {
        var newer = new ArrayList<>(bank);
        newer.set(0, revised("Saved elsewhere"));
        repo.saveAll(newer);
        byte[] committed = Files.readAllBytes(repo.workbookPath());
        var draft = revised("Reviewed edit");

        SwingUtilities.invokeAndWait(() -> {
            controller.saveQuestion(draft);
            var notices = waitForSave();
            assertTrue(notices.stream().anyMatch(text -> text.contains(Messages.get(
                    "The question bank changed during analysis. Please save again."))), notices.toString());
        });
        assertArrayEquals(committed, Files.readAllBytes(repo.workbookPath()));
        assertArrayEquals(committed, Files.readAllBytes(repo.backupPath()));

        SwingUtilities.invokeAndWait(() -> {
            controller.questionAdmin();
            controller.saveQuestion(draft);
            waitForSave();
        });
        newer.set(0, draft);
        assertEquals(newer, new QuestionRepository().list());
    }

    @Test
    void invisibleChoicesKeepAddAndEditDraftsWithoutWriting() throws Exception {
        var primary = Files.readAllBytes(repo.workbookPath());
        var backup = Files.readAllBytes(repo.backupPath());
        SwingUtilities.invokeAndWait(() -> {
            enterDraft();
            var options = (JTextField[]) control("options");
            options[DRAFT.correctIndex()].setText("\u00a0");
            assertFalse(click("save", null).isEmpty());
            assertEquals("\u00a0", options[DRAFT.correctIndex()].getText());
            assertEquals(DRAFT.text(), ((JTextArea) control("prompt")).getText());
            assertNull(control("editId"));

            interact(() -> ((JList<?>) control("list")).setSelectedIndex(0), null, JOptionPane.YES_OPTION);
            var translated = (JTextField[]) control("hebrewOptions");
            int wrong = (bank.get(0).correctIndex() + 1) % 4;
            translated[wrong].setText("\u200b");
            assertFalse(click("save", null).isEmpty());
            assertEquals("\u200b", translated[wrong].getText());
            assertEquals(bank.get(0).id(), control("editId"));
            assertTrue(((JButton) control("save")).isEnabled());
        });
        assertArrayEquals(primary, Files.readAllBytes(repo.workbookPath()));
        assertArrayEquals(backup, Files.readAllBytes(repo.backupPath()));
        assertEquals(bank, repo.list());
    }

    @Test
    void invalidEditKeepsTheFormUsableForCorrection() throws Exception {
        byte[] primary = Files.readAllBytes(repo.workbookPath());
        byte[] backup = Files.readAllBytes(repo.backupPath());
        SwingUtilities.invokeAndWait(() -> {
            var page = field(frame, "adminPage");
            ((JList<?>) field(page, "list")).setSelectedIndex(0);
            var explanation = (JTextArea) field(page, "explanation");
            var save = (JButton) field(page, "save");
            explanation.setText("   ");
            save.doClick(0);
            var notices = waitForSave();
            assertTrue(notices.stream().anyMatch(text -> text.contains(Messages.get(
                    "Every question needs a category, prompt, explanation and four answers."))), notices.toString());
            assertTrue(save.isEnabled());
            assertTrue(explanation.isEnabled());
            assertEquals(bank.get(0).id(), field(page, "editId"));
        });
        assertArrayEquals(primary, Files.readAllBytes(repo.workbookPath()));
        assertArrayEquals(backup, Files.readAllBytes(repo.backupPath()));

        SwingUtilities.invokeAndWait(() -> {
            var page = field(frame, "adminPage");
            ((JTextArea) field(page, "explanation")).setText("Corrected explanation");
            ((JButton) field(page, "save")).doClick(0);
            waitForSave();
        });
        var expected = new ArrayList<>(bank);
        expected.set(0, revised("Corrected explanation"));
        assertEquals(expected, new QuestionRepository().list());
    }

    @Test
    void incompleteTranslationIsRejectedUntilAllOptionalFieldsAreCleared() throws Exception {
        var original = bank.get(0);
        assertNotNull(original.hebrew());
        byte[] saved = Files.readAllBytes(repo.workbookPath());
        SwingUtilities.invokeAndWait(() -> {
            var page = field(frame, "adminPage");
            ((JList<?>) field(page, "list")).setSelectedIndex(0);
            ((JTextArea) field(page, "hebrewPrompt")).setText("");
            var notices = new ArrayList<String>();
            // This validation dialog is synchronous, before the save worker starts.
            var dismiss = new Timer(20, event -> dismissNotices(notices));
            try {
                dismiss.start();
                ((JButton) field(page, "save")).doClick(0);
            } finally {
                dismiss.stop();
            }
            assertFalse(busy());
            assertTrue(notices.contains(Messages.get("Translated text must contain 1 to 8192 characters.")),
                    notices.toString());
        });
        assertArrayEquals(saved, Files.readAllBytes(repo.workbookPath()));
        assertArrayEquals(saved, Files.readAllBytes(repo.backupPath()));

        SwingUtilities.invokeAndWait(() -> {
            var page = field(frame, "adminPage");
            ((JTextArea) field(page, "hebrewExplanation")).setText("");
            for (var answer : (JTextField[]) field(page, "hebrewOptions")) answer.setText("");
            ((JButton) field(page, "save")).doClick(0);
            waitForSave();
        });
        var expected = new ArrayList<>(bank);
        expected.set(0, original.primaryOnly());
        assertEquals(expected, new QuestionRepository().list());
    }

    private void startMatch() {
        var config = new SetupDialog.Config(Difficulty.EASY, List.of("Red", "Blue"),
                List.of(PlayerColor.RED, PlayerColor.BLUE), List.of(AiLevel.HUMAN, AiLevel.HUMAN));
        try {
            var start = GameController.class.getDeclaredMethod("startSession",
                    SetupDialog.Config.class, int.class, List.class);
            start.setAccessible(true);
            start.invoke(controller, config, 0, List.of());
        } catch (java.lang.reflect.InvocationTargetException failure) {
            if (failure.getCause() instanceof RuntimeException cause) throw cause;
            throw new AssertionError(failure.getCause());
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    @Test
    void editsApplyToTheNextMatchWithoutChangingTheActiveBank() throws Exception {
        SwingUtilities.invokeAndWait(this::startMatch);
        var edited = new ArrayList<>(bank);
        edited.set(0, revised("Explanation for future matches"));
        assertTrue(repo.saveIfUnchanged(bank, edited));

        SwingUtilities.invokeAndWait(() -> {
            assertEquals(bank.get(0), matchQuestion(bank.get(0).id()));
            startMatch();
            assertEquals(edited.get(0), matchQuestion(bank.get(0).id()));
        });
    }

    private Question matchQuestion(String id) {
        var active = (QuestionBank) field(controller, "questions");
        return active.all().stream().filter(q -> q.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void matchStartupRecoversTheEditedBankAndWarnsThePlayer() throws Exception {
        var edited = new ArrayList<>(bank);
        edited.set(0, revised("Verified at match startup"));
        assertTrue(repo.saveIfUnchanged(bank, edited));
        byte[] committed = Files.readAllBytes(repo.backupPath());
        Files.delete(repo.workbookPath());

        SwingUtilities.invokeAndWait(() -> {
            var notices = new ArrayList<String>();
            var poll = new Timer(20, event -> dismissNotices(notices));
            try {
                poll.start();
                startMatch();
            } finally {
                poll.stop();
            }
            assertTrue(notices.contains(Messages.get(
                    "The question workbook was recovered from its authenticated backup.")), notices.toString());
            assertNotNull(field(controller, "session"));
            assertEquals(edited.get(0), matchQuestion(edited.get(0).id()));
        });

        assertArrayEquals(committed, Files.readAllBytes(repo.workbookPath()));
        assertArrayEquals(committed, Files.readAllBytes(repo.backupPath()));
    }

    @Test
    void matchStartupRejectsAnUntrustedBackupWithoutCreatingASession() throws Exception {
        Files.delete(repo.workbookPath());
        byte[] damaged = {4, 5, 6};
        Files.write(repo.backupPath(), damaged);

        SwingUtilities.invokeAndWait(() -> {
            var failure = assertThrows(IllegalStateException.class, this::startMatch);
            assertInstanceOf(java.io.IOException.class, failure.getCause());
            assertNull(field(controller, "questions"));
            assertNull(field(controller, "session"));
        });

        assertFalse(Files.exists(repo.workbookPath()));
        assertArrayEquals(damaged, Files.readAllBytes(repo.backupPath()));
    }

    private static final Question DRAFT = new Question("external", Difficulty.HARD, "Testing",
            "Which double records calls?", List.of("Driver", "Spy", "Stub", "Runner"), 1,
            "A spy records calls.", new QuestionTranslation("איזה כפיל מתעד קריאות?",
            List.of("מנהל", "מרגל", "תחליף", "מריץ"), "מרגל מתעד קריאות."));

    private Object control(String name) {
        return field(field(frame, "adminPage"), name);
    }

    private void enterDraft() {
        ((JComboBox<?>) control("difficulty")).setSelectedItem(DRAFT.difficulty());
        ((JComboBox<?>) control("correct")).setSelectedIndex(DRAFT.correctIndex());
        ((JTextField) control("category")).setText(DRAFT.category());
        ((JTextArea) control("prompt")).setText(DRAFT.text());
        ((JTextArea) control("explanation")).setText(DRAFT.explanation());
        ((JTextArea) control("hebrewPrompt")).setText(DRAFT.hebrew().prompt());
        ((JTextArea) control("hebrewExplanation")).setText(DRAFT.hebrew().explanation());
        for (int i = 0; i < 4; i++) {
            ((JTextField[]) control("options"))[i].setText(DRAFT.choices().get(i));
            ((JTextField[]) control("hebrewOptions"))[i].setText(DRAFT.hebrew().choices().get(i));
        }
    }

    private void assertDraft() {
        assertNull(control("editId"));
        assertDraftFields();
    }

    private void assertDraftFields() {
        assertEquals(DRAFT.difficulty(), ((JComboBox<?>) control("difficulty")).getSelectedItem());
        assertEquals(DRAFT.correctIndex(), ((JComboBox<?>) control("correct")).getSelectedIndex());
        assertEquals(DRAFT.category(), ((JTextField) control("category")).getText());
        assertEquals(DRAFT.text(), ((JTextArea) control("prompt")).getText());
        assertEquals(DRAFT.explanation(), ((JTextArea) control("explanation")).getText());
        assertEquals(DRAFT.hebrew().prompt(), ((JTextArea) control("hebrewPrompt")).getText());
        assertEquals(DRAFT.hebrew().explanation(), ((JTextArea) control("hebrewExplanation")).getText());
        for (int i = 0; i < 4; i++) {
            assertEquals(DRAFT.choices().get(i), ((JTextField[]) control("options"))[i].getText());
            assertEquals(DRAFT.hebrew().choices().get(i), ((JTextField[]) control("hebrewOptions"))[i].getText());
        }
    }

    private List<Question> externalEdit(String explanation) throws Exception {
        var updated = new ArrayList<>(bank);
        updated.set(0, revised(explanation));
        new QuestionRepository().saveAll(updated);
        return updated;
    }

    private void assertStored(List<Question> expected) throws Exception {
        assertEquals(expected, new QuestionRepository().list());
        assertArrayEquals(Files.readAllBytes(repo.workbookPath()), Files.readAllBytes(repo.backupPath()));
    }

    private static JOptionPane pane(Container root) {
        if (root instanceof JOptionPane option) return option;
        for (var child : root.getComponents()) {
            if (child instanceof Container nested) {
                var found = pane(nested);
                if (found != null) return found;
            }
        }
        return null;
    }

    // Answer modal prompts in order. Closing a notice never accepts an unexpected confirmation.
    private List<String> click(String button, Runnable onReload, int... answers) {
        return interact(() -> ((JButton) control(button)).doClick(0), onReload, answers);
    }

    private List<String> interact(Runnable action, Runnable onReload, int... answers) {
        var notices = new ArrayList<String>();
        var choices = new java.util.ArrayDeque<Integer>();
        for (int answer : answers) choices.add(answer);
        var loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        long deadline = System.nanoTime() + 15_000_000_000L;
        // The initial Delete confirmation opens before the controller becomes busy.
        boolean[] waiting = {false};
        var failures = new ArrayList<Throwable>();
        var poll = new Timer(25, event -> {
            for (var window : frame.getOwnedWindows()) {
                if (!(window instanceof JDialog dialog) || !dialog.isShowing()) continue;
                notices.add(dialog.getTitle());
                collectMessages(dialog, notices);
                var option = pane(dialog);
                try {
                    if (option != null && option.getOptionType() == JOptionPane.YES_NO_OPTION) {
                        if (choices.size() == 1 && onReload != null) onReload.run();
                        int answer = choices.remove();
                        if (answer != JOptionPane.CLOSED_OPTION) {
                            ((JButton) option.getOptions()[answer]).doClick(0);
                            continue;
                        }
                    }
                } catch (Throwable failure) {
                    failures.add(failure);
                }
                dialog.dispose();
            }
            if (waiting[0] && (!busy() || System.nanoTime() > deadline)) loop.exit();
        });
        poll.start();
        try {
            action.run();
            waiting[0] = true;
            if (busy()) loop.enter();
            assertFalse(busy());
            if (!failures.isEmpty()) throw new AssertionError(failures.get(0));
            assertTrue(choices.isEmpty(), notices.toString());
            return notices;
        } finally {
            poll.stop();
        }
    }

    @Test void logoutWhileDecidingRevokesSave() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            enterDraft();
            ((JButton) control("save")).doClick(0);
            interact(controller::showMenu, controller::logoutAdmin, 1);
            assertFalse(frame.isQuestionAdminVisible());
        });
        assertStored(bank);
    }

    @Test void navigationRace() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            enterDraft();
            ((JButton) control("save")).doClick(0);
            ((JButton) control("save")).doClick(0);
            var timer = new Timer(1200, e -> {
                // Keep the dialog open long enough for the worker to finish.
                for (var w : frame.getOwnedWindows()) if (w instanceof JDialog d && d.isShowing())
                    ((JButton)pane(d).getOptions()[1]).doClick(0);
            });
            timer.setRepeats(false);
            timer.start();
            controller.showMenu();
            assertFalse(waitForSave().isEmpty());
            assertNotNull(control("editId"));
        });
        assertEquals(bank.size()+1, repo.list().size());
    }
    @Test void lockedExcel() throws Exception { locked(false); }
    @Test void lockedSql() throws Exception { locked(true); }
    private void locked(boolean sql) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(System.getProperty("os.name").startsWith("Windows"));
        SwingUtilities.invokeAndWait(() -> frame.setVisible(true));
        var active = database.DatabaseManager.class.getDeclaredField("active");
        active.setAccessible(true);
        var old = active.get(null);
        try {
            if (sql) database.DatabaseManager.start(repo.workbookPath().getParent());
            assertEquals(sql, database.DatabaseManager.forFile(repo.workbookPath()) != null);
            assertEquals(bank, repo.list());
            try (var channel = java.nio.channels.FileChannel.open(repo.workbookPath(),
                    java.nio.file.StandardOpenOption.READ, (java.nio.file.OpenOption) Class.forName("com.sun.nio.file.ExtendedOpenOption")
                            .getField("NOSHARE_DELETE").get(null))) {
                SwingUtilities.invokeAndWait(() -> {
                    enterDraft();
                    var notices = click("save", null);
                    assertNotNull(control("editId"), notices.toString());
                    assertTrue(notices.toString().contains("Excel"), notices.toString());
                    assertFalse(notices.toString().contains("ERROR"));
                    assertDraftFields();
                });
            }
            var stored = new QuestionRepository().list();
            assertEquals(bank.size()+1, stored.size());
            assertStored(stored);
            assertEquals(DRAFT.hebrew(), stored.get(bank.size()).hebrew());
            assertEquals(DRAFT.correctIndex(), stored.get(bank.size()).correctIndex());
            SwingUtilities.invokeAndWait(() -> {
                click("save", null);
                ((JTextArea) control("explanation")).setText("Reviewed answer");
                click("save", null);
            });
            var edited = repo.list();
            assertEquals(stored.size(), edited.size());
            assertEquals("Reviewed answer", edited.get(bank.size()).explanation());
            SwingUtilities.invokeAndWait(() -> click("delete", null, JOptionPane.YES_OPTION));
            assertStored(bank);
            if (sql) {
                database.DatabaseManager.start(repo.workbookPath().getParent());
                assertStored(bank);
            }
        } finally { active.set(null, old); }
    }

    @Test void closeCancelThenSave() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            frame.setVisible(true);
            frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            enterDraft();
            Runnable close = () -> frame.dispatchEvent(new java.awt.event.WindowEvent(frame,
                    java.awt.event.WindowEvent.WINDOW_CLOSING));
            interact(close, null, 1);
            assertDraft();
            assertTrue(frame.isDisplayable());
            interact(close, null, 2);
        });
        SwingUtilities.invokeAndWait(() -> assertFalse(frame.isDisplayable()));
        assertEquals(bank.size()+1, repo.list().size());
    }

    @Test
    void failedPublicationKeepsBilingualDraftForSingleRetry() throws Exception {
        Files.delete(repo.backupPath());
        Files.createDirectory(repo.backupPath());
        try {
            SwingUtilities.invokeAndWait(() -> {
                enterDraft();
                assertFalse(click("save", null).isEmpty());
                assertDraft();
            });
            assertEquals(bank, repo.list());
        } finally {
            Files.delete(repo.backupPath());
        }
        SwingUtilities.invokeAndWait(() -> click("save", null));
        var stored = repo.list();
        assertEquals(bank.size()+1, stored.size());
        assertEquals(DRAFT.hebrew(), stored.get(bank.size()).hebrew());
        assertStored(stored);
    }

    @Test
    void decliningNavigationRetainsEveryBilingualField() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            enterDraft();
            var list = (JList<?>) control("list");
            interact(() -> list.setSelectedIndex(0), null, JOptionPane.NO_OPTION);
            assertTrue(list.isSelectionEmpty());
            assertDraft();
            click("add", null, JOptionPane.CLOSED_OPTION);
            assertDraft();
            interact(controller::showMenu, null, JOptionPane.NO_OPTION);
            assertTrue(frame.isQuestionAdminVisible());
            assertDraft();
            interact(controller::questionAdmin, null, JOptionPane.NO_OPTION);
            assertDraft();
        });
        assertStored(bank);
    }

    @Test
    void dirtyEditKeepsItsSelectionAcrossNavigationAndConflict() throws Exception {
        var newer = externalEdit("Saved by another administrator");
        SwingUtilities.invokeAndWait(() -> {
            var list = (JList<?>) control("list");
            list.setSelectedIndex(0);
            enterDraft();
            interact(() -> list.setSelectedIndex(1), null, JOptionPane.NO_OPTION);
            assertEquals(bank.get(0), list.getSelectedValue());
            assertEquals(bank.get(0).id(), control("editId"));
            assertDraftFields();
            click("save", null, JOptionPane.YES_OPTION, JOptionPane.NO_OPTION);
            assertEquals(bank.get(0), list.getSelectedValue());
            assertDraftFields();
        });
        assertStored(newer);
    }

    @Test
    void authorizedControllerCannotSilentlyPersistEnglishOnlySwap() throws Exception {
        var source = bank.get(0);
        int from = source.correctIndex(), to = (from + 1) % 4;
        var answers = new ArrayList<>(source.choices());
        java.util.Collections.swap(answers, from, to);
        var changed = new Question(source.id(), source.difficulty(), source.category(), source.text(),
                answers, to, source.explanation(), source.hebrew());
        SwingUtilities.invokeAndWait(() -> {
            controller.saveQuestion(changed);
            waitForSave(); // Close any review without consent.
        });
        assertStored(bank);
        SwingUtilities.invokeAndWait(() -> interact(() -> controller.saveQuestion(changed), null, JOptionPane.YES_OPTION));
        var saved = new QuestionRepository().list().get(0);
        assertEquals(answers, saved.choices());
        assertEquals(to, saved.correctIndex());
        assertEquals(source.answers(true).get(from), saved.answers(true).get(to));
        assertEquals(source.answers(true).get(to), saved.answers(true).get(from));
    }

    @Test
    void addConflictReloadRequiresReviewAndExplicitSave() throws Exception {
        var newer = externalEdit("External version");
        SwingUtilities.invokeAndWait(() -> {
            enterDraft();
            click("save", null, JOptionPane.YES_OPTION);
            assertDraft();
            assertEquals(newer, control("all"));
        });
        assertStored(newer);
        SwingUtilities.invokeAndWait(() -> click("save", null));
        var saved = repo.list();
        assertEquals(newer.size() + 1, saved.size());
        assertEquals(newer, saved.subList(0, newer.size()));
        var added = saved.get(newer.size());
        assertEquals(new Question(added.id(), DRAFT.difficulty(), DRAFT.category(), DRAFT.text(),
                DRAFT.choices(), DRAFT.correctIndex(), DRAFT.explanation(), DRAFT.hebrew()), added);
        assertStored(saved);
    }

    @Test
    void addConflictDeclinedKeepsBilingualDraftAndNewerBank() throws Exception {
        var newer = externalEdit("Remote draft");
        SwingUtilities.invokeAndWait(() -> {
            enterDraft();
            click("save", null, JOptionPane.NO_OPTION);
            assertDraft();
            assertEquals(bank, control("all"));
        });
        assertStored(newer);
    }

    @Test
    void bothDraftPromptsCheckBothLanguagesOffline() throws Exception {
        var existing = bank.get(0);
        SwingUtilities.invokeAndWait(() -> {
            enterDraft();
            var primary = (JTextArea) control("prompt");
            var translated = (JTextArea) control("hebrewPrompt");
            for (String match : List.of(existing.text(), existing.prompt(true))) {
                primary.setText(match.toUpperCase(java.util.Locale.ROOT) + "!!");
                translated.setText(DRAFT.prompt(true));
                assertDuplicateReview(match);
                primary.setText(DRAFT.text());
                translated.setText(match);
                assertDuplicateReview(match);
            }
            primary.setText(existing.text());
            translated.setText(existing.prompt(true));
            assertDuplicateReview(existing.text());
            translated.setText("");
            ((JTextArea) control("hebrewExplanation")).setText("");
            for (var option : (JTextField[]) control("hebrewOptions")) option.setText("");
            assertDuplicateReview(existing.text());
            primary.setText(existing.prompt(true));
            assertDuplicateReview(existing.prompt(true));
        });
        assertStored(bank);
    }

    private void assertDuplicateReview(String existingPrompt) {
        var notices = click("save", null);
        assertEquals(1, java.util.Collections.frequency(notices, "Duplicate question review"), notices.toString());
        assertTrue(notices.contains(existingPrompt), notices.toString());
        assertTrue(((JButton) control("save")).isEnabled());
    }

    @Test
    void editExcludesBothOwnPromptsButChecksOtherTranslations() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ((JList<?>) control("list")).setSelectedIndex(0);
            var prompt = (JTextArea) control("prompt");
            prompt.setText(bank.get(1).prompt(true));
            assertDuplicateReview(bank.get(1).prompt(true));
            assertEquals(bank.get(0).id(), control("editId"));
            prompt.setText(bank.get(0).text());
            ((JTextArea) control("explanation")).setText("Edited only the explanation");
            assertFalse(click("save", null).contains("Duplicate question review"));
        });
        var expected = new ArrayList<>(bank);
        expected.set(0, revised("Edited only the explanation"));
        assertStored(expected);
    }

    @Test
    void translationChecksAnUntranslatedQuestionAfterConflictReloadAndRetry() throws Exception {
        var latest = new ArrayList<>(bank);
        latest.add(DRAFT.primaryOnly());
        repo.saveAll(latest);
        SwingUtilities.invokeAndWait(() -> {
            enterDraft();
            ((JTextArea) control("prompt")).setText("Which test isolates a component?");
            var translation = (JTextArea) control("hebrewPrompt");
            translation.setText(DRAFT.text());
            click("save", null, JOptionPane.YES_OPTION);
            assertEquals(latest, control("all"));
            assertDuplicateReview(DRAFT.text());
            assertDuplicateReview(DRAFT.text());
            assertEquals(DRAFT.text(), translation.getText());
        });
        assertStored(latest);
    }

    @Test
    void addRetryChecksDuplicatesAgainstReloadedBank() throws Exception {
        var newer = new ArrayList<>(bank);
        newer.add(DRAFT);
        repo.saveAll(newer);
        SwingUtilities.invokeAndWait(() -> {
            enterDraft();
            click("save", null, JOptionPane.YES_OPTION);
            var notices = click("save", null);
            assertTrue(notices.contains("Duplicate question review"), notices.toString());
            assertDraft();
        });
        assertStored(newer);
    }

    private void selectTarget() {
        // Delete requires a showing page after the confirmation dialog closes.
        frame.setVisible(true);
        ((JList<?>) control("list")).setSelectedValue(bank.get(0), true);
        assertEquals(bank.get(0).id(), control("editId"));
    }

    @Test
    void localDeleteThenSaveCannotRecreateQuestion() throws Exception {
        var active = database.DatabaseManager.class.getDeclaredField("active");
        active.setAccessible(true);
        var previous = active.get(null);
        var directory = repo.workbookPath().getParent();
        var remaining = bank.subList(1, bank.size());
        try {
            database.DatabaseManager.start(directory);
            assertStored(bank);
            SwingUtilities.invokeAndWait(() -> {
                var search = (JTextField) control("search");
                search.setText(bank.get(0).text());
                selectTarget();
                var explanation = (JTextArea) control("explanation");
                explanation.setText("Unsaved explanation");
                click("delete", null, JOptionPane.NO_OPTION);
                assertEquals(bank.get(0).id(), control("editId"));
                assertEquals("Unsaved explanation", explanation.getText());
                assertEquals(bank.get(0).text(), search.getText());
                click("delete", null, JOptionPane.YES_OPTION);
                assertEquals(remaining, control("all"));
                assertClearedQuestionForm();
                assertEquals("", search.getText());
                assertEquals(remaining.size(), ((JList<?>) control("list")).getModel().getSize());
            });
            var db = database.DatabaseManager.forFile(repo.workbookPath());
            var deleted = database.QuestionStore.load(db);
            assertEquals(remaining, deleted.questions());
            SwingUtilities.invokeAndWait(() -> {
                for (int i = 0; i < 2; i++) {
                    assertTrue(click("save", null).contains(Messages.get(
                            "Every question needs a category, prompt, explanation and four answers.")));
                    assertClearedQuestionForm();
                }
            });
            assertArrayEquals(deleted.sealed(), Files.readAllBytes(repo.workbookPath()));
            assertArrayEquals(deleted.sealed(), Files.readAllBytes(repo.backupPath()));
            assertArrayEquals(deleted.sealed(), database.QuestionStore.load(db).sealed());
            assertEquals(remaining, database.QuestionStore.load(db).questions());
            database.DatabaseManager.start(directory);
            assertStored(remaining);

            SwingUtilities.invokeAndWait(() -> {
                click("add", null);
                enterDraft();
                click("save", null);
                ((JList<?>) control("list")).setSelectedValue(remaining.get(0), true);
                ((JTextArea) control("explanation")).setText("Intentional revision");
                click("save", null);
            });
            var saved = repo.list();
            assertEquals(bank.size(), saved.size());
            assertEquals(remaining.get(0).id(), saved.get(0).id());
            assertEquals("Intentional revision", saved.get(0).explanation());
            assertEquals(DRAFT.text(), saved.get(saved.size() - 1).text());
            assertTrue(saved.stream().noneMatch(q -> q.id().equals(bank.get(0).id())));
        } finally {
            active.set(null, previous);
        }
    }

    private void assertClearedQuestionForm() {
        assertNull(control("editId"));
        assertNull(((JList<?>) control("list")).getSelectedValue());
        for (String name : List.of("prompt", "explanation", "hebrewPrompt", "hebrewExplanation")) {
            assertEquals("", ((JTextArea) control(name)).getText(), name);
        }
        for (String name : List.of("options", "hebrewOptions")) {
            for (var field : (JTextField[]) control(name)) assertEquals("", field.getText(), name);
        }
    }

    @Test
    void externallyDeletedEditCannotBeSavedAfterReloadDecisions() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            selectTarget();
            ((JTextArea) control("explanation")).setText("Unsaved draft");
        });
        var remaining = bank.subList(1, bank.size());
        new QuestionRepository().saveAll(remaining);
        for (int answer : new int[]{JOptionPane.NO_OPTION, JOptionPane.CLOSED_OPTION}) {
            SwingUtilities.invokeAndWait(() -> {
                click("save", null, answer);
                assertEquals(bank.get(0).id(), control("editId"));
                assertEquals("Unsaved draft", ((JTextArea) control("explanation")).getText());
            });
            assertStored(remaining);
        }
        SwingUtilities.invokeAndWait(() -> {
            click("save", null, JOptionPane.YES_OPTION);
            assertEquals(remaining, control("all"));
            assertClearedQuestionForm();
            click("save", null);
            assertClearedQuestionForm();
        });
        assertStored(remaining);
    }

    @Test
    void deleteConflictReloadRequiresReviewAndFreshConfirmation() throws Exception {
        var newer = externalEdit("Review before removing");
        SwingUtilities.invokeAndWait(() -> {
            selectTarget();
            click("delete", null, JOptionPane.YES_OPTION, JOptionPane.YES_OPTION);
            assertEquals(newer.get(0), ((JList<?>) control("list")).getSelectedValue());
            assertEquals("Review before removing", ((JTextArea) control("explanation")).getText());
            click("delete", null, JOptionPane.NO_OPTION);
        });
        assertStored(newer);
        SwingUtilities.invokeAndWait(() -> click("delete", null, JOptionPane.YES_OPTION));
        assertStored(newer.subList(1, newer.size()));
    }

    @Test
    void deleteConflictDeclinedPreservesSelectionAndNewerBank() throws Exception {
        var newer = externalEdit("External change");
        SwingUtilities.invokeAndWait(() -> {
            selectTarget();
            ((JTextArea) control("prompt")).setText("Unsaved changes");
            click("delete", null, JOptionPane.YES_OPTION, JOptionPane.NO_OPTION);
            assertEquals(bank.get(0), ((JList<?>) control("list")).getSelectedValue());
            assertEquals("Unsaved changes", ((JTextArea) control("prompt")).getText());
        });
        assertStored(newer);
    }

    @Test
    void deleteConflictWithMissingTargetClearsStaleSelection() throws Exception {
        var newer = bank.subList(1, bank.size());
        repo.saveAll(newer);
        SwingUtilities.invokeAndWait(() -> {
            selectTarget();
            var notices = click("delete", null, JOptionPane.YES_OPTION, JOptionPane.YES_OPTION);
            assertTrue(notices.contains(Messages.get(
                    "This question has already been removed. The latest question bank has been loaded.")));
            assertNull(control("editId"));
            assertNull(((JList<?>) control("list")).getSelectedValue());
            assertEquals("", ((JTextArea) control("prompt")).getText());
            assertEquals("", ((JTextArea) control("hebrewPrompt")).getText());
        });
        assertStored(newer);
    }

    @Test
    void deleteConflictReloadAtMinimumPreventsFurtherDeletion() throws Exception {
        var minimum = bank.subList(0, 30);
        repo.saveAll(minimum);
        SwingUtilities.invokeAndWait(() -> {
            selectTarget();
            click("delete", null, JOptionPane.YES_OPTION, JOptionPane.YES_OPTION);
            assertEquals(minimum, control("all"));
            assertTrue(click("delete", null).contains(Messages.get(
                    "Cannot delete: the bank must contain at least 30 questions.")));
        });
        assertStored(minimum);
    }

    @Test
    void closingConflictPromptsKeepsTheDraftAndSelection() throws Exception {
        var newer = externalEdit("External version");
        SwingUtilities.invokeAndWait(() -> {
            enterDraft();
            click("save", null, JOptionPane.CLOSED_OPTION);
            assertDraft();
            interact(this::selectTarget, null, JOptionPane.YES_OPTION);
            click("delete", null, JOptionPane.YES_OPTION, JOptionPane.CLOSED_OPTION);
            assertEquals(bank.get(0), ((JList<?>) control("list")).getSelectedValue());
            assertEquals(bank, control("all"));
        });
        assertStored(newer);
    }

    @Test
    void logoutDuringAddReloadPreventsRefresh() throws Exception {
        var newer = externalEdit("Remote");
        SwingUtilities.invokeAndWait(() -> {
            enterDraft();
            click("save", session::logout, JOptionPane.YES_OPTION);
            assertFalse(session.isAuthenticated());
            assertEquals(bank, control("all"));
            assertDraft();
        });
        assertStored(newer);
    }

    @Test
    void replacementSessionCannotAcceptPendingDeleteReload() throws Exception {
        var newer = externalEdit("Another login");
        SwingUtilities.invokeAndWait(() -> {
            selectTarget();
            click("delete", () -> assertTrue(session.signIn(true, () -> true)),
                    JOptionPane.YES_OPTION, JOptionPane.YES_OPTION);
            assertEquals(bank, control("all"));
            assertEquals(bank.get(0), ((JList<?>) control("list")).getSelectedValue());
        });
        assertStored(newer);
    }

    @Test
    void leavingEditorWhileAddIsPendingPreventsWrite() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            enterDraft();
            ((JButton) control("save")).doClick(0);
            assertTrue(busy());
            interact(controller::showMenu, null, JOptionPane.YES_OPTION);
            assertFalse(frame.isQuestionAdminVisible());
        });
        assertStored(bank);
    }

    @Test
    void repeatedAddConflictsRequireSeparateReviewBeforeOneInsert() throws Exception {
        SwingUtilities.invokeAndWait(this::enterDraft);
        for (int i = 1; i <= 2; i++) {
            var newer = externalEdit("Revision " + i);
            SwingUtilities.invokeAndWait(() -> {
                click("save", null, JOptionPane.YES_OPTION);
                assertEquals(newer, control("all"));
                assertDraft();
            });
            assertStored(newer);
        }
        SwingUtilities.invokeAndWait(() -> click("save", null));
        var stored = repo.list();
        assertEquals(bank.size() + 1, stored.size());
        assertEquals(revised("Revision 2"), stored.get(0));
        assertEquals(1, stored.stream().filter(q -> q.text().equals(DRAFT.text())).count());
    }

    @Test
    void repeatedDeleteConflictsNeverRemoveANewerVersion() throws Exception {
        SwingUtilities.invokeAndWait(this::selectTarget);
        for (int i = 1; i <= 2; i++) {
            var newer = externalEdit("Revision " + i);
            SwingUtilities.invokeAndWait(() -> {
                click("delete", null, JOptionPane.YES_OPTION, JOptionPane.YES_OPTION);
                assertEquals(newer.get(0), ((JList<?>) control("list")).getSelectedValue());
            });
            assertStored(newer);
        }
    }

    @Test
    void unavailableDatabaseDuringReloadKeepsDraftUntilExplicitRetry() throws Exception {
        var active = database.DatabaseManager.class.getDeclaredField("active");
        active.setAccessible(true);
        var previous = active.get(null);
        var directory = repo.workbookPath().getParent();
        var file = directory.resolve("cheetah.db");
        var offline = directory.resolve("offline.db");
        try {
            database.DatabaseManager.start(directory);
            var newer = externalEdit("Committed before outage");
            var db = database.DatabaseManager.forFile(repo.workbookPath());
            var checkpoint = database.QuestionStore.load(db).sealed();
            SwingUtilities.invokeAndWait(() -> {
                enterDraft();
                var notices = click("save", () -> {
                    try {
                        Files.move(file, offline);
                    } catch (java.io.IOException ex) {
                        throw new java.io.UncheckedIOException(ex);
                    }
                }, JOptionPane.YES_OPTION);
                assertTrue(notices.stream().anyMatch(text -> text.contains("ERROR")), notices.toString());
                assertEquals(bank, control("all"));
                assertDraft();
            });
            assertFalse(Files.exists(file));
            Files.move(offline, file);
            assertStored(newer);
            assertArrayEquals(checkpoint, database.QuestionStore.load(db).sealed());
            SwingUtilities.invokeAndWait(() -> {
                click("save", null, JOptionPane.YES_OPTION);
                assertDraft();
                assertEquals(newer, control("all"));
            });
            assertStored(newer);
            SwingUtilities.invokeAndWait(() -> click("save", null));
            var snapshot = database.QuestionStore.load(db);
            assertEquals(newer.size() + 1, snapshot.questions().size());
            assertEquals(newer, snapshot.questions().subList(0, newer.size()));
            assertEquals(DRAFT.hebrew(), snapshot.questions().get(newer.size()).hebrew());
            assertArrayEquals(snapshot.sealed(), Files.readAllBytes(repo.workbookPath()));
            assertStored(snapshot.questions());
        } finally {
            active.set(null, previous);
        }
    }

    @Test
    void savingAgainAfterAnAddEditsTheSameQuestion() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            click("add", null);
            enterDraft();
            click("save", null);
            ((JTextArea) control("prompt")).setText("Which test double records every call?");
            click("save", null);
        });
        var saved = new QuestionRepository().list();
        assertEquals(bank.size() + 1, saved.size(), "The correction must not add a second question");
        assertEquals("Which test double records every call?", saved.get(saved.size() - 1).text());
        assertEquals(bank, saved.subList(0, bank.size()));
    }
}
