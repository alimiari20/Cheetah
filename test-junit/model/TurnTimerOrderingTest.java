package model;

import controller.GameController;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import view.GameFrame;

import javax.swing.JButton;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.DefaultKeyboardFocusManager;
import java.awt.GraphicsEnvironment;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import static model.PlayerColor.BLUE;
import static model.PlayerColor.RED;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class TurnTimerOrderingTest {
    @ParameterizedTest
    @CsvSource({
            "EASY,29900", "EASY,30000", "EASY,30001",
            "MEDIUM,29900", "MEDIUM,30000", "MEDIUM,30001",
            "HARD,29900", "HARD,30000", "HARD,30001"
    })
    void acceptedSixResolvesOnceAcrossDeadlineAndInactiveWindowCallbacks(
            Difficulty mode, long elapsed, @TempDir Path directory) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Exercises the production JFrame timer listener");
        SwingUtilities.invokeAndWait(() -> {
            var original = KeyboardFocusManager.getCurrentKeyboardFocusManager();
            var focus = new TestFocusManager();
            KeyboardFocusManager.setCurrentKeyboardFocusManager(focus);
            GameFrame frame = null;
            try {
                frame = new GameFrame();
                focus.active = frame;
                var engine = new GameEngine(new BoardRepository());
                var game = engine.start(mode, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
                int start = game.board().path(BLUE).indexOf(game.board().start(RED));
                assertTrue(start >= 0);
                game.findPiece("blue-0").place(game.board(), start);
                game.findPiece("blue-1").place(game.board(), start);
                var dice = new Random() {
                    private int draws;
                    @Override public int nextInt(int bound) {
                        return mode == Difficulty.EASY || draws++ % 2 == 0 ? 5 : 0;
                    }
                };
                var controller = new GameController(frame, engine,
                        new HistoryRepository(directory.resolve("history.csv")), dice);
                var recorder = new ReplayRecorder(game, Map.of());
                field(controller, "session").set(controller, game);
                field(controller, "recorder").set(controller, recorder);
                frame.showGame();
                frame.render(game);
                var roll = (JButton) field(frame, "rollButton").get(frame);
                var timer = (Timer) field(frame, "turnTimer").get(frame);
                var callback = timer.getActionListeners()[0];

                roll.doClick(0);
                assertEquals(GameSession.Phase.SELECT_PIECE, game.phase());
                assertEquals(1, game.pendingExtraRolls());
                setElapsed(frame, elapsed);
                focus.active = null;
                callback.actionPerformed(null);
                assertEquals(GameSession.Phase.SELECT_PIECE, game.phase());
                assertEquals(1, game.pendingExtraRolls());
                focus.active = frame;
                setElapsed(frame, elapsed);
                callback.actionPerformed(null);
                if (elapsed < 30_000) {
                    assertEquals(GameSession.Phase.SELECT_PIECE, game.phase());
                    controller.pass();
                }
                assertFreshBonus(game, 1);

                var events = List.copyOf(game.events());
                callback.actionPerformed(null);
                callback.actionPerformed(null);
                assertEquals(events, game.events());
                assertFreshBonus(game, 1);

                roll.doClick(0);
                assertEquals(1, game.pendingExtraRolls());
                setElapsed(frame, 30_000);
                callback.actionPerformed(null);
                assertFreshBonus(game, 2);

                roll.doClick(0);
                assertEquals(BLUE, game.current().color());
                assertEquals(2, game.turn());
                assertEquals(0, game.consecutiveSixes());
                @SuppressWarnings("unchecked")
                var frames = (List<Replay.Frame>) field(recorder, "frames").get(recorder);
                assertEquals(2L, frames.stream().filter(f -> f.kind() == Replay.Kind.PASS).count());

                frame.showMainMenu();
                assertFalse(timer.isRunning());
                events = List.copyOf(game.events());
                int frameCount = frames.size();
                callback.actionPerformed(null);
                assertEquals(events, game.events());
                assertEquals(frameCount, frames.size());
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            } finally {
                if (frame != null) frame.dispose();
                KeyboardFocusManager.setCurrentKeyboardFocusManager(original);
            }
        });
    }

    private static void assertFreshBonus(GameSession game, int streak) {
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertEquals(RED, game.current().color());
        assertEquals(1, game.turn());
        assertEquals(streak, game.consecutiveSixes());
        assertEquals(0, game.pendingExtraRolls());
    }

    private static void setElapsed(GameFrame frame, long elapsed) throws ReflectiveOperationException {
        field(frame, "turnElapsed").setLong(frame, elapsed);
        field(frame, "lastTick").setLong(frame, TimeUnit.NANOSECONDS.toMillis(System.nanoTime()));
    }

    private static Field field(Object owner, String name) throws ReflectiveOperationException {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static final class TestFocusManager extends DefaultKeyboardFocusManager {
        private Window active;
        @Override public Window getActiveWindow() { return active; }
    }
}
