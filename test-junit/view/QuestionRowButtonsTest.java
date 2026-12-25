package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.*;
import java.awt.event.MouseEvent;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import javax.swing.*;
import javax.swing.Timer;
import model.Question;
import model.QuestionBank;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The pencil and the trash can at the end of every row of the question bank. */
class QuestionRowButtonsTest {
    private final List<String> deleted = new ArrayList<>(), messages = new ArrayList<>();
    private boolean wasHebrew;
    private JFrame window;
    private QuestionAdminPage page;

    @BeforeEach
    void screen() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        wasHebrew = Messages.isHebrew();
    }

    @AfterEach
    void close() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            if (window != null) window.dispose();
            Messages.apply(wasHebrew);
        });
    }

    @Test
    void thePencilOpensItsQuestionInTheForm() throws Exception {
        onScreen(false, 40, () -> {
            press(2, ActionIcon.PENCIL);
            assertEquals(question(2).text(), prompt().getText());
            assertEquals(2, list().getSelectedIndex());
            assertTrue(deleted.isEmpty());
            assertTrue(messages.isEmpty(), "nothing to ask: " + messages);
        });
    }

    @Test
    void theTrashCanDeletesItsOwnRowAndOnlyAfterYes() throws Exception {
        onScreen(false, 40, () -> {
            answering("No", () -> press(3, ActionIcon.TRASH));
            assertEquals(List.of("Delete this question? This cannot be undone."), messages);
            assertTrue(deleted.isEmpty());
            answering("Yes", () -> press(1, ActionIcon.TRASH));
            assertEquals(List.of(question(1).id()), deleted);
        });
    }

    @Test
    void atThirtyQuestionsTheTrashCanOnlyExplains() throws Exception {
        onScreen(false, 30, () -> {
            answering("OK", () -> press(0, ActionIcon.TRASH));
            assertEquals(List.of("Cannot delete: the bank must contain at least 30 questions."), messages);
            assertTrue(deleted.isEmpty());
            assertEquals("", prompt().getText(), "the question was not opened either");
        });
    }

    @Test
    void anUnsavedChangeToAnotherQuestionIsNotLost() throws Exception {
        onScreen(false, 40, () -> {
            press(0, ActionIcon.PENCIL);
            prompt().setText("changed and not saved");
            answering("Cancel", () -> press(1, ActionIcon.TRASH));
            assertEquals("changed and not saved", prompt().getText());
            assertEquals(0, list().getSelectedIndex());
            answering("Discard", () -> press(1, ActionIcon.PENCIL));
            assertEquals(question(1).text(), prompt().getText());
            assertEquals(List.of("Save changes in both languages before leaving?",
                    "Save changes in both languages before leaving?"), messages, "asked once for each press");
            assertTrue(deleted.isEmpty());
        });
    }

    @Test
    void aPressThatEndsElsewhereDoesNothing() throws Exception {
        onScreen(false, 40, () -> {
            send(MouseEvent.MOUSE_PRESSED, center(1, ActionIcon.TRASH));
            send(MouseEvent.MOUSE_RELEASED, center(1, ActionIcon.PENCIL));
            assertTrue(messages.isEmpty() && deleted.isEmpty());
            assertEquals("", prompt().getText());
        });
    }

    @Test
    void theButtonsWaitWhileTheBankIsBusy() throws Exception {
        onScreen(false, 40, () -> {
            page.analysisBusy(true);
            press(1, ActionIcon.TRASH);
            press(1, ActionIcon.PENCIL);
            assertTrue(messages.isEmpty() && deleted.isEmpty());
            assertEquals("", prompt().getText());
        });
    }

    @Test
    void theButtonsStandAtTheEndOfTheRowInBothLanguages() throws Exception {
        onScreen(false, 40, () -> {
            assertTrue(center(0, ActionIcon.PENCIL).x < center(0, ActionIcon.TRASH).x);
            assertTrue(center(0, ActionIcon.PENCIL).x > list().getWidth() / 2);
            assertEquals("Edit question", tip(ActionIcon.PENCIL));
            assertEquals("Delete question", tip(ActionIcon.TRASH));
            Messages.apply(true);
            window.validate();
            assertTrue(center(0, ActionIcon.PENCIL).x > center(0, ActionIcon.TRASH).x);
            assertTrue(center(0, ActionIcon.PENCIL).x < list().getWidth() / 2);
            assertEquals("עריכת השאלה", tip(ActionIcon.PENCIL));
            assertEquals("מחיקת השאלה", tip(ActionIcon.TRASH));
            press(2, ActionIcon.PENCIL);
            assertEquals(question(2).text(), prompt().getText());
        });
    }

    private interface Step { void run() throws Exception; }

    private void onScreen(boolean hebrew, int questions, Step step) throws Exception {
        try {
            SwingUtilities.invokeAndWait(() -> {
                Theme.install();
                Messages.apply(hebrew);
                page = new QuestionAdminPage(() -> {}, question -> {}, deleted::add, (id, prompt, choices, index) -> {});
                window = new JFrame();
                window.setContentPane(page);
                window.setSize(1200, 800);
                window.setVisible(true);
                page.openQuestions(new QuestionBank(new Random(1)).all().subList(0, questions));
                window.validate();
                try {
                    step.run();
                } catch (Exception failure) {
                    throw new AssertionError(failure);
                }
            });
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof Error error) throw error;
            throw failure;
        }
    }

    /** Runs the action and answers every window it opens with this button. */
    private void answering(String answer, Step action) throws Exception {
        Timer timer = new Timer(30, event -> {
            var dialog = GameDialog.top(window);
            Container open = dialog == null ? null : dialog.getRootPane();
            for (Window other : Window.getWindows())
                if (other instanceof JDialog own && own.isShowing()) open = own.getRootPane();
            if (open == null) return;
            ScreenPlayer.all(open, JTextArea.class).stream().findFirst().ifPresent(text -> messages.add(text.getText()));
            ScreenPlayer.all(open, JButton.class).stream().filter(button -> answer.equals(button.getText()))
                    .findFirst().ifPresent(button -> button.doClick(0));
        });
        timer.start();
        try { action.run(); } finally { timer.stop(); }
    }

    private void press(int row, ActionIcon action) {
        Point at = center(row, action);
        send(MouseEvent.MOUSE_PRESSED, at);
        send(MouseEvent.MOUSE_RELEASED, at);
    }

    private void send(int kind, Point at) {
        list().dispatchEvent(new MouseEvent(list(), kind, System.currentTimeMillis(), 0, at.x, at.y, 1, false, MouseEvent.BUTTON1));
    }

    private Point center(int row, ActionIcon action) {
        Rectangle bounds = list().buttonBounds(row, action);
        return new Point((int) bounds.getCenterX(), (int) bounds.getCenterY());
    }

    private String tip(ActionIcon action) {
        Point at = center(0, action);
        return list().getToolTipText(new MouseEvent(list(), MouseEvent.MOUSE_MOVED, 0, 0, at.x, at.y, 0, false));
    }

    private QuestionList list() { return ScreenPlayer.all(page, QuestionList.class).get(0); }
    private Question question(int row) { return list().getModel().getElementAt(row); }
    private JTextArea prompt() { return ScreenPlayer.all(page, JTextArea.class).get(0); }
}
