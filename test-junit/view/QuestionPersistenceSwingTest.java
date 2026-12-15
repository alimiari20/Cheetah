package view;

import com.cheetahludo.Main;
import controller.GameController;
import model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import security.AdminSession;

import javax.swing.*;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class QuestionPersistenceSwingTest {
    @Test
    void authorizedBilingualEditSurvivesRestartWithoutChangingOtherRows(@TempDir Path home) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        runInNewJvm(home, "edit");
        runInNewJvm(home, "restart");
    }

    private static void runInNewJvm(Path home, String phase) throws Exception {
        Path log = home.resolve(phase + ".log");
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        var process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Duser.home=" + home, "-Dcheetah.questionModel=" + home.resolve("offline"),
                "-cp", classpath, QuestionPersistenceSwingTest.class.getName(), phase)
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertTrue(process.waitFor(45, TimeUnit.SECONDS), "Timed out during " + phase);
            assertEquals(0, process.exitValue(), new String(Files.readAllBytes(log), java.nio.charset.StandardCharsets.UTF_8));
        } finally {
            if (process.isAlive()) process.destroyForcibly().waitFor();
        }
    }

    public static void main(String[] args) throws Exception {
        var repo = new QuestionRepository();
        var expected = new ArrayList<>(repo.readExcel());
        var original = expected.get(0);
        var edited = new Question(original.id(), Difficulty.HARD, "Version control",
                "Which operation records a staged snapshot?", List.of("Fetch", "Diff", "Log", "Commit"),
                3, "Commit records the staged changes.", new QuestionTranslation(
                "איזו פעולה שומרת את השינויים שהוכנו?", List.of("משיכה", "השוואה", "יומן", "שמירה"),
                "פעולת השמירה מתעדת את השינויים."));
        expected.set(0, edited);
        if ("edit".equals(args[0])) {
            SwingUtilities.invokeAndWait(() -> saveThroughEditor(original, edited));
        } else {
            assertEquals("restart", args[0]);
            byte[] before = Files.readAllBytes(repo.workbookPath());
            Main.main(new String[]{"--check"});
            assertArrayEquals(before, Files.readAllBytes(repo.workbookPath()));
        }
        var loaded = repo.loadForPlay();
        assertFalse(loaded.recovered());
        assertEquals(expected, loaded.questions());
        assertArrayEquals(Files.readAllBytes(repo.workbookPath()), Files.readAllBytes(repo.backupPath()));
    }

    private static void saveThroughEditor(Question original, Question edited) {
        var frame = new GameFrame();
        try {
            var controller = new GameController(frame, new GameEngine(new BoardRepository()),
                    new HistoryRepository(), new Random(1));
            assertTrue(((AdminSession) field(controller, "adminSession")).signIn(true, () -> true));
            frame.addNotify();
            frame.setAdminMode(true);
            controller.questionAdmin();
            var page = field(frame, "adminPage");
            ((JList<?>) field(page, "list")).setSelectedValue(original, true);
            ((JComboBox<?>) field(page, "difficulty")).setSelectedItem(edited.difficulty());
            ((JTextField) field(page, "category")).setText(edited.category());
            ((JTextArea) field(page, "prompt")).setText(edited.text());
            ((JTextArea) field(page, "explanation")).setText(edited.explanation());
            ((JTextArea) field(page, "hebrewPrompt")).setText(edited.prompt(true));
            ((JTextArea) field(page, "hebrewExplanation")).setText(edited.rationale(true));
            var english = (JTextField[]) field(page, "options");
            var hebrew = (JTextField[]) field(page, "hebrewOptions");
            for (int i = 0; i < 4; i++) {
                english[i].setText(edited.answers(false).get(i));
                hebrew[i].setText(edited.answers(true).get(i));
            }
            ((JComboBox<?>) field(page, "correct")).setSelectedIndex(edited.correctIndex());
            var save = (JButton) field(page, "save");
            var loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
            var poll = new Timer(20, event -> {
                for (var dialog : frame.getOwnedWindows()) {
                    if (dialog instanceof JDialog && dialog.isShowing()) dialog.dispose();
                }
                if (save.isEnabled()) loop.exit();
            });
            try {
                poll.start();
                save.doClick(0);
                loop.enter();
            } finally {
                poll.stop();
            }
        } finally {
            frame.dispose();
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
    void reloadWithoutTheEditedIdClearsBothLanguagesAndDoesNotSelectAnotherRow(@TempDir Path home)
            throws Exception {
        var rows = new QuestionRepository(home.resolve("questions.xlsx")).readExcel();
        var stale = rows.get(0);
        var remaining = rows.subList(1, rows.size());
        var submissions = new ArrayList<Question>();
        SwingUtilities.invokeAndWait(() -> {
            var page = new QuestionAdminPage(() -> {}, submissions::add, id -> fail("Unexpected deletion"),
                    (id, prompt, choices, index) -> {});
            page.openQuestions(rows);
            var list = (JList<?>) field(page, "list");
            var search = (JTextField) field(page, "search");
            search.setText(stale.text());
            list.setSelectedValue(stale, true);
            assertEquals(stale.id(), field(page, "editId"));
            ((JTextArea) field(page, "prompt")).setText("Unsaved draft");
            assertFalse(((JTextArea) field(page, "hebrewPrompt")).getText().isBlank());

            page.reloadForReview(remaining, stale.id());

            assertNull(field(page, "editId"));
            assertTrue(list.isSelectionEmpty());
            assertEquals("", search.getText());
            assertEquals(remaining.size(), list.getModel().getSize());
            for (String name : List.of("prompt", "explanation", "hebrewPrompt", "hebrewExplanation")) {
                assertEquals("", ((JTextArea) field(page, name)).getText(), name);
            }
            for (String name : List.of("options", "hebrewOptions")) {
                for (var answer : (JTextField[]) field(page, name)) assertEquals("", answer.getText(), name);
            }
            assertTrue(submissions.isEmpty());
            list.setSelectedIndex(0);
            assertEquals(remaining.get(0).id(), field(page, "editId"));
        });
    }
}
