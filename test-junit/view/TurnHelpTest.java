package view;

import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.GameSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** Help for the player during a turn: the boost calculation, the seconds left and the pause when nobody plays. */
class TurnHelpTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @AfterEach
    void backToEnglish() throws Exception {
        SwingUtilities.invokeAndWait(() -> Messages.apply(false));
    }

    // TH-01
    @Test
    void theBoostRollIsExplainedUnderTheDice() throws Exception {
        onGameScreen((frame, calls) -> {
            GameSession game = mediumGame();
            place(game, "red-0", 0);
            place(game, "red-1", 3);
            showAndActivate(frame, game);
            engine.roll(game, dice(5, 3));
            frame.render(game, false);
            assertEquals("5 × 2 = 10", text(frame, "formula"));
            String hint = text(frame, "formulaHint");
            assertTrue(hint.contains("Boost die 3 − 1 = ×2"), hint);
            assertTrue(hint.contains("Home lane: 5 (regular die only)"), hint);
        });
    }

    // TH-02
    @Test
    void aBoostOfZeroIsShownAsNoMovement() throws Exception {
        onGameScreen((frame, calls) -> {
            GameSession game = mediumGame();
            place(game, "red-0", 0);
            showAndActivate(frame, game);
            engine.roll(game, dice(4, 1));
            frame.render(game, false);
            assertEquals("4 × 0 = 0", text(frame, "formula"));
        });
    }

    // TH-03
    @Test
    void theEasyBoardHasNoBoostExplanation() throws Exception {
        onGameScreen((frame, calls) -> {
            GameSession game = engine.start(Difficulty.EASY, List.of("Red", "Green"));
            place(game, "red-0", 0);
            showAndActivate(frame, game);
            engine.roll(game, dice(5, 1));
            frame.render(game, false);
            assertEquals("", text(frame, "formula"));
            assertEquals("", text(frame, "formulaHint"));
        });
    }

    // TH-04
    @Test
    void theExplanationHasHebrewTranslations() throws Exception {
        onEdt(() -> {
            Messages.apply(true);
            for (String text : List.of("Boost die 3 − 1 = ×2", "UltraBoost die 6 − 1 = ×5",
                    "Home lane: 5 (regular die only)")) {
                assertNotEquals(text, Messages.get(text), text);
            }
        });
    }

    // TH-05
    @Test
    void theCountdownShowsTheSecondsLeftAndTurnsRedInTheLastTen() throws Exception {
        onGameScreen((frame, calls) -> {
            showAndActivate(frame, mediumGame());
            JLabel countdown = (JLabel) field(frame, "countdown").get(frame);
            field(frame, "turnElapsed").setLong(frame, 0);
            tick(frame, 5_000);
            assertEquals("0:25", countdown.getText());
            assertEquals(Theme.Tone.ACCENT.color(), countdown.getForeground());
            tick(frame, 16_000);
            assertEquals("0:09", countdown.getText());
            assertEquals(Theme.Tone.DANGER.color(), countdown.getForeground());
        });
    }

    // TH-06
    @Test
    void theCountdownIsEmptyOnAnAutomatedTurn() throws Exception {
        onGameScreen((frame, calls) -> {
            GameSession game = mediumGame();
            showAndActivate(frame, game);
            frame.render(game, true);
            assertEquals("", text(frame, "countdown"));
            assertFalse(((Timer) field(frame, "turnTimer").get(frame)).isRunning());
        });
    }

    // TH-07
    @Test
    void threeTurnsLostOnTimePauseTheGame() throws Exception {
        onGameScreen((frame, calls) -> {
            showAndActivate(frame, mediumGame());
            tick(frame, 31_000);
            tick(frame, 31_000);
            assertEquals(2, calls.stream().filter("timeOut"::equals).count());
            assertFalse(frame.isPaused());
            tick(frame, 31_000);
            assertEquals(3, calls.stream().filter("timeOut"::equals).count());
            assertTrue(frame.isPaused());
        });
    }

    // TH-08
    @Test
    void aRollByThePlayerStartsTheLostTurnCountAgain() throws Exception {
        onGameScreen((frame, calls) -> {
            showAndActivate(frame, mediumGame());
            tick(frame, 31_000);
            tick(frame, 31_000);
            ((JButton) field(frame, "rollButton").get(frame)).doClick(0);
            assertTrue(calls.contains("roll"));
            tick(frame, 31_000);
            tick(frame, 31_000);
            assertFalse(frame.isPaused());
        });
    }

    private GameSession mediumGame() {
        return engine.start(Difficulty.MEDIUM, List.of("Red", "Green"));
    }

    /** Dice that always show the given faces: the regular die has 6 sides, the Boost die 3. */
    private static Random dice(int regular, int boost) {
        return new Random() {
            @Override public int nextInt(int bound) { return bound == 6 ? regular - 1 : Math.min(bound, boost) - 1; }
        };
    }

    /** Puts a hero on a square of its route (the model keeps this method inside its own package). */
    private static void place(GameSession game, String pieceId, int pathIndex) throws ReflectiveOperationException {
        Method place = model.Piece.class.getDeclaredMethod("place", model.Board.class, int.class);
        place.setAccessible(true);
        place.invoke(game.findPiece(pieceId), game.board(), pathIndex);
    }

    private static void showAndActivate(GameFrame frame, GameSession game) {
        frame.setVisible(true);
        frame.showGame();
        frame.render(game, false);
        awaitActive(frame);
    }

    /** Runs the real turn-timer listener once, as if the given time had passed since its last tick. */
    private static void tick(GameFrame frame, long passedMillis) throws ReflectiveOperationException {
        Timer timer = (Timer) field(frame, "turnTimer").get(frame);
        field(frame, "lastTick").setLong(frame, TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) - passedMillis);
        timer.getActionListeners()[0].actionPerformed(new ActionEvent(timer, 0, "tick"));
    }

    /** The visible words of a label, without the HTML used for wrapping. */
    private static String text(GameFrame frame, String name) throws ReflectiveOperationException {
        return ((JLabel) field(frame, name).get(frame)).getText()
                .replaceAll("<br>", "\n").replaceAll("<[^>]+>", "").replace("&nbsp;", "").strip();
    }

    private static Field field(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    /** Opens a game window whose actions are only written down, so the screen is tested without the controller. */
    private void onGameScreen(ScreenCheck check) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        FrontWindow.prepare();
        onEdt(() -> {
            Theme.install();
            Messages.apply(false);
            var frame = new GameFrame();
            List<String> calls = new ArrayList<>();
            frame.setActions((GameFrame.Actions) Proxy.newProxyInstance(GameFrame.Actions.class.getClassLoader(),
                    new Class<?>[]{GameFrame.Actions.class}, (proxy, method, arguments) -> {
                        calls.add(arguments == null || arguments.length == 0 ? method.getName()
                                : method.getName() + " " + arguments[0]);
                        return null;
                    }));
            try {
                check.run(frame, calls);
            } finally {
                frame.setPaused(false);
                frame.showMainMenu();
                frame.dispose();
            }
        });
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

    @FunctionalInterface
    private interface ScreenCheck {
        void run(GameFrame frame, List<String> calls) throws ReflectiveOperationException;
    }
}
