package view;

import model.Difficulty;
import model.Question;
import model.QuestionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Raghad Tarabeh / Iteration 3: the question dialog fits its content, so the question and all four
 * answers show without scrolling, and it never grows taller than the usable screen.
 */
class QuestionDialogFitTest {

    /** Longer than any question in the bank: four two-line answers and a three-line explanation. */
    private static final Question EXTRA_LONG = new Question("fit-1", Difficulty.HARD, "Testing",
            "During a code review the team finds that a module has many conditions and loops. Which testing "
                    + "approach should they use to make sure that every branch of the module runs at least once?",
            List.of("Black-box testing with equivalence classes, because it is based only on the requirements",
                    "White-box testing with branch coverage, because it is based on the control-flow graph of the code",
                    "Acceptance testing by the customer, because the customer knows which branches are important",
                    "Regression testing only, because the module was already tested in the previous iteration"),
            1, "Branch coverage is a white-box criterion: the test cases are chosen from the control-flow graph "
                    + "so that every decision in the code takes both its true and its false outcome.");

    @AfterEach
    void english() throws Exception {
        SwingUtilities.invokeAndWait(() -> Messages.apply(false));
    }

    // UT-RT-27
    @Test
    void allFourAnswersShowWithoutScrolling() throws Exception {
        whileOpen(longestInTheBank(), dialog -> {
            assertAnswersFit(dialog);
            assertFalse(answers(dialog).getVerticalScrollBar().isShowing(), "no scroll bar for the answers");
            assertEquals(4, all(dialog, JRadioButton.class).size());
        });
    }

    // UT-RT-28
    @Test
    void theQuestionTextIsReadOnly() throws Exception {
        Question question = longestInTheBank();
        whileOpen(question, dialog -> {
            JTextArea prompt = area(dialog, question.text());
            assertFalse(prompt.isEditable(), "the player must not be able to change the question");
            assertFalse(prompt.isFocusable(), "the question text must not take the keyboard focus");
        });
    }

    // UT-RT-29
    @Test
    void afterTheAnswerTheExplanationAndAllAnswersStillFit() throws Exception {
        Question question = longestInTheBank();
        whileOpen(question, dialog -> {
            all(dialog, JRadioButton.class).get(question.correctIndex()).doClick(0);
            button(dialog, "CHECK ANSWER").doClick(0);
        }, dialog -> {
            JTextArea explanation = area(dialog, question.explanation());
            assertTrue(explanation.isShowing(), "the explanation is shown");
            assertTrue(explanation.getHeight() > 0, "the explanation has a height");
            assertAnswersFit(dialog);
            assertTrue(dialog.getHeight() <= usableHeight(dialog), "still inside the screen");
        });
    }

    // UT-RT-30
    @Test
    void theDialogKeepsAReadableWidthInsideTheScreen() throws Exception {
        whileOpen(longestInTheBank(), dialog -> {
            assertTrue(dialog.getWidth() >= 640, "keeps a readable width: " + dialog.getWidth());
            assertTrue(dialog.getHeight() <= usableHeight(dialog), "taller than the screen: " + dialog.getHeight());
        });
    }

    // UT-RT-31
    @Test
    void anExtraLongQuestionStaysInsideTheScreenAndTheAnswersCanScroll() throws Exception {
        whileOpen(EXTRA_LONG, dialog -> {
            all(dialog, JRadioButton.class).get(EXTRA_LONG.correctIndex()).doClick(0);
            button(dialog, "CHECK ANSWER").doClick(0);
        }, dialog -> {
            assertTrue(dialog.getHeight() <= usableHeight(dialog), "taller than the screen: " + dialog.getHeight());
            JScrollPane answers = answers(dialog);
            int hidden = answers.getViewport().getView().getPreferredSize().height
                    - answers.getViewport().getExtentSize().height;
            // On a small or scaled screen the last answer may be hidden; the scroll bar must then reach it.
            if (hidden > 0) {
                assertTrue(answers.getVerticalScrollBar().isShowing(), "a scroll bar reaches the hidden answers");
                assertTrue(answers.getVerticalScrollBar().getMaximum()
                        >= answers.getViewport().getView().getPreferredSize().height);
            }
        });
    }

    /** The longest question of the real bank (question, answers and explanation): today Q046. */
    private static Question longestInTheBank() throws Exception {
        Path file = Files.createTempDirectory("fit").resolve("questions.tsv");
        return new QuestionRepository(file).readExcel().stream()
                .max(Comparator.comparingInt(q -> q.text().length() + q.explanation().length()
                        + 3 * q.answers(false).stream().mapToInt(String::length).sum()))
                .orElseThrow();
    }

    private static void assertAnswersFit(JDialog dialog) {
        JScrollPane answers = answers(dialog);
        int needed = answers.getViewport().getView().getPreferredSize().height;
        int shown = answers.getViewport().getExtentSize().height;
        assertTrue(shown >= needed, "the four answers need " + needed + " px but only " + shown
                + " px are shown (dialog " + dialog.getHeight() + " of " + usableHeight(dialog) + " px)");
    }

    /** Opens the dialog, runs the checks while it is shown, then closes it. */
    private static void whileOpen(Question question, Consumer<JDialog> checks) throws Exception {
        whileOpen(question, dialog -> { }, checks);
    }

    /**
     * Opens the dialog, runs the action (for example CHECK ANSWER), waits until the dialog has finished
     * resizing to its new content, runs the checks until they hold, then closes it. Resizing a shown window is applied by
     * the window system a moment later, so the checks look at the dialog as the player sees it.
     */
    private static void whileOpen(Question question, Consumer<JDialog> action, Consumer<JDialog> checks) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing dialog");
        AtomicReference<Throwable> failure = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            Messages.apply(false);
            JFrame owner = new JFrame();
            Timer look = new Timer(150, null);
            look.addActionListener(event -> {
                for (Window window : owner.getOwnedWindows()) {
                    if (!(window instanceof JDialog dialog) || !dialog.isShowing()) continue;
                    look.stop();
                    try {
                        action.accept(dialog);
                    } catch (Throwable error) {
                        failure.set(error);
                        dialog.dispose();
                        return;
                    }
                    long deadline = System.currentTimeMillis() + SETTLE_LIMIT_MS;
                    int[] stable = {0};
                    String[] last = {""};
                    Timer settle = new Timer(SETTLE_TICK_MS, null);
                    settle.addActionListener(tick -> {
                        String now = layoutOf(dialog);
                        stable[0] = now.equals(last[0]) ? stable[0] + 1 : 0;
                        last[0] = now;
                        boolean patient = System.currentTimeMillis() < deadline;
                        if (stable[0] < SETTLED_TICKS && patient) return;
                        try {
                            checks.accept(dialog);
                        } catch (Throwable error) {
                            if (error instanceof AssertionError && patient) {   // a busy window system resizes later still
                                stable[0] = 0;
                                return;
                            }
                            failure.set(error);
                        }
                        settle.stop();
                        dialog.dispose();
                    });
                    settle.start();
                    return;
                }
            });
            look.start();
            try {
                QuestionDialog.ask(owner, question);
            } finally {
                look.stop();
                owner.dispose();
            }
        });
        if (failure.get() instanceof AssertionError error) throw error;
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    private static final int SETTLE_TICK_MS = 50, SETTLED_TICKS = 3, SETTLE_LIMIT_MS = 20_000;

    /** Sizes that change while the window system applies a resize: the dialog and the visible answer area. */
    private static String layoutOf(JDialog dialog) {
        JScrollPane answers;
        try {
            answers = answers(dialog);
        } catch (AssertionError missing) {
            return "no answer list";   // the checks report it
        }
        return dialog.getWidth() + "x" + dialog.getHeight() + " " + answers.getViewport().getExtentSize()
                + " " + answers.getViewport().getView().getPreferredSize();
    }

    private static int usableHeight(Window window) {
        GraphicsConfiguration screen = window.getGraphicsConfiguration();
        Rectangle bounds = screen.getBounds();
        Insets taskbar = Toolkit.getDefaultToolkit().getScreenInsets(screen);
        return bounds.height - taskbar.top - taskbar.bottom;
    }

    private static JTextArea area(Container root, String text) {
        return all(root, JTextArea.class).stream().filter(area -> area.getText().equals(text))
                .findFirst().orElseThrow(() -> new AssertionError("no text area with " + text));
    }

    private static JButton button(Container root, String text) {
        return all(root, JButton.class).stream().filter(b -> b.getText().equals(Messages.get(text)))
                .findFirst().orElseThrow(() -> new AssertionError("no button " + text));
    }

    /** The scroll pane that holds the four answers. */
    private static JScrollPane answers(Container root) {
        return all(root, JScrollPane.class).stream()
                .filter(pane -> pane.getViewport().getView() instanceof Container view
                        && all(view, JRadioButton.class).size() == 4)
                .findFirst().orElseThrow(() -> new AssertionError("no answer list"));
    }

    private static <T extends Component> List<T> all(Container root, Class<T> type) {
        List<T> found = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) found.add(type.cast(child));
            if (child instanceof Container inner) found.addAll(all(inner, type));
        }
        return found;
    }
}
