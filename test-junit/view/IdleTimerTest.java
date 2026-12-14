package view;

import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.GameSession;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.GraphicsEnvironment;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Raghad Tarabeh / Iteration 3: less CPU while nothing happens. The animation timers tick less often,
 * the glow keeps its speed, and a board that is not on the screen does not animate at all.
 */
class IdleTimerTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    // UT-RT-36
    @Test
    void theTimersTickAtTheCalmerRates() throws Exception {
        onGameScreen(rolledThree(), (frame, board) -> {
            assertEquals(80, ((Timer) field(board, "glowTimer")).getDelay(), "glow: 12 frames a second");
            assertEquals(150, ((Timer) field(board, "lifeTimer")).getDelay(), "blinking heroes");
            assertEquals(100, ((Timer) field(frame, "turnTimer")).getDelay(), "turn time line");
        });
    }

    // UT-RT-37
    @Test
    void theGlowKeepsItsSpeedWithFewerFrames() throws Exception {
        onGameScreen(rolledThree(), (frame, board) -> {
            Timer glow = (Timer) field(board, "glowTimer");
            float before = (float) field(board, "glowPhase");
            glow.getActionListeners()[0].actionPerformed(null);
            float step = (float) field(board, "glowPhase") - before;
            assertEquals(0.24f, step, 1e-5f);
            // the old timer moved 0.12 every 40 ms: the same 3 units a second
            assertEquals(0.12f / 40, step / glow.getDelay(), 1e-6f);
        });
    }

    // UT-RT-38
    @Test
    void theGlowStopsWhenNoHeroCanMove() throws Exception {
        GameSession beforeTheRoll = engine.start(Difficulty.EASY, List.of("Red", "Green"));
        onGameScreen(beforeTheRoll, (frame, board) -> {
            assertTrue(beforeTheRoll.legalPieceIds().isEmpty());
            float before = (float) field(board, "glowPhase");
            ((Timer) field(board, "glowTimer")).getActionListeners()[0].actionPerformed(null);
            assertEquals(before, (float) field(board, "glowPhase"), "nothing glows, so nothing is painted");
        });
    }

    // UT-RT-39
    @Test
    void aBoardThatIsNotOnTheScreenDoesNotAnimate() throws Exception {
        onGameScreen(rolledThree(), (frame, board) -> {
            assertFalse(board.isShowing(), "the window of this test is never shown");
            int before = (int) field(board, "lifeTick");
            Method tick = BoardPanel.class.getDeclaredMethod("tickLife");
            tick.setAccessible(true);
            for (int i = 0; i < 5; i++) tick.invoke(board);
            assertEquals(before, (int) field(board, "lifeTick"));
        });
    }

    private interface Screen { void run(GameFrame frame, BoardPanel board) throws Exception; }

    private static void onGameScreen(GameSession game, Screen checks) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            Messages.apply(false);
            GameFrame frame = new GameFrame();
            try {
                frame.showGame();
                frame.render(game, false);
                checks.run(frame, (BoardPanel) field(frame, "boardPanel"));
            } catch (Exception failure) {
                throw new AssertionError(failure);
            } finally {
                frame.showMainMenu();
                frame.dispose();
            }
        });
    }

    /** An Easy game where Red has one hero on its start square and rolled a 3: that hero can move. */
    private GameSession rolledThree() throws ReflectiveOperationException {
        GameSession game = engine.start(Difficulty.EASY, List.of("Red", "Green"));
        Method place = model.Piece.class.getDeclaredMethod("place", model.Board.class, int.class);
        place.setAccessible(true);
        place.invoke(game.findPiece("red-0"), game.board(), 0);
        engine.roll(game, new Random() {
            @Override public int nextInt(int bound) { return 2; }
        });
        return game;
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
}
