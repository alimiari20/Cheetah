package view;

import controller.GameController;
import model.BoardRepository;
import model.GameEngine;
import model.HistoryRepository;
import model.Question;
import model.QuestionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import security.AdminSession;

import javax.swing.*;
import java.awt.GraphicsEnvironment;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class BilingualAdminSwingTest {
    @TempDir Path directory;

    @Test
    void editorLoadsAndSubmitsBothLanguagesWithOneCorrectSlot() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        var repo = new QuestionRepository(directory.resolve("questions.tsv"));
        var original = repo.readExcel();
        var captured = new ArrayList<Question>();
        SwingUtilities.invokeAndWait(() -> {
            var page = new QuestionAdminPage(() -> {}, captured::add, id -> {}, (id,prompt,choices,index) -> {});
            page.openQuestions(original);
            var list = (JList<?>) field(page, "list");
            list.setSelectedIndex(0);
            var hebrew = (JTextArea) field(page, "hebrewPrompt");
            var primary = (JTextArea) field(page, "prompt");
            var translatedAnswers = (JTextField[]) field(page, "hebrewOptions");
            assertEquals(original.get(0).prompt(true), hebrew.getText());
            assertEquals(original.get(0).text(), primary.getText());
            assertFalse(hebrew.getComponentOrientation().isLeftToRight());
            hebrew.setText("נוסח חדש");
            translatedAnswers[3].setText("תשובה חדשה");
            ((JComboBox<?>) field(page, "correct")).setSelectedIndex(3);
            ((JButton) field(page, "save")).doClick(0);
            assertEquals(1, captured.size());
        });
        var updated = new ArrayList<>(original);
        var edited = captured.get(0);
        updated.set(0, edited);
        repo.saveAll(updated);
        assertEquals(updated, new QuestionRepository(directory.resolve("questions.tsv")).list());
        assertEquals(original.get(0).id(), edited.id());
        assertEquals(original.get(0).text(), edited.text());
        assertEquals("נוסח חדש", edited.prompt(true));
        assertEquals("תשובה חדשה", edited.answers(true).get(edited.correctIndex()));
    }

    @Test
    void anOldCompletionCannotWriteOrClearNewEditorBusyState() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        var questions = new QuestionRepository(directory.resolve("questions.tsv")).readExcel();
        SwingUtilities.invokeAndWait(() -> {
            var frame = new GameFrame();
            try {
                var controller = new GameController(frame, new GameEngine(new BoardRepository()),
                        new HistoryRepository(directory.resolve("history.csv")), new Random(1));
                var auth = (AdminSession) field(controller, "adminSession");
                auth.signIn(true, () -> true);
                frame.showQuestionAdmin(questions);
                var oldOperation = call(controller, "startQuestionOperation", null);
                assertTrue((boolean) call(controller, "canCompleteQuestionOperation", oldOperation));
                controller.logoutAdmin();
                auth.signIn(true, () -> true);
                frame.showQuestionAdmin(questions);
                var replacement = call(controller, "startQuestionOperation", null);
                assertFalse((boolean) call(controller, "canCompleteQuestionOperation", oldOperation));
                call(controller, "finishQuestionOperation", oldOperation);
                assertTrue((boolean) field(controller, "questionAnalysisBusy"));
                assertTrue((boolean) call(controller, "canCompleteQuestionOperation", replacement));
                call(controller, "finishQuestionOperation", replacement);
                assertFalse((boolean) field(controller, "questionAnalysisBusy"));
            } finally {
                frame.dispose();
            }
        });
    }

    @Test
    void filteredEditUsesTheSelectedIdAndClearsPreviousTranslation() throws Exception {
        var original = new QuestionRepository(directory.resolve("questions.xlsx")).readExcel();
        var translated = original.get(0);
        assertNotNull(translated.hebrew());
        var plain = original.get(1).primaryOnly();
        var captured = new ArrayList<Question>();

        SwingUtilities.invokeAndWait(() -> {
            var page = new QuestionAdminPage(() -> {}, captured::add, id -> {}, (id,prompt,choices,index) -> {});
            page.openQuestions(java.util.List.of(translated, plain));
            var list = (JList<?>) field(page, "list");
            list.setSelectedIndex(0);
            var search = (JTextField) field(page, "search");
            search.setText(plain.text());
            assertEquals(1, list.getModel().getSize());
            list.setSelectedIndex(0);
            assertEquals(plain, list.getSelectedValue());

            ((JTextArea) field(page, "explanation")).setText("Updated rationale");
            ((JButton) field(page, "save")).doClick(0);
        });

        assertEquals(1, captured.size());
        var edited = captured.get(0);
        assertEquals(plain.id(), edited.id());
        assertEquals(plain.text(), edited.text());
        assertEquals("Updated rationale", edited.explanation());
        assertNull(edited.hebrew());
    }

    private static Object field(Object object, String name) {
        try {
            Field field = object.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(object);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static Object call(GameController controller, String name, Object argument) {
        try {
            Method method = argument == null ? GameController.class.getDeclaredMethod(name)
                    : GameController.class.getDeclaredMethod(name, argument.getClass());
            method.setAccessible(true);
            return argument == null ? method.invoke(controller) : method.invoke(controller, argument);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }
}
