package model;

import controller.GameController;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import view.FrontWindow;
import view.GameFrame;
import view.Theme;

import javax.swing.JButton;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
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

class TimerNoMoveBonusTest {
    @ParameterizedTest
    @CsvSource({
            "EASY,6,0,true", "MEDIUM,6,0,true", "HARD,6,0,true",
            "EASY,6,1,true", "MEDIUM,6,1,true", "HARD,6,1,true",
            "MEDIUM,1,1,true", "EASY,6,0,false", "EASY,0,0,true"
    })
    void deadlineResolvesAcceptedRollBeforeConsideringTurnForfeit(
            Difficulty difficulty, int face, int priorSixes, boolean blocked, @TempDir Path directory) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires the real Swing timer and active game window");
        FrontWindow.prepare();
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            var frame = new GameFrame();
            try {
                var engine = new GameEngine(new BoardRepository());
                var game = engine.start(difficulty, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
                if (blocked) {
                    int start = game.board().path(BLUE).indexOf(game.board().start(RED));
                    assertTrue(start >= 0);
                    game.findPiece("blue-0").place(game.board(), start);
                    game.findPiece("blue-1").place(game.board(), start);
                }
                var random = new Random() {
                    int rolls;
                    boolean standard = true;

                    @Override public int nextInt(int bound) {
                        if (standard) {
                            assertEquals(6, bound);
                            standard = difficulty == Difficulty.EASY;
                            return (++rolls <= priorSixes ? 6 : face) - 1;
                        }
                        assertEquals(difficulty == Difficulty.MEDIUM ? 3 : 6, bound);
                        standard = true;
                        return 0;
                    }
                };
                var controller = new GameController(frame, engine,
                        new HistoryRepository(directory.resolve("history.csv")), random);
                var recorder = new ReplayRecorder(game, Map.of());
                field(controller, "session").set(controller, game);
                field(controller, "recorder").set(controller, recorder);
                controller.start();
                frame.showGame();
                frame.render(game);
                awaitActive(frame);
                var roll = (JButton) field(frame, "rollButton").get(frame);
                var timer = (Timer) field(frame, "turnTimer").get(frame);
                for (int i = 0; i < priorSixes; i++) {
                    roll.doClick(0);
                    assertTrue(game.legalPieceIds().isEmpty());
                    assertEquals(1, game.pendingExtraRolls());
                    controller.pass();
                    assertEquals(GameSession.Phase.ROLL, game.phase());
                }

                field(frame, "turnElapsed").setLong(frame, 29_999);
                if (face != 0) {
                    roll.doClick(0);
                    assertEquals(GameSession.Phase.SELECT_PIECE, game.phase());
                    assertEquals(face == 6 ? 1 : 0, game.pendingExtraRolls());
                    assertEquals(blocked, game.legalPieceIds().isEmpty());
                }
                assertTrue(timer.isRunning());
                // Tick the real Swing listener synchronously with a controlled elapsed
                // interval. The accepted Roll click and timer reset still use production logic.
                field(frame, "lastTick").setLong(frame,
                        TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) - 2);
                assertEquals(1, timer.getActionListeners().length);
                timer.getActionListeners()[0].actionPerformed(new ActionEvent(timer, 0, "deadline"));

                boolean retainsTurn = face == 6;
                assertEquals(retainsTurn ? RED : BLUE, game.current().color());
                assertEquals(retainsTurn ? 1 : 2, game.turn());
                assertEquals(retainsTurn ? priorSixes + 1 : 0, game.consecutiveSixes());
                assertEquals(GameSession.Phase.ROLL, game.phase());
                assertEquals(0, game.pendingExtraRolls());
                assertTrue(game.legalPieceIds().isEmpty());
                assertTrue(roll.isEnabled());
                assertSame(game.current(), field(frame, "timerPlayer").get(frame));
                assertEquals(0, field(frame, "turnElapsed").getLong(frame), "The next roll has a fresh clock");
                assertEquals(!blocked, game.findPlayer(RED).pieces().stream()
                        .anyMatch(piece -> piece.state() == Piece.State.TRACK));
                assertEquals(face == 0, game.events().stream().anyMatch(event -> event.contains("ran out of time")));
                @SuppressWarnings("unchecked")
                var frames = (List<Replay.Frame>) field(recorder, "frames").get(recorder);
                assertEquals(face == 0 ? Replay.Kind.TURN : blocked ? Replay.Kind.PASS : Replay.Kind.TURN,
                        frames.get(frames.size() - 1).kind());
                assertEquals(face != 0 && !blocked, frames.stream().anyMatch(f -> f.kind() == Replay.Kind.MOVE));
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            } finally {
                frame.showMainMenu();
                frame.dispose();
            }
        });
    }

    private static Field field(Object object, String name) throws ReflectiveOperationException {
        var field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void awaitActive(GameFrame frame) {
        if (frame.isActive()) return;
        frame.toFront();
        frame.requestFocus();
        var loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        var poll = new Timer(15, event -> {
            if (frame.isActive() || System.nanoTime() >= deadline) loop.exit();
        });
        poll.start();
        try { loop.enter(); } finally { poll.stop(); }
        assertTrue(frame.isActive(), "The real timer only ticks while the game window is active");
    }
}
