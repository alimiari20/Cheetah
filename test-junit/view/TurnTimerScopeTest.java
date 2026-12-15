package view;

import model.*;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.DefaultKeyboardFocusManager;
import java.awt.GraphicsEnvironment;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** Raghad Tarabeh / Iteration 3: when the 30 seconds of a turn run, start again and do not run at all. */
class TurnTimerScopeTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    // UT-RT-85
    @Test
    void theTimerRunsForAHumanTurnAndNotForAComputerTurn() throws Exception {
        var game = newGame();
        onGameScreen(frame -> {
            frame.render(game, false);
            assertTrue(timer(frame).isRunning());
            frame.render(game, true);
            assertFalse(timer(frame).isRunning());
            assertEquals(0L, field(frame, "turnElapsed").get(frame));
        });
    }

    // UT-RT-86
    @Test
    void theNextPlayerGetsTheFullThirtySeconds() throws Exception {
        var game = newGame();
        onGameScreen(frame -> {
            frame.render(game, false);
            field(frame, "turnElapsed").setLong(frame, 20_000);
            frame.render(game, false);
            assertEquals(20_000L, field(frame, "turnElapsed").get(frame), "same turn: the time goes on");
            engine.roll(game, die(1));
            engine.pass(game);
            frame.render(game, false);
            assertEquals(0L, field(frame, "turnElapsed").get(frame));
            assertTrue(timer(frame).isRunning());
        });
    }

    // UT-RT-87
    @Test
    void theTimeStandsStillWhileAnotherWindowIsOpen() throws Exception {
        var game = newGame();
        onGameScreen(frame -> {
            frame.render(game, false);
            assertFalse(frame.isActive(), "a question or surprise window takes the focus from the game window");
            field(frame, "turnElapsed").setLong(frame, 5_000);
            field(frame, "lastTick").setLong(frame, 0);          // a long time passed since the last tick
            timer(frame).getActionListeners()[0].actionPerformed(null);
            assertEquals(5_000L, field(frame, "turnElapsed").get(frame));
            assertEquals(1, game.turn());
        });
    }

    // UT-RT-88
    @Test
    void theTimerStopsWhileAnOpponentHeroIsChosen() throws Exception {
        var game = newGame();
        onGameScreen(frame -> {
            frame.render(game, false);
            field(frame, "selectingOpponent").setBoolean(frame, true);
            frame.render(game, false);
            assertFalse(timer(frame).isRunning());
        });
    }

    // UT-RT-89
    @Test
    void theTimerStopsWhenTheGameEnds() throws Exception {
        var game = newGame();
        onGameScreen(frame -> {
            frame.render(game, false);
            assertTrue(timer(frame).isRunning());
            finish(game);
            frame.render(game, false);
            assertFalse(timer(frame).isRunning());
        });
    }

    // UT-RT-90
    @Test
    void theTimerDoesNotRunDuringAReplay() throws Exception {
        var game = newGame();
        var recorder = new ReplayRecorder(game, Map.of());
        finish(game);
        Replay replay = recorder.complete();
        var live = newGame();
        onGameScreen(frame -> {
            frame.render(live, false);
            assertTrue(timer(frame).isRunning());
            frame.showReplay(replay);
            assertFalse(timer(frame).isRunning());
            assertEquals(1, live.turn());
        });
    }

    // UT-RT-96
    @Test
    void aTurnWithoutALegalMovePassesByItselfWithoutAPassButton() throws Exception {
        var game = newGame();
        onGameScreen(frame -> {
            var passes = new AtomicInteger();
            field(frame, "actions").set(frame, Proxy.newProxyInstance(GameFrame.class.getClassLoader(),
                    new Class<?>[]{field(frame, "actions").getType()}, (proxy, method, args) -> {
                        if (method.getName().equals("pass")) passes.incrementAndGet();
                        return null;
                    }));
            engine.roll(game, die(1));
            assertTrue(game.legalPieceIds().isEmpty());
            frame.render(game, false);
            var original = KeyboardFocusManager.getCurrentKeyboardFocusManager();
            KeyboardFocusManager.setCurrentKeyboardFocusManager(new DefaultKeyboardFocusManager() {
                @Override public Window getActiveWindow() { return frame; }
            });
            try {
                field(frame, "lastTick").setLong(frame, TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) - 10);
                timer(frame).getActionListeners()[0].actionPerformed(null);
                assertEquals(0, passes.get(), "the player can first see that there is no move");
                field(frame, "lastTick").setLong(frame, TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) - 6_000);
                timer(frame).getActionListeners()[0].actionPerformed(null);
                assertEquals(1, passes.get());
            } finally {
                KeyboardFocusManager.setCurrentKeyboardFocusManager(original);
            }
        });
    }

    private GameSession newGame() { return engine.start(Difficulty.EASY, List.of("Red", "Green")); }

    /** Sends every hero of the current player straight Home. */
    private void finish(GameSession game) throws ReflectiveOperationException {
        Method direct = GameEngine.class.getDeclaredMethod("finishPieceDirectly", GameSession.class, Piece.class);
        direct.setAccessible(true);
        for (Piece piece : game.current().pieces()) direct.invoke(engine, game, piece);
        assertEquals(GameSession.Phase.FINISHED, game.phase());
    }

    private static Random die(int face) {
        return new Random() {
            @Override public int nextInt(int bound) { return face - 1; }
        };
    }

    private interface Checks { void run(GameFrame frame) throws ReflectiveOperationException; }

    private static void onGameScreen(Checks checks) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        try {
            SwingUtilities.invokeAndWait(() -> {
                Theme.install();
                Messages.apply(false);
                GameFrame frame = new GameFrame();
                try {
                    frame.showGame();
                    checks.run(frame);
                } catch (ReflectiveOperationException failure) {
                    throw new AssertionError(failure);
                } finally {
                    frame.showMainMenu();
                    frame.dispose();
                }
            });
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof Error error) throw error;
            throw failure;
        }
    }

    private static Timer timer(GameFrame frame) throws ReflectiveOperationException {
        return (Timer) field(frame, "turnTimer").get(frame);
    }

    private static Field field(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
