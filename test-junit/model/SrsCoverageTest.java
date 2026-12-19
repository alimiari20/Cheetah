package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import view.QuestionDialog;

import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JRadioButton;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** SRS requirements that had no direct test before: 3.2.2.3.2-3.2.2.3.4 (arrows), 3.2.5.3.8 and 3.4.1. */
class SrsCoverageTest {
    private static final int BOARDS = 20;

    // UT-RT-185  SRS 3.2.2.3.2-3.2.2.3.4: Easy has 4 arrows, Medium 8 and Hard 12, with four starting squares.
    @ParameterizedTest
    @CsvSource({"EASY, 4", "MEDIUM, 8", "HARD, 12"})
    void everyBoardHasTheArrowSquaresTheSrsNames(Difficulty level, long arrows) {
        BoardRepository repository = new BoardRepository();
        for (int seed = 0; seed < BOARDS; seed++) {
            Board board = BoardFactory.forDifficulty(level, repository).createBoard(new Random(seed));
            var counts = board.symbolCounts();
            assertEquals(arrows, (long) counts.getOrDefault("arrow", 0L), level.name() + " board #" + seed + ": arrows");
            assertEquals(4L, (long) counts.getOrDefault("start", 0L), level.name() + " board #" + seed + ": starting squares");
        }
    }

    // UT-RT-186  SRS 3.2.5.3.8: a human answers a question without a countdown; the window waits for the answer.
    @Test
    @Timeout(30)
    void aQuestionWaitsForAHumanAnswerWithoutATimeLimit() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        Question question = LegacyQuestionFixture.read().stream()
                .filter(q -> q.difficulty() == Difficulty.MEDIUM).findFirst().orElseThrow();
        // Longer than every timer the question window has (the computer player answers after 0.85 s + 1.45 s).
        int waitMillis = 3000;
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicReference<QuestionDialog.Result> answer = new AtomicReference<>();
        AtomicBoolean checked = new AtomicBoolean(false);
        SwingUtilities.invokeAndWait(() -> {
            JFrame owner = new JFrame();
            Timer later = new Timer(waitMillis, event -> {
                JDialog dialog = openDialog(owner);
                checked.set(true);
                try {
                    assertNotNull(dialog, "the question window is still open after " + waitMillis + " ms");
                    List<JRadioButton> choices = all(dialog, JRadioButton.class);
                    assertEquals(4, choices.size());
                    assertTrue(choices.stream().noneMatch(AbstractButton::isSelected), "no answer was chosen for the player");
                    assertTrue(choices.stream().allMatch(Component::isEnabled), "the answers can still be chosen");
                    assertTrue(all(dialog, JLabel.class).stream().map(JLabel::getText)
                            .noneMatch(text -> text != null && text.matches(".*\\b\\d+\\s*(s|sec|seconds)\\b.*")),
                            "no countdown is shown");
                    choices.get(question.correctIndex()).doClick(0);
                    JButton apply = all(dialog, JButton.class).stream()
                            .filter(button -> button.isEnabled() && button.getText() != null
                                    && button.getText().contains("CHECK ANSWER"))
                            .findFirst().orElseThrow();
                    apply.doClick(0);                          // shows the result
                    apply.doClick(0);                          // continues
                } catch (Throwable problem) {
                    failure.set(problem);
                    if (dialog != null) dialog.dispose();
                }
            });
            later.setRepeats(false);
            later.start();
            try {
                answer.set(QuestionDialog.askRecorded(owner, question, -1));
            } finally {
                later.stop();
                owner.dispose();
            }
        });
        assertTrue(checked.get(), "the question window closed by itself before the player answered");
        if (failure.get() != null) throw new AssertionError(failure.get());
        assertEquals(question.correctIndex(), answer.get().selected(), "the late answer was accepted");
        assertTrue(answer.get().correct());
    }

    // UT-RT-187  SRS 3.4.1: MVC - the model does not use the view or the controller.
    @Test
    void theModelDoesNotUseTheViewOrTheController() throws IOException {
        Path model = Path.of("src", "model");
        assertTrue(Files.isDirectory(model), "run from the project folder: " + model.toAbsolutePath());
        Pattern use = Pattern.compile("^\\s*import\\s+(static\\s+)?(view|controller)\\.|\\b(view|controller)\\.[A-Z]\\w*",
                Pattern.MULTILINE);
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(model)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                Matcher matcher = use.matcher(withoutComments(Files.readString(file, StandardCharsets.UTF_8)));
                while (matcher.find()) found.add(model.relativize(file) + ": " + matcher.group().trim());
            }
        }
        assertEquals(List.of(), found, "model classes that use the view or the controller");
    }

    /** Removes comments and string literals, so only real code is checked. */
    private static String withoutComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", " ")
                .replaceAll("\"(\\\\.|[^\"\\\\])*\"", "\"\"")
                .replaceAll("//[^\\r\\n]*", " ");
    }

    private static JDialog openDialog(JFrame owner) {
        for (Window window : owner.getOwnedWindows()) {
            if (window instanceof JDialog dialog && dialog.isShowing()) return dialog;
        }
        return null;
    }

    private static <T extends Component> List<T> all(Container root, Class<T> type) {
        List<T> found = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) found.add(type.cast(child));
            if (child instanceof Container container) found.addAll(all(container, type));
        }
        return found;
    }
}
