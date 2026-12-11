package view;

import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.GameSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.GraphicsEnvironment;
import java.awt.event.ActionEvent;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class HopLifecycleTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void backwardMovementCancelsAnActiveForwardHop(Difficulty mode) throws Exception {
        onEdt(() -> {
            var board = new BoardPanel();
            try {
                var game = game(mode);
                startHop(board, game);
                var piece = game.findPiece("red-0");
                engine.shiftPiece(game, piece, 4);
                board.setSession(game);
                assertTrue(timer(board).isRunning());

                engine.shiftPiece(game, piece, -3);
                board.setSession(game);
                assertEquals(1, piece.pathIndex());
                assertStopped(board);
            } finally {
                board.cancelHop();
            }
        });
    }

    @Test
    void thirtySquareHopFinishesWithinTheAnimationBudget() throws Exception {
        onEdt(() -> {
            var board = new BoardPanel();
            try {
                var game = game(Difficulty.HARD);
                var piece = game.current().pieces().get(0);
                var sixes = new Random() {
                    @Override public int nextInt(int bound) { return bound - 1; }
                };
                engine.roll(game, sixes);
                engine.move(game, piece.id());
                engine.completeMove(game);
                board.setSession(game);
                engine.roll(game, sixes);
                engine.move(game, piece.id());
                assertEquals(30, piece.pathIndex());
                board.setSession(game);
                assertTrue(timer(board).isRunning());
                double step = field(board, "hopStepMillis").getDouble(board);
                assertTrue(step > 0 && 30 * step <= 651, "Thirty steps must fit the 650 ms animation");
            } finally {
                board.cancelHop();
            }
        });
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void obsoleteCallbackDoesNotClearAReplacementHop(Difficulty mode) throws Exception {
        onEdt(() -> {
            var board = new BoardPanel();
            try {
                startHop(board, game(mode));
                var timer = timer(board);
                var callback = timer.getActionListeners()[0];
                var replacement = game(mode);
                startHop(board, replacement);
                // Keep the new animation in its active interval without relying on EDT scheduling speed.
                field(board, "hopStartedAt").setLong(board, System.currentTimeMillis() + 10_000);
                var route = field(board, "hopSquares").get(board);
                callback.actionPerformed(new ActionEvent(timer, 0, "old notification"));
                assertTrue(timer.isRunning());
                assertEquals(1, timer.getActionListeners().length);
                assertEquals("red-0", field(board, "hopPieceId").get(board));
                assertEquals(route, field(board, "hopSquares").get(board));
                assertEquals(0, replacement.findPiece("red-0").pathIndex());
            } finally {
                board.cancelHop();
            }
        });
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void componentEndsHopWithoutPaintingAndIgnoresObsoleteCallback(Difficulty mode) throws Exception {
        onEdt(() -> {
            var board = new BoardPanel();
            try {
                var game = game(mode);
                startHop(board, game);
                var timer = timer(board);
                var stale = timer.getActionListeners()[0];
                var events = List.copyOf(game.events());
                var turn = game.turn();
                var bonus = game.pendingExtraRolls();
                var before = field(board, "hopStartedAt");
                before.setLong(board, before.getLong(board) - 10_000);
                stale.actionPerformed(new ActionEvent(timer, 0, "completion"));
                assertStopped(board);

                board.cancelHop();
                board.cancelHop();
                var replacement = game(mode);
                board.setSession(replacement);
                stale.actionPerformed(new ActionEvent(timer, 0, "obsolete"));
                assertStopped(board);
                assertEquals(events, game.events());
                assertEquals(turn, game.turn());
                assertEquals(bonus, game.pendingExtraRolls());
                assertEquals(0, game.findPiece("red-0").pathIndex());
                assertEquals(GameSession.Phase.ROLL, replacement.phase());
                assertNull(replacement.dice());

                startHop(board, replacement);
                board.setSession(game(mode));
                assertStopped(board);
            } finally {
                board.cancelHop();
            }
        });
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void menuHistoryAndWindowDisposalCancelTheOldHopAcrossRestarts(Difficulty mode) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        onEdt(() -> {
            var frame = new GameFrame();
            try {
                var board = (BoardPanel) field(frame, "boardPanel").get(frame);
                for (int iteration = 0; iteration < 3; iteration++) {
                    var game = game(mode);
                    frame.showGame();
                    frame.render(game);
                    startHop(board, game);
                    switch (iteration) {
                        case 0 -> frame.showMainMenu();
                        case 1 -> frame.showHistory(List.of());
                        default -> frame.dispose();
                    }
                    assertStopped(board);
                    assertEquals(0, game.findPiece("red-0").pathIndex());
                }
            } finally {
                frame.dispose();
            }
        });
    }

    private GameSession game(Difficulty mode) {
        return engine.start(mode, List.of("Red", "Green"));
    }

    private void startHop(BoardPanel board, GameSession game) throws ReflectiveOperationException {
        board.setSession(game);
        engine.roll(game, new Random() {
            @Override public int nextInt(int bound) { return bound == 6 ? 5 : 0; }
        });
        engine.move(game, "red-0");
        board.setSession(game);
        assertTrue(timer(board).isRunning());
        assertEquals("red-0", field(board, "hopPieceId").get(board));
    }

    private static Timer timer(BoardPanel board) throws ReflectiveOperationException {
        return (Timer) field(board, "hopTimer").get(board);
    }

    private static void assertStopped(BoardPanel board) throws ReflectiveOperationException {
        assertFalse(timer(board).isRunning());
        assertNull(field(board, "hopPieceId").get(board));
        assertEquals(List.of(), field(board, "hopSquares").get(board));
        assertEquals(0, field(board, "hopStartedAt").getLong(board));
        assertEquals(0.0, field(board, "hopStepMillis").getDouble(board));
    }

    private static Field field(Object owner, String name) throws ReflectiveOperationException {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void onEdt(EdtCheck check) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                check.run();
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        });
    }

    @FunctionalInterface
    private interface EdtCheck {
        void run() throws ReflectiveOperationException;
    }
}
