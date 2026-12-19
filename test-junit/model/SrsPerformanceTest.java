package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import view.BoardPanel;
import view.QuestionDialog;
import view.UiKit;

import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.AWTEvent;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static model.PlayerColor.BLUE;
import static model.PlayerColor.RED;
import static model.SurpriseOutcome.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * SRS 3.3 performance requirements, measured on the real classes. Each operation runs once to warm up and then
 * {@value #RUNS} times; the slowest run must be within the SRS limit. The times are printed for the Scrum notes.
 * History is saved in a temporary folder only; the real ~/.cheetah-ludo folder is never used.
 */
class SrsPerformanceTest {
    private static final int RUNS = 5;
    private static final int BOARD_SIZE = 710;
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @TempDir
    Path folder;

    // UT-RT-180  SRS 3.3.1: the selected board is initialized and displayed within 3 seconds.
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    @Timeout(120)
    void theBoardIsBuiltAndDrawnWithinThreeSeconds(Difficulty level) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        long[] times = measure(RUNS, run -> onScreen(() -> {
            long start = System.nanoTime();
            GameSession game = engine.start(level, List.of("Red", "Green", "Yellow", "Blue"));
            BoardPanel board = new BoardPanel();
            board.setSize(BOARD_SIZE, BOARD_SIZE);
            board.setSession(game);
            paint(board);
            return System.nanoTime() - start;
        }));
        check("3.3.1 board " + level.name(), times, 3000);
    }

    // UT-RT-181  SRS 3.3.2: the dice result and the new piece position are shown within 1 second.
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    @Timeout(120)
    void aRollAndAMoveAreShownWithinOneSecond(Difficulty level) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        long[] times = measure(RUNS, run -> onScreen(() -> {
            GameSession game = twoPlayers(level);
            game.findPiece("red-0").place(game.board(), 0);
            BoardPanel board = new BoardPanel();
            board.setSize(BOARD_SIZE, BOARD_SIZE);
            board.setSession(game);
            paint(board);                                      // the board is already on the screen

            long start = System.nanoTime();
            engine.roll(game, dice(3));
            assertFalse(game.legalPieceIds().isEmpty(), "a legal move after the roll");
            engine.move(game, game.legalPieceIds().iterator().next());
            board.setSession(game);
            paint(board);
            return System.nanoTime() - start;
        }));
        check("3.3.2 roll + move " + level.name(), times, 1000);
    }

    // UT-RT-182  SRS 3.3.3: a question is shown within 2 seconds after its square is reached.
    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"MEDIUM", "HARD"})
    @Timeout(120)
    void aQuestionIsShownWithinTwoSeconds(Difficulty level) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        QuestionBank bank = new QuestionBank(new Random(1), LegacyQuestionFixture.read());
        long[] times = measure(RUNS, run -> onScreen(() -> {
            GameSession game = twoPlayers(level);
            Piece piece = arriveOn(game, "question");
            JFrame owner = new JFrame();
            try {
                long start = System.nanoTime();
                long shown = whenShown(() -> {
                    var presentation = bank.nextForPlay(engine.questionLandingDifficulty(game, piece.id()));
                    var pending = engine.beginQuestion(game, piece.id(), presentation.displayed());
                    QuestionDialog.askRecorded(owner, pending.question(), -1);
                });
                return shown - start;
            } finally {
                owner.dispose();
            }
        }));
        check("3.3.3 question " + level.name(), times, 2000);
    }

    // UT-RT-183  SRS 3.3.3: a surprise is applied and its outcome shown within 2 seconds.
    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"MEDIUM", "HARD"})
    @Timeout(120)
    void aSurpriseIsAppliedAndShownWithinTwoSeconds(Difficulty level) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        // one run for each outcome that needs no choice from the player
        List<SurpriseOutcome> outcomes = List.of(DIRECT_FINISH, RETURN_TO_CASTLE, BACKWARD_THREE, LOSE_NEXT_TURN, ULTRABOOST);
        long[] times = measure(outcomes.size(), run -> onScreen(() -> {
            GameSession game = twoPlayers(level);
            Piece piece = arriveOn(game, "surprise");
            JFrame owner = new JFrame();
            try {
                long start = System.nanoTime();
                long shown = whenShown(() -> {
                    var feedback = engine.applySurprise(game, piece.id(), outcomes.get(run), dice(3));
                    UiKit.notice(owner, "SURPRISE EFFECT", "✦  SURPRISE SQUARE  ✦", feedback.message(),
                            "APPLY SURPRISE EFFECT  →");
                });
                return shown - start;
            } finally {
                owner.dispose();
            }
        }));
        check("3.3.3 surprise " + level.name(), times, 2000);
    }

    // UT-RT-184  SRS 3.3.4: a completed game is saved within 3 seconds.
    @Test
    @Timeout(120)
    void aCompletedGameIsSavedWithinThreeSeconds() throws Exception {
        HistoryRepository history = new HistoryRepository(folder.resolve("history.csv"));
        long[] times = measure(RUNS, run -> {
            GameSession game = twoPlayers(Difficulty.HARD);
            for (Piece piece : game.findPlayer(RED).pieces()) engine.finishPieceDirectly(game, piece);
            assertEquals(GameSession.Phase.FINISHED, game.phase());
            long start = System.nanoTime();
            history.save(game);
            return System.nanoTime() - start;
        });
        assertEquals(RUNS + 1, history.readEntries().size(), "every completed game was saved");
        check("3.3.4 save history", times, 3000);
    }

    private interface Run { long nanos(int run) throws Exception; }

    /** One warm-up run, then {@code runs} measured runs; the times in milliseconds. */
    private static long[] measure(int runs, Run run) throws Exception {
        run.nanos(0);
        long[] millis = new long[runs];
        for (int i = 0; i < runs; i++) millis[i] = Math.round(run.nanos(i) / 1_000_000.0);
        return millis;
    }

    /** Prints the times for the Scrum notes and checks the slowest run against the SRS limit. */
    private static void check(String name, long[] millis, long limitMillis) {
        long worst = Arrays.stream(millis).max().orElseThrow();
        System.out.printf("SRS %-26s worst %5d ms  (limit %d ms)  runs %s%n", name, worst, limitMillis,
                Arrays.toString(millis));
        assertTrue(worst <= limitMillis, name + ": slowest run " + worst + " ms is over " + limitMillis + " ms");
    }

    private interface Screen { long nanos() throws Exception; }

    /** Runs the step on the Swing thread, as the game does. */
    private static long onScreen(Screen step) throws Exception {
        long[] result = new long[1];
        List<Throwable> failure = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result[0] = step.nanos();
            } catch (Throwable problem) {
                failure.add(problem);
            }
        });
        if (!failure.isEmpty()) throw new AssertionError(failure.get(0));
        return result[0];
    }

    private interface Show { void run() throws Exception; }

    /** The moment the window opened by {@code show} is on the screen; the window is closed right after. */
    private static long whenShown(Show show) throws Exception {
        long[] opened = new long[1];
        AWTEventListener listener = event -> {
            if (event.getID() == WindowEvent.WINDOW_OPENED && event.getSource() instanceof JDialog dialog) {
                opened[0] = System.nanoTime();
                SwingUtilities.invokeLater(dialog::dispose);
            }
        };
        Toolkit.getDefaultToolkit().addAWTEventListener(listener, AWTEvent.WINDOW_EVENT_MASK);
        try {
            show.run();
        } finally {
            Toolkit.getDefaultToolkit().removeAWTEventListener(listener);
        }
        assertTrue(opened[0] > 0, "the window was shown");
        return opened[0];
    }

    private GameSession twoPlayers(Difficulty level) {
        return engine.start(level, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
    }

    /** Red's first hero arrives on the first square of this kind on its route, as after an ordinary move. */
    private Piece arriveOn(GameSession game, String symbol) {
        Piece piece = game.findPiece("red-0");
        List<String> route = piece.route(game.board());
        for (int index = 1; index < route.size(); index++) {
            if (!symbol.equals(game.board().cell(route.get(index)).symbol())) continue;
            piece.place(game.board(), index - 1);
            engine.shiftPiece(game, piece, 1);
            game.recordArrival(piece, index - 1);
            return piece;
        }
        throw new AssertionError("No " + symbol + " square on Red's route");
    }

    private static void paint(BoardPanel board) {
        BufferedImage image = new BufferedImage(BOARD_SIZE, BOARD_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        board.paint(g);
        g.dispose();
    }

    /** The regular die shows {@code regular}; a Boost or UltraBoost die shows 2, so the multiplier is 1. */
    private static Random dice(int regular) {
        return new Random() {
            private boolean first = true;
            @Override public int nextInt(int bound) {
                int value = first ? regular - 1 : 1;
                first = false;
                return value;
            }
        };
    }
}
