package model;

import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import view.GameFrame;
import view.QuestionDialog;

import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class BilingualGameplaySwingTest {
    @ParameterizedTest
    @CsvSource({"true,true", "true,false", "false,true", "false,false"})
    @Timeout(25)
    void aLiveGameQuestionChangesLanguageAndStillGradesTheSameChoice(boolean attachView, boolean correct) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        var initial = QuestionRepository.readBundledTsv();
        var question = new QuestionBank(new Random(2), initial, new Random(29)).nextForPlay(Difficulty.EASY).displayed();
        Method changeLanguage = view.Messages.class.getDeclaredMethod("apply", boolean.class);
        Method currentLanguage = view.Messages.class.getDeclaredMethod("isHebrew");
        changeLanguage.setAccessible(true);
        currentLanguage.setAccessible(true);
        SwingUtilities.invokeAndWait(() -> {
            boolean original = (boolean) invoke(currentLanguage);
            var frame = new GameFrame();
            try {
                invoke(changeLanguage, true);
                frame.setVisible(true);
                var engine = new GameEngine(new BoardRepository());
                var session = engine.start(Difficulty.MEDIUM, List.of("A", "B"));
                if (attachView) frame.observeSession(session, () -> false);
                var received = new ArrayList<GameEvent>();
                session.addObserver(received::add);
                var piece = session.current().pieces().get(0);
                SurpriseFixture.mark(session, piece.route(session.board()).get(5), "question", "green");
                piece.place(session.board(), 4);
                engine.shiftPiece(session, piece, 1);
                session.recordArrival(piece, 4);
                var pending = engine.beginQuestion(session, piece.id(), question);
                int choice = correct ? question.correctIndex() : (question.correctIndex() + 1) % 4;
                var failure = new AtomicReference<Throwable>();
                long limit = System.nanoTime() + 8_000_000_000L;
                Timer inspect = new Timer(15, event -> {
                    for (var window : frame.getOwnedWindows()) {
                        if (!(window instanceof JDialog dialog) || !dialog.isShowing()) continue;
                        try {
                            assertTrue(System.nanoTime() < limit);
                            var radio = components(dialog, JRadioButton.class);
                            assertEquals(4, radio.size());
                            var text = components(dialog, JTextArea.class);
                            assertTrue(text.stream().anyMatch(area -> area.isShowing() && area.getText().equals(question.prompt(true))));
                            for (int i = 0; i < 4; i++) {
                                assertTrue(radio.get(i).getAccessibleContext().getAccessibleName().contains(question.answers(true).get(i)));
                            }
                            radio.get(choice).doClick(0);
                            invoke(changeLanguage, false);
                            assertTrue(radio.get(choice).isSelected());
                            assertTrue(text.stream().anyMatch(area -> area.isShowing() && area.getText().equals(question.text())));
                            invoke(changeLanguage, true);
                            assertTrue(radio.get(choice).isSelected());
                            var apply = components(dialog, JButton.class).stream()
                                    .filter(button -> button.getText().equals(view.Messages.get("CHECK ANSWER")))
                                    .findFirst().orElseThrow();
                            apply.doClick(0);
                            assertEquals(1, received.size());
                            if (attachView) assertTrue(text.stream().anyMatch(area -> area.isShowing() && area.getText().equals(question.rationale(true))));
                            else assertTrue(components(dialog, JLabel.class).stream().anyMatch(label ->
                                    label.getText().equals(view.Messages.get(correct ? "Correct answer recorded." : "Incorrect answer recorded."))));
                            apply.doClick(0);
                        } catch (Throwable problem) {
                            failure.set(problem);
                            dialog.dispose();
                        }
                    }
                });
                inspect.start();
                QuestionDialog.Result answer;
                try {
                    answer = QuestionDialog.askRecorded(frame, session, pending, -1);
                } finally {
                    inspect.stop();
                }
                if (failure.get() != null) throw new AssertionError(failure.get());
                assertEquals(choice, answer.selected());
                assertEquals(correct, answer.correct());
                assertEquals(correct, engine.applyPendingQuestion(session, piece.id(), pending).correct());
                assertEquals(correct ? 6 : 4, piece.pathIndex());
                assertEquals(1, received.size());
            } finally {
                frame.stopObservingSession();
                frame.dispose();
                invoke(changeLanguage, original);
            }
        });
    }

    private static Object invoke(Method method, Object... args) {
        try {
            return method.invoke(null, args);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static <T extends Component> List<T> components(Container container, Class<T> type) {
        var found = new ArrayList<T>();
        for (Component child : container.getComponents()) {
            if (type.isInstance(child)) found.add(type.cast(child));
            if (child instanceof Container nested) found.addAll(components(nested, type));
        }
        return found;
    }
}
