package model;

import controller.GameController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import view.GameFrame;
import view.Messages;
import view.SetupDialog;
import view.Theme;

import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JRadioButton;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.text.JTextComponent;
import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.AWTEventListener;
import java.awt.event.ActionEvent;
import java.awt.event.HierarchyEvent;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Checkpoints stored by the running application (T-1). Every match runs through the production {@link GameController}:
 * human actions use its public roll, selectPiece, pass and timeOut, AI actions use its scheduled AI callback, pause uses
 * the frame's pause, and every dialog is answered the way a player would. So the stored row is the one
 * {@code GameController.storeCheckpoint} writes, with the turn clock, the question rotation and the player controls,
 * and not what {@code GameSession.checkpoint} returns on its own (that model-level serialization is covered by
 * {@link TurnInsideAnEffectTest}).
 *
 * <p>After every action the single {@code match_checkpoints} row is read back with a separate read-only connection and
 * checked three ways: integrity (one row, stable UUID, revision order, digest = SHA-256(board || state), the board BLOB
 * decoded by this test and compared cell by cell); fidelity (every stored key and value against a model this test
 * builds itself from getters and fields, never from {@code GameSession.checkpoint}, with no missing and no extra key);
 * and semantics (values worked out in advance from the rules: seat, turn, phase, counters, effect stack, suspended
 * turns, skips, pieces, ranking, pending choices). Inputs that belong to somebody else are tried at every step and must
 * change neither the match nor the stored revision.
 */
class ControllerCheckpointTest {
    static final GameEngine ENGINE = new GameEngine(new BoardRepository());
    static final List<PlayerColor> COLORS = List.of(PlayerColor.values());
    static final long AI_SEED = 977;
    // SurpriseOutcome.draw reads nextInt(100): 0-9, 10-19, 20-29, 30-59, 60-89, 90-99.
    static final int DRAW_DIRECT_FINISH = 5, DRAW_OPPONENT_BACKWARD = 15, DRAW_LOSE_NEXT_TURN = 75, DRAW_ULTRABOOST = 95;
    static final AiLevel H = AiLevel.HUMAN, E = AiLevel.EASY, MD = AiLevel.MEDIUM, HD = AiLevel.HARD;

    record Real(Difficulty board, List<PlayerColor> colors, List<AiLevel> controls, int[] firstDraws, int starter) {
        @Override public String toString() { return board + " " + colors + " " + controls; }
    }

    /** Every board, 2-4 players, every colour, Human and every AI level. firstDraws are the first-player dice. */
    static Stream<Real> realStarts() {
        return Stream.of(
                new Real(Difficulty.EASY, List.of(PlayerColor.RED, PlayerColor.BLUE), List.of(H, E), new int[]{2, 4}, 1),
                new Real(Difficulty.MEDIUM, List.of(PlayerColor.RED, PlayerColor.YELLOW, PlayerColor.BLUE),
                        List.of(E, HD, H), new int[]{1, 2, 5}, 2),
                new Real(Difficulty.HARD, COLORS, List.of(E, HD, MD, H), new int[]{1, 0, 2, 5}, 3));
    }

    // UT-CK-01
    /**
     * Real start through the setup configuration and the first-player dialog, then one round of rolls without a move,
     * a castle exit with a six, the earned extra roll, pause and resume, recovery from the automatic backup and from a
     * corrupt database, one more action on the same row, and leaving: the row is deleted.
     */
    @ParameterizedTest
    @MethodSource("realStarts")
    void aRealMatchStoresEveryFieldAfterEveryActionAndLeavingDeletesTheRow(Real r, @TempDir Path home) throws Exception {
        String saved = System.getProperty("user.home");
        try {
            edt(frame -> {
                var names = r.colors().stream().map(PlayerColor::label).toList();
                var config = new SetupDialog.Config(r.board(), names, r.colors(), r.controls());
                Match m = Match.real(home, frame, config, r.firstDraws());
                try {
                    int n = r.colors().size(), s = r.starter();
                    var seats = new ArrayList<PlayerColor>();
                    for (int i = 0; i < n; i++) seats.add(r.colors().get((s + i) % n));
                    m.seated = List.copyOf(seats);       // seats are stored in play order, the winner first
                    var x = m.x().k("current", 0).cur(r.colors().get(s)).k("turn", 1).k("phase", "ROLL")
                            .k("dice", "").k("sixes", 0).k("extra", 0).k("ultra", false).k("surpriseRoll", false)
                            .k("effects", "[]").k("skips", "[]").k("legal", "[]").k("ranking", "[]")
                            .k("pausedAt", "").k("pausedMillis", 0).k("delegated", "{}").k("format", 1);
                    for (int i = 0; i < n; i++) {
                        int setup = (s + i) % n;
                        x.k("seat." + i + ".name", names.get(setup)).k("seat." + i + ".color", r.colors().get(setup))
                                .k("seat." + i + ".control", r.controls().get(setup));
                        for (int p = 0; p < 4; p++) x.piece(id(r.colors().get(setup), p), Piece.State.CASTLE, -1);
                    }
                    for (var level : Difficulty.values()) {
                        x.k("remaining." + level.name() + ".count",
                                m.servedBank.stream().filter(q -> q.difficulty() == level).count());
                    }
                    m.check("start", x.first());
                    m.verifyRotation(m.servedBank);
                    m.verifyAutoSnapshotHoldsFirstRevision();

                    var order = clockwise(r.colors(), r.colors().get(s));
                    int turn = 1;
                    for (var who : order) {                  // no legal move: pass, clockwise to the next colour
                        m.rollOrAi(who, rollDraws(r.board(), 3, 1));
                        m.check(who + " rolled 3", m.x().cur(who).k("phase", "SELECT_PIECE").k("legal", "[]")
                                .k("sixes", 0).k("extra", 0).k("turn", turn).k("dice", dice(r.board(), 3, 1, false)));
                        m.passOrAi(who);
                        turn++;
                        m.check(who + " passed", m.x().cur(next(r.colors(), who)).k("phase", "ROLL").k("dice", "")
                                .k("legal", "[]").k("turn", turn));
                    }
                    var first = order.get(0);
                    m.rollOrAi(first, rollDraws(r.board(), 6, 1));
                    m.check(first + " rolled 6", m.x().cur(first).k("phase", "SELECT_PIECE").k("sixes", 1).k("extra", 1)
                            .legalSet(id(first, 0), id(first, 1), id(first, 2), id(first, 3)).k("turn", turn));
                    String exited = m.selectOrAi(first, id(first, 0));
                    m.check(first + " left the castle", m.x().cur(first).k("phase", "ROLL").k("sixes", 1).k("extra", 0)
                            .k("dice", "").k("turn", turn).piece(exited, Piece.State.TRACK, 0).castleExcept(first, exited));
                    int[] plain = m.plainMove(first, 0);
                    m.rollOrAi(first, rollDraws(r.board(), plain[0], plain[1]));
                    m.check(first + " extra roll", m.x().cur(first).k("phase", "SELECT_PIECE").k("sixes", 0)
                            .k("extra", 0).k("legal", "[" + exited + "]").k("turn", turn));
                    m.selectOrAi(first, exited);
                    turn++;
                    m.check(first + " moved", m.x().cur(next(r.colors(), first)).k("phase", "ROLL").k("turn", turn)
                            .piece(exited, Piece.State.TRACK, plain[0] * plain[2]));

                    m.pauseResume();
                    m.recoverFromAutomaticSnapshot();
                    m.recoverFromCorruption();
                    m.rollOrAi(m.currentColor(), rollDraws(r.board(), 2, 1));
                    m.check("after recovery", m.x().k("phase", "SELECT_PIECE").k("turn", turn));
                    m.leaveToMenu();
                } finally {
                    m.close();
                }
            });
        } finally {
            System.setProperty("user.home", saved);
        }
    }

    // UT-CK-02
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aThirdSixCancelsTheRollAndEndsTheTurn(boolean ai, @TempDir Path d) throws Exception {
        var who = ai ? PlayerColor.GREEN : PlayerColor.RED;
        var board = ai ? Difficulty.HARD : Difficulty.EASY;
        var seated = ai ? List.of(PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE)
                : List.of(PlayerColor.RED, PlayerColor.BLUE);
        var controls = ai ? List.of(MD, H, H) : List.of(H, HD);
        staged(d, board, seated, controls, m -> m.game.currentPlayer(0), m -> {
            m.rollOrAi(who, rollDraws(board, 6, 1));
            m.check("six 1", m.x().cur(who).k("sixes", 1).k("extra", 1).k("phase", "SELECT_PIECE"));
            String a = m.selectOrAi(who, id(who, 0));
            m.check("exit", m.x().cur(who).k("sixes", 1).k("extra", 0).k("phase", "ROLL").piece(a, Piece.State.TRACK, 0));
            m.rollOrAi(who, rollDraws(board, 6, 1));
            m.check("six 2", m.x().cur(who).k("sixes", 2).k("extra", 1).k("phase", "SELECT_PIECE"));
            m.selectOrAi(who, a);
            m.check("second move", m.x().cur(who).k("sixes", 2).k("extra", 0).k("phase", "ROLL").k("turn", 1));
            String pieces = m.piecesOf(who);
            m.rollOrAi(who, rollDraws(board, 6, 1));
            m.check("third six", m.x().cur(next(m.seated, who)).k("sixes", 0).k("extra", 0).k("phase", "ROLL")
                    .k("turn", 2).k("dice", "").k("legal", "[]"));
            assertEquals(pieces, m.piecesOf(who), "The cancelled third six moved a piece");
        });
    }

    // UT-CK-03
    @Test void anUltraBoostWithAPendingExtraRollIsStoredAndUsedInOrder(@TempDir Path d) throws Exception {
        staged(d, Difficulty.HARD, List.of(PlayerColor.RED, PlayerColor.YELLOW), List.of(H, E), m -> {
            m.mark(PlayerColor.RED, 8, "surprise");
            m.piece(PlayerColor.RED, 0).place(m.game.board(), 2);
            m.game.currentPlayer(0);
        }, m -> {
            m.roll(rollDraws(Difficulty.HARD, 6, 1));
            m.select("red-0", DRAW_ULTRABOOST);
            m.check("ultra earned with a six", m.x().cur(PlayerColor.RED).k("ultra", true).k("extra", 1).k("sixes", 1)
                    .k("phase", "ROLL").k("surpriseRoll", false).k("effects", "[]").piece("red-0", Piece.State.TRACK, 8));
            m.roll(1, 2);                                    // UltraBoost dice: regular 2, special 3 -> x2 = 4
            m.check("ultra roll", m.x().cur(PlayerColor.RED).k("ultra", false).k("surpriseRoll", true).k("sixes", 1)
                    .k("extra", 1).k("phase", "SELECT_PIECE").legalSet("red-0")
                    .k("dice", "DiceRoll[regular=2, special=3, multiplier=2, movement=4, ultraBoost=true]"));
            m.select("red-0");
            m.check("extra roll after ultra", m.x().cur(PlayerColor.RED).k("phase", "ROLL").k("extra", 0).k("sixes", 1)
                    .k("surpriseRoll", false).k("turn", 1).piece("red-0", Piece.State.TRACK, 12));
            m.roll(rollDraws(Difficulty.HARD, 1, 1));
            m.select("red-0");
            m.check("turn over", m.x().cur(PlayerColor.YELLOW).k("turn", 2).k("sixes", 0).piece("red-0", Piece.State.TRACK, 13));
        });
    }

    // UT-CK-04
    @Test void aLoseNextTurnPenaltyIsStoredUntilItIsConsumed(@TempDir Path d) throws Exception {
        staged(d, Difficulty.MEDIUM, List.of(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.BLUE), List.of(H, E, H), m -> {
            m.mark(PlayerColor.RED, 5, "surprise");
            m.piece(PlayerColor.RED, 0).place(m.game.board(), 2);
            m.game.currentPlayer(0);
        }, m -> {
            m.roll(rollDraws(Difficulty.MEDIUM, 3, 1));
            m.select("red-0", DRAW_LOSE_NEXT_TURN);
            m.check("penalty stored", m.x().k("skips", "[RED]").cur(PlayerColor.GREEN).k("turn", 2));
            m.rollOrAi(PlayerColor.GREEN, rollDraws(Difficulty.MEDIUM, 3, 1));
            m.passOrAi(PlayerColor.GREEN);
            m.check("green passed", m.x().cur(PlayerColor.BLUE).k("turn", 3).k("skips", "[RED]"));
            m.roll(rollDraws(Difficulty.MEDIUM, 3, 1));
            m.pass();
            m.check("red's turn forfeited", m.x().cur(PlayerColor.GREEN).k("turn", 4).k("skips", "[]"));
        });
    }

    // UT-CK-05
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aPendingOpponentBackwardChoiceIsStoredForItsOwnerAndSurvivesBackupAndRestore(boolean ai, @TempDir Path d)
            throws Exception {
        staged(d, Difficulty.MEDIUM, List.of(PlayerColor.RED, PlayerColor.BLUE), ai ? List.of(HD, H) : List.of(H, E), m -> {
            m.mark(PlayerColor.RED, 5, "surprise");
            m.piece(PlayerColor.RED, 0).place(m.game.board(), 2);
            m.piece(PlayerColor.BLUE, 0).place(m.game.board(), 13);
            m.game.currentPlayer(0);
        }, m -> {
            m.rollOrAi(PlayerColor.RED, rollDraws(Difficulty.MEDIUM, 3, 1));
            m.selectOrAi(PlayerColor.RED, "red-0", DRAW_OPPONENT_BACKWARD, 4);
            m.check("choice pending", m.x().cur(PlayerColor.RED).k("opponent.trigger", "red-0").k("opponent.die", 5)
                    .k("opponent.targets", "[blue-0]").k("opponent.square", m.square(PlayerColor.RED, 5))
                    .k("effects", "[]").k("turn", 1).piece("red-0", Piece.State.TRACK, 5));
            m.recoverManual("pending opponent choice");
            m.targetOrAi(PlayerColor.RED, "blue-0");
            m.check("choice applied", m.x().cur(PlayerColor.BLUE).k("turn", 2).k("effects", "[]")
                    .absent("opponent.trigger").piece("blue-0", Piece.State.TRACK, 10));
        });
    }

    // UT-CK-06
    /**
     * A's Opponent Backward sends B's piece onto an UltraBoost: B owns a temporary effect inside A's suspended turn.
     * B's surprise six and two normal sixes count, the third six ends the effect, A's suspended turn resumes and play
     * passes clockwise from A, not from B.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aThirdSixInsideATemporaryEffectResumesTheSuspendedTurn(boolean aiVictim, @TempDir Path d) throws Exception {
        staged(d, Difficulty.MEDIUM, List.of(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.BLUE),
                aiVictim ? List.of(H, MD, E) : List.of(HD, H, E), m -> {
                    m.mark(PlayerColor.RED, 5, "surprise");
                    m.mark(PlayerColor.GREEN, 10, "surprise");
                    m.piece(PlayerColor.RED, 0).place(m.game.board(), 2);
                    m.piece(PlayerColor.GREEN, 0).place(m.game.board(), 13);
                    // the other green pieces deep in the home lane: every 6 overshoots, so green-0 is the only
                    // legal piece for a Human and for an AI alike
                    int last = m.game.board().path(PlayerColor.GREEN).size() - 1;
                    for (int p = 1; p <= 3; p++) m.piece(PlayerColor.GREEN, p).place(m.game.board(), last - 4 + p);
                    m.game.currentPlayer(0);
                    m.requirePlain(PlayerColor.GREEN, 16, 22, 28);
                }, m -> {
                    m.rollOrAi(PlayerColor.RED, rollDraws(Difficulty.MEDIUM, 3, 1));
                    m.selectOrAi(PlayerColor.RED, "red-0", DRAW_OPPONENT_BACKWARD, 4);
                    m.targetOrAi(PlayerColor.RED, "green-0", DRAW_ULTRABOOST);
                    m.check("B owns the effect", m.x().cur(PlayerColor.GREEN).k("effects", "[1]").k("ultra", true)
                            .k("sixes", 0).k("extra", 0).suspended(0, 0, 1, 0, 0, false)
                            .piece("green-0", Piece.State.TRACK, 10));
                    m.rollOrAi(PlayerColor.GREEN, 5, 1);              // UltraBoost: regular 6, special 2 -> x1
                    m.check("surprise six", m.x().k("surpriseRoll", true).k("sixes", 0).k("extra", 1).k("effects", "[1]"));
                    m.selectOrAi(PlayerColor.GREEN, "green-0");
                    m.check("16", m.x().cur(PlayerColor.GREEN).k("phase", "ROLL").k("extra", 0).k("sixes", 0)
                            .k("effects", "[1]").piece("green-0", Piece.State.TRACK, 16));
                    m.rollOrAi(PlayerColor.GREEN, rollDraws(Difficulty.MEDIUM, 6, 1));
                    m.check("six 1 in effect", m.x().k("sixes", 1).k("extra", 1).k("effects", "[1]"));
                    m.selectOrAi(PlayerColor.GREEN, "green-0");
                    m.rollOrAi(PlayerColor.GREEN, rollDraws(Difficulty.MEDIUM, 6, 1));
                    m.check("six 2 in effect", m.x().k("sixes", 2).k("extra", 1).k("effects", "[1]")
                            .piece("green-0", Piece.State.TRACK, 22));
                    m.selectOrAi(PlayerColor.GREEN, "green-0");
                    m.rollOrAi(PlayerColor.GREEN, rollDraws(Difficulty.MEDIUM, 6, 1));
                    m.check("third six ends the effect", m.x().cur(PlayerColor.GREEN).k("effects", "[]")
                            .absent("suspended.0").k("turn", 2).k("sixes", 0).k("extra", 0).k("phase", "ROLL")
                            .piece("green-0", Piece.State.TRACK, 28).piece("red-0", Piece.State.TRACK, 5));
                });
    }

    // UT-CK-07
    @Test void aHumanTimeoutIsStoredAndTheTimerCannotActForAnAi(@TempDir Path d) throws Exception {
        staged(d, Difficulty.EASY, List.of(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW), List.of(H, HD, H),
                m -> m.game.currentPlayer(0), m -> {
                    m.timeOut();
                    m.check("human timed out", m.x().cur(PlayerColor.GREEN).k("turn", 2).k("phase", "ROLL"));
                    m.refused("timer for AI", () -> m.controller.timeOut());
                    m.ai(rollDraws(Difficulty.EASY, 3, 1));
                    m.passOrAi(PlayerColor.GREEN);
                    m.check("ai passed", m.x().cur(PlayerColor.YELLOW).k("turn", 3));
                });
    }

    // UT-CK-08
    @Test void aPauseIsStoredWithItsDurationAndStopsTheAi(@TempDir Path d) throws Exception {
        staged(d, Difficulty.HARD, List.of(PlayerColor.RED, PlayerColor.GREEN), List.of(HD, H),
                m -> m.game.currentPlayer(0), m -> {
                    m.ai(rollDraws(Difficulty.HARD, 2, 1));
                    m.check("ai rolled", m.x().cur(PlayerColor.RED).k("phase", "SELECT_PIECE"));
                    m.frame.setPaused(true);
                    m.check("paused", m.x().k("pausedAt", m.pausedAt()));
                    assertFalse(m.last.fields().getProperty("pausedAt").isEmpty(), "The pause instant was not stored");
                    m.refused("AI callback while paused", m::aiCallback);
                    m.refused("timer while paused", () -> m.controller.timeOut());
                    Thread.sleep(1100);
                    m.frame.setPaused(false);
                    m.check("resumed", m.x().k("pausedAt", "").k("pausedMillis", m.pausedMillis()));
                    assertTrue(m.pausedMillis() >= 1000, "pause shorter than slept: " + m.pausedMillis());
                    m.passOrAi(PlayerColor.RED);
                    m.check("after pause", m.x().cur(PlayerColor.GREEN).k("turn", 2));
                });
    }

    // UT-CK-09 (T-2: application level)
    /**
     * The application stores checkpoints between actions. While its question dialog is open nothing is stored, so a
     * checkpoint persisted through the application never holds an open question or a chosen answer, whoever owns it.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void anOpenQuestionIsNeverInAStoredCheckpoint(boolean ai, @TempDir Path d) throws Exception {
        var owner = ai ? HD : H;
        staged(d, Difficulty.MEDIUM, List.of(PlayerColor.GREEN, PlayerColor.YELLOW), List.of(owner, E), m -> {
            m.mark(PlayerColor.GREEN, 5, "question");
            m.piece(PlayerColor.GREEN, 0).place(m.game.board(), 2);
            m.game.currentPlayer(0);
        }, m -> {
            m.rollOrAi(PlayerColor.GREEN, rollDraws(Difficulty.MEDIUM, 3, 1));
            m.check("rolled onto the question", m.x().cur(PlayerColor.GREEN).k("phase", "SELECT_PIECE").legalSet("green-0"));
            var before = m.last;
            m.selectOrAi(PlayerColor.GREEN, "green-0");
            assertEquals(1, m.questionRows.size(), "The question dialog was not shown exactly once");
            var during = m.questionRows.get(0);
            assertEquals(before.revision(), during.revision(), "A checkpoint was stored while the question was open");
            assertArrayEquals(before.state(), during.state(), "The stored state changed while the question was open");
            assertNull(during.fields().getProperty("question"), "An open question is in the stored checkpoint");
            assertNull(during.fields().getProperty("selected"), "A chosen answer is in the stored checkpoint");
            assertEquals("2", during.fields().getProperty("green-0.position"), "piece before the question");
            boolean correct = m.game.events().stream().anyMatch(e -> e.contains("answered correctly"));
            m.check("answered", m.x().cur(PlayerColor.YELLOW).k("turn", 2).absent("question").absent("selected")
                    .piece("green-0", Piece.State.TRACK, correct ? 6 : 4));
        });
    }

    // UT-CK-10
    /** A (red) sends B's (green) last piece onto a surprise; Direct Finish ranks B and ends the match. */
    @Test void aMatchFinishedDuringAnotherPlayersEffectDeletesTheRowAndHistoryAndReplayAgree(@TempDir Path d)
            throws Exception {
        var seated = List.of(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW);
        staged(d, Difficulty.HARD, seated, List.of(H, HD, E), m -> {
            m.finishAllBut(PlayerColor.YELLOW, 4, 0);
            m.finishAllBut(PlayerColor.GREEN, 3, 13);
            m.mark(PlayerColor.RED, 5, "surprise");
            m.mark(PlayerColor.GREEN, 10, "surprise");
            m.piece(PlayerColor.RED, 0).place(m.game.board(), 2);
            m.game.currentPlayer(0);
        }, m -> {
            m.rollOrAi(PlayerColor.RED, rollDraws(Difficulty.HARD, 3, 1));
            m.selectOrAi(PlayerColor.RED, "red-0", DRAW_OPPONENT_BACKWARD, 4);
            m.check("pending choice", m.x().k("opponent.targets", "[green-3]").k("ranking", "[YELLOW]"));
            m.targetOrAi(PlayerColor.RED, "green-3", DRAW_DIRECT_FINISH);
            var ranking = List.of(PlayerColor.YELLOW, PlayerColor.GREEN, PlayerColor.RED);
            assertEquals(ranking, m.game.ranking(), "final ranking");
            m.finished(ranking);
            m.rebuildAfterDatabaseLoss();
        });
    }

    // UT-CK-11
    @Test void aNewMatchDeletesTheRowOfTheAbandonedOneAndLateCallbacksDoNotRecreateIt(@TempDir Path d)
            throws Exception {
        staged(d, Difficulty.EASY, List.of(PlayerColor.RED, PlayerColor.YELLOW), List.of(H, MD),
                m -> m.game.currentPlayer(0), m -> {
                    m.roll(rollDraws(Difficulty.EASY, 2, 1));
                    m.pass();
                    m.check("before new game", m.x().cur(PlayerColor.YELLOW));
                    m.leaving = true;
                    m.controller.newGame();                             // confirm leave, setup page
                    m.leaving = false;
                    m.checkDialogs();
                    drain();
                    assertEquals(0L, m.count("match_checkpoints"), "The abandoned match kept its checkpoint");
                    m.aiCallback();
                    m.controller.timeOut();
                    m.controller.roll();
                    drain();
                    assertEquals(0L, m.count("match_checkpoints"), "A late callback recreated the checkpoint");
                    assertNull(field(m.controller, "session"), "A late callback revived the match");
                    assertFalse(Files.exists(m.dir.resolve("history.csv")), "An abandoned match was saved to history");
                });
    }

    // UT-CK-12 (INT-P2-01 at application level)
    /**
     * The desktop's backups keep working when a stored checkpoint is damaged: at startup (a row left by an earlier
     * match that was never closed) and during play (the running match's own row). The damaged row is quarantined, the
     * running match keeps exactly its own row, the next save continues its revisions, and the player is told once.
     */
    @Test void aDamagedCheckpointIsQuarantinedByTheDesktopBackupWhileTheMatchContinues(@TempDir Path d)
            throws Exception {
        database.ProfileSync.notices(stale -> { });         // a notice left by an earlier test is not ours
        database.ProfileSync.notices(null);
        var notices = Collections.synchronizedList(new ArrayList<String>());
        try {
            staged(d, Difficulty.MEDIUM, List.of(PlayerColor.RED, PlayerColor.GREEN), List.of(H, E), m -> {
                m.game.currentPlayer(0);
                m.startBackupsAfterStart = true;
                m.beforeBackups = m::leaveDamagedCheckpointOfAnEarlierMatch;
            }, m -> {
                database.ProfileSync.notices(notices::add);     // as Main registers once its window exists
                assertEquals(1, notices.size(), "The quarantine at startup was not reported");
                assertEquals(1, m.quarantines().size());
                assertEquals(0L, m.count("match_checkpoints"), "The damaged row of the earlier match is still stored");

                m.roll(rollDraws(Difficulty.MEDIUM, 3, 1));
                m.check("first save", m.x().cur(PlayerColor.RED).k("phase", "SELECT_PIECE"));
                drain();
                m.sameRow("backup after the first save", m.last, m.rowIn(m.newestGeneration()));

                m.damageStoredRow();                            // the running match's own row, during play
                database.ProfileSync.snapshot(m.db());          // any profile change queues the desktop backup
                drain();
                assertEquals(2, m.quarantines().size(), "The running match's damaged row was not quarantined");
                assertEquals(2, notices.size(), "The second quarantine was not reported");
                assertEquals(0L, m.count("match_checkpoints"));

                m.pass();                                       // the next save writes the row again
                m.check("next save after the quarantine", m.x().cur(PlayerColor.GREEN).k("turn", 2).k("phase", "ROLL"));
                database.DatabaseBackup.rotate(m.db());
                m.sameRow("backup after the quarantine", m.last, m.rowIn(m.newestGeneration()));
                assertEquals(2, m.quarantines().size(), "An intact row was quarantined");
                assertEquals(2, notices.size());
            });
        } finally {
            database.ProfileSync.notices(null);
        }
    }

    // =========================================================================================== driver

    interface FrameBody { void run(GameFrame frame) throws Throwable; }
    interface Stage { void apply(Match m) throws Exception; }
    interface Play { void run(Match m) throws Exception; }
    interface Act { void run() throws Exception; }

    static void edt(FrameBody body) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Drives the production GameController and its Swing dialogs");
        var failure = new AtomicReference<Throwable>();
        var opened = new AtomicReference<GameFrame>();
        SwingUtilities.invokeAndWait(() -> {
            AWTEventListener quiet = event -> {
                if (event instanceof HierarchyEvent change && change.getChanged() instanceof Window window) {
                    if ((change.getChangeFlags() & HierarchyEvent.DISPLAYABILITY_CHANGED) != 0 && window.isDisplayable()) {
                        window.setAutoRequestFocus(false);
                        window.setFocusableWindowState(false);
                    }
                    if ((change.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && window.isShowing()) {
                        window.setLocation(-12000, -12000);     // off screen: never covers the desktop
                    }
                }
            };
            Toolkit.getDefaultToolkit().addAWTEventListener(quiet, AWTEvent.HIERARCHY_EVENT_MASK);
            Theme.install();
            var frame = new GameFrame();
            opened.set(frame);
            try {
                body.run(frame);
            } catch (Throwable error) {
                failure.set(error);
            } finally {
                frame.showMainMenu();
                frame.dispose();
                Toolkit.getDefaultToolkit().removeAWTEventListener(quiet);
            }
        });
        awaitSavedPlayers(opened.get());
        if (failure.get() instanceof Error error) throw error;
        if (failure.get() instanceof Exception error) throw error;
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    /**
     * A setup page reads the saved players in the background and enables its button afterwards. Windows cannot delete
     * the profile of the test while that is going on.
     */
    private static void awaitSavedPlayers(GameFrame frame) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        var reading = new AtomicReference<Boolean>();
        while (true) {
            SwingUtilities.invokeAndWait(() -> reading.set(waitsForPlayers(frame)));
            if (!reading.get()) return;
            assertTrue(System.nanoTime() < end, "The setup page did not finish reading the saved players");
            Thread.sleep(10);
        }
    }

    private static boolean waitsForPlayers(Container container) {
        for (Component part : container.getComponents()) {
            if (part instanceof JButton button && !button.isEnabled()
                    && button.getText().startsWith("PROCEED TO FIRST PLAYER ROLL")) return true;
            if (part instanceof Container inside && waitsForPlayers(inside)) return true;
        }
        return false;
    }

    static void staged(Path dir, Difficulty board, List<PlayerColor> seated, List<AiLevel> controls, Stage stage,
                       Play play) throws Exception {
        edt(frame -> {
            Match m = Match.staged(dir, frame, board, seated, controls, stage);
            try {
                play.run(m);
                m.checkDialogs();
            } finally {
                m.close();
            }
        });
    }

    /** One match driven through the production controller, and this test's independent reading of its storage. */
    static final class Match {
        Path dir;
        final GameFrame frame;
        GameController controller;
        GameSession game;
        List<PlayerColor> seated;
        final Map<PlayerColor, AiLevel> controls = new EnumMap<>(PlayerColor.class);
        final Hybrid dice = new Hybrid(4242);
        Timer aiDelay;
        final Timer pump = new Timer(10, event -> pump());
        Row last;
        String matchId;
        final List<String> notices = new ArrayList<>();
        final List<Row> questionRows = new ArrayList<>();
        final Map<JDialog, Long> opened = new IdentityHashMap<>();
        final Set<JDialog> handled = Collections.newSetFromMap(new IdentityHashMap<>());
        AssertionError dialogFailure;
        boolean leaving, startBackupsAfterStart;
        Act beforeBackups;
        List<Question> servedBank = List.of();
        final Map<String, Board.Cell> cells = new HashMap<>();
        final List<String> pendingMarks = new ArrayList<>();
        List<Path> baselineGenerations = List.of();
        Board base;
        HistoryRepository.Entry entry;
        final long createdNanos = System.nanoTime();

        private Match(GameFrame frame) { this.frame = frame; }

        /** A match staged on a board with chosen special squares and pieces, then handed to the controller. */
        static Match staged(Path dir, GameFrame frame, Difficulty board, List<PlayerColor> seated,
                            List<AiLevel> controls, Stage stage) throws Exception {
            Match m = new Match(frame);
            m.dir = dir;
            m.seated = List.copyOf(seated);
            for (int i = 0; i < seated.size(); i++) m.controls.put(seated.get(i), controls.get(i));
            m.base = ENGINE.start(board, List.of("Red", "Green", "Yellow", "Blue")).board();
            for (var cell : m.base.cells()) m.cells.put(cell.id(), special(cell) ? withSymbol(cell, "-", "") : cell);
            m.game = new GameSession(m.base.withCells(m.cells),
                    seated.stream().map(color -> new Player(color.label(), color)).toList());
            stage.apply(m);
            if (!m.pendingMarks.isEmpty()) {
                // rebuild the session on the marked board with the same staged pieces and counters
                var marked = m.base.withCells(m.cells);
                var staged = m.game;
                m.game = new GameSession(marked, seated.stream().map(color -> new Player(color.label(), color)).toList());
                for (var player : staged.players()) {
                    for (var piece : player.pieces()) {
                        var copy = m.game.findPiece(piece.id());
                        if (piece.state() != Piece.State.CASTLE) copy.place(marked, piece.pathIndex());
                    }
                }
                m.game.mutableRanking().addAll(staged.ranking());
                m.game.currentPlayer(staged.currentIndex());
                for (var color : seated) if (staged.hasSkippedTurn(color)) m.game.applyTurnLoss(color);
            }
            database.DatabaseManager.start(dir);
            new QuestionRepository(dir.resolve("questions.xlsx")).list();
            if (m.beforeBackups != null) m.beforeBackups.run();
            if (m.startBackupsAfterStart) {
                database.ProfileSync.startBackups(m.db());
                drain();
            }
            m.wire(new HistoryRepository(dir.resolve("history.csv")));
            set(m.controller, "session", m.game);
            @SuppressWarnings("unchecked")
            var roles = (Map<PlayerColor, AiLevel>) field(m.controller, "playerControls");
            set(m.controller, "recorder", new ReplayRecorder(m.game, roles));
            set(m.controller, "questions", new QuestionBank(new Random(1), List.of(
                    question(Difficulty.EASY), question(Difficulty.MEDIUM), question(Difficulty.HARD))));
            set(m.controller, "matchSaved", false);
            set(m.controller, "checkpoint", ((HistoryRepository) field(m.controller, "history")).checkpoint(m.game));
            assertNotNull(field(m.controller, "checkpoint"), "No checkpoint for the staged match");
            frame.setPlayerControls(roles);
            m.call("observeSession");
            frame.setOpponentSelectionIds(Set.of());
            frame.showGame();
            frame.render(m.game);
            m.dice.strict = true;
            return m;
        }

        /** The desktop start sequence of Main, then a match configured on the setup page. */
        static Match real(Path home, GameFrame frame, SetupDialog.Config config, int[] firstDraws) throws Exception {
            Match m = new Match(frame);
            System.setProperty("user.home", home.toString());
            m.dir = home.resolve(".cheetah-ludo");
            m.seated = config.colors();
            for (int i = 0; i < config.colors().size(); i++) m.controls.put(config.colors().get(i), config.controls().get(i));
            database.DatabaseManager.start(m.dir);
            new HistoryRepository().reconcile();
            var bank = new QuestionRepository();
            m.servedBank = bank.loadForPlay().questions();
            var db = database.DatabaseManager.forFile(bank.workbookPath());
            assertNotNull(db, "No profile database for the question bank");
            database.ProfileSync.startBackups(db);
            drain();
            m.baselineGenerations = m.generations();
            m.wire(new HistoryRepository());
            m.dice.load(firstDraws);
            m.dice.strict = false;                 // first-player dice scripted, then the board draws from the seed
            m.controller.startConfiguredGame(config);
            m.checkDialogs();
            assertTrue(m.dice.isEmpty(), "First-player dice left over");
            m.dice.strict = true;
            m.game = (GameSession) field(m.controller, "session");
            assertNotNull(m.game, "The configured match did not start");
            m.base = m.game.board();
            return m;
        }

        void wire(HistoryRepository history) throws Exception {
            controller = new GameController(frame, ENGINE, history, dice);
            frame.addNotify();
            aiDelay = (Timer) field(controller, "aiDelay");
            aiDelay.stop();
            aiDelay.setInitialDelay(Integer.MAX_VALUE);
            aiDelay.setDelay(Integer.MAX_VALUE);
            @SuppressWarnings("unchecked")
            var roles = (Map<PlayerColor, AiLevel>) field(controller, "playerControls");
            roles.clear();
            roles.putAll(controls);
            ((Random) field(controller, "aiRandom")).setSeed(AI_SEED);
            pump.start();
        }

        database.DatabaseManager db() { return database.DatabaseManager.forFile(dir.resolve("history.csv")); }

        // ------------------------------------------------------------------ staging helpers
        Piece piece(PlayerColor color, int number) { return game.findPlayer(color).pieces().get(number); }
        int end(PlayerColor color) { return game.board().path(color).size() - 1; }
        String square(PlayerColor color, int index) { return game.board().path(color).get(index); }

        void mark(PlayerColor color, int index, String symbol) {
            String sq = base.path(color).get(index);
            cells.put(sq, withSymbol(cells.get(sq), symbol, "question".equals(symbol) ? "green" : ""));
            pendingMarks.add(color + "@" + index + "=" + symbol);
        }

        /** Puts {@code count} pieces of a colour on its finish; the next one (if any) on {@code at}. */
        void finishAllBut(PlayerColor color, int count, int at) {
            int end = end(color);
            for (int k = 0; k < count; k++) piece(color, k).place(game.board(), end);
            if (count < 4 && at > 0) piece(color, count).place(game.board(), at);
            if (count == 4) game.mutableRanking().add(color);
        }

        void requirePlain(PlayerColor color, int... indices) {
            for (int index : indices) {
                String sq = base.path(color).get(index);
                assertTrue(!special(cells.get(sq)) && !base.isHome(color, sq),
                        "fixture square " + color + "@" + index + " is special or in the home lane");
            }
        }

        /** A non-six regular value and multiplier that move a piece at {@code from} onto a plain free square. */
        int[] plainMove(PlayerColor color, int from) {
            var board = game.board();
            boolean special = game.difficulty() != Difficulty.EASY;
            for (int regular = 1; regular <= 5; regular++) {
                for (int mult = 1; mult <= (special ? (game.difficulty() == Difficulty.MEDIUM ? 2 : 5) : 1); mult++) {
                    int to = from + regular * mult;
                    String sq = board.path(color).get(to);
                    boolean free = game.players().stream().flatMap(p -> p.pieces().stream())
                            .noneMatch(p -> p.state() != Piece.State.CASTLE && p.squareId(board).equals(sq));
                    if (plain(board.cell(sq)) && free) return new int[]{regular, mult, mult};
                }
            }
            throw new AssertionError("no plain move for " + color);
        }

        /** An earlier match that stored a checkpoint and was never closed, with one byte of its state changed. */
        void leaveDamagedCheckpointOfAnEarlierMatch() throws Exception {
            var earlier = ENGINE.start(Difficulty.HARD, List.of("Earlier A", "Earlier B"));
            var roles = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
            for (var p : earlier.players()) roles.put(p.color(), AiLevel.HUMAN);
            new database.ProfileData.Checkpoint(db(), earlier).save(earlier.checkpoint(roles, Map.of()));
            drain();
            damageStoredRow();
        }

        /** One byte of every stored state changes and the stored digest is kept. SQLite itself stays valid. */
        void damageStoredRow() throws Exception {
            try (var c = writer(); var s = c.createStatement()) {
                assertEquals(1, s.executeUpdate("UPDATE match_checkpoints SET state="
                        + "CAST(replace(CAST(state AS TEXT),'<entry','<entry ') AS BLOB)"));
            }
        }

        List<Path> quarantines() throws Exception {
            try (var files = Files.list(dir)) {
                return files.filter(f -> f.getFileName().toString().matches("cheetah-quarantine-.*[.]backup"))
                        .sorted().toList();
            }
        }

        // ------------------------------------------------------------------ actions
        PlayerColor currentColor() { return game.current().color(); }
        boolean ai(PlayerColor color) { return controls.get(color).automated(); }

        void roll(int... draws) throws Exception {
            assertFalse(ai(currentColor()), "roll() for an AI seat");
            refused("AI callback for a human roll", this::aiCallback);
            act(() -> controller.roll(), draws);
        }

        void select(String piece, int... draws) throws Exception {
            assertFalse(ai(currentColor()), "select() for an AI seat");
            refused("AI callback for a human move", this::aiCallback);
            act(() -> controller.selectPiece(piece), draws);
        }

        void pass() throws Exception {
            assertFalse(ai(currentColor()), "pass() for an AI seat");
            refused("AI callback for a human pass", this::aiCallback);
            act(() -> controller.pass());
        }

        void timeOut(int... draws) throws Exception {
            assertFalse(ai(currentColor()), "timeOut() for an AI seat");
            act(() -> controller.timeOut(), draws);
        }

        void ai(int... draws) throws Exception {
            assertTrue(ai(currentColor()), "ai() for a human seat");
            refused("human roll for an AI seat", () -> controller.roll());
            refused("human pass for an AI seat", () -> controller.pass());
            refused("timer for an AI seat", () -> controller.timeOut());
            if (!game.legalPieceIds().isEmpty()) {
                String any = game.legalPieceIds().iterator().next();
                refused("human click for an AI seat", () -> controller.selectPiece(any));
            }
            act(this::aiCallback, draws);
        }

        void rollOrAi(PlayerColor who, int... draws) throws Exception {
            assertEquals(who, currentColor(), "turn owner");
            if (ai(who)) ai(draws); else roll(draws);
        }

        void passOrAi(PlayerColor who) throws Exception {
            assertEquals(who, currentColor(), "turn owner");
            if (ai(who)) ai(); else pass();
        }

        /** Returns the piece that moved (an AI may pick another legal piece). */
        String selectOrAi(PlayerColor who, String piece, int... draws) throws Exception {
            assertEquals(who, currentColor(), "turn owner");
            var before = positions();
            if (ai(who)) ai(draws); else select(piece, draws);
            var after = positions();
            for (var e : before.entrySet()) {
                if (e.getKey().startsWith(who.name().toLowerCase() + "-") && !e.getValue().equals(after.get(e.getKey()))) {
                    return e.getKey();
                }
            }
            return piece;
        }

        void targetOrAi(PlayerColor who, String target, int... draws) throws Exception {
            assertEquals(who, currentColor(), "owner of the opponent choice");
            if (ai(who)) ai(draws); else {
                refused("AI callback for a human opponent choice", this::aiCallback);
                act(() -> controller.selectPiece(target), draws);
            }
        }

        void act(Act action, int... draws) throws Exception {
            dice.load(draws);
            var before = snapshot();
            action.run();
            checkDialogs();
            assertTrue(dice.isEmpty(), () -> "scripted draws left over: " + dice.values);
            assertNotEquals(before, snapshot(), "the action was not accepted");
        }

        /** An input that belongs to somebody else: no state change and no new checkpoint. */
        void refused(String what, Act input) throws Exception {
            dice.load();
            var before = snapshot();
            drain();
            Row rowBefore = row();
            input.run();
            checkDialogs();
            assertEquals(before, snapshot(), what + " changed the match");
            drain();
            Row now = row();
            if (rowBefore != null) {
                assertNotNull(now, what + " removed the checkpoint");
                assertEquals(rowBefore.revision(), now.revision(), what + " stored a new checkpoint revision");
            }
        }

        void aiCallback() {
            for (var listener : aiDelay.getActionListeners()) {
                listener.actionPerformed(new ActionEvent(aiDelay, ActionEvent.ACTION_PERFORMED, "AI callback"));
            }
        }

        void pauseResume() throws Exception {
            frame.setPaused(true);
            check("paused", x().k("pausedAt", pausedAt()));
            assertFalse(last.fields().getProperty("pausedAt").isEmpty(), "pause instant not stored");
            refused("AI callback while paused", this::aiCallback);
            Thread.sleep(600);
            frame.setPaused(false);
            check("resumed", x().k("pausedAt", "").k("pausedMillis", pausedMillis()));
            assertTrue(Long.parseLong(last.fields().getProperty("pausedMillis")) >= 500, "closed pause time");
        }

        void leaveToMenu() throws Exception {
            leaving = true;
            controller.showMenu();
            checkDialogs();
            leaving = false;
            drain();
            assertEquals(0L, count("match_checkpoints"), "Leaving kept the checkpoint");
            assertEquals(0L, count("games"), "Leaving created a history row");
        }

        String pausedAt() throws Exception {
            var at = (Instant) field(game, "pausedAt");
            return at == null ? "" : at.toString();
        }

        long pausedMillis() throws Exception { return (long) field(game, "pausedMillis"); }

        // ------------------------------------------------------------------ expectations
        X x() { return new X(this); }

        void check(String where, X x) throws Exception {
            drain();
            Row row = row();
            assertNotNull(row, "no checkpoint row after " + where);
            integrity(row, where);
            if (last != null && !x.first) {
                if (Arrays.equals(last.state(), row.state())) {
                    assertEquals(last.revision(), row.revision(), "unchanged state, new revision after " + where);
                } else {
                    assertTrue(row.revision() > last.revision(), "changed state without a newer revision after " + where);
                    assertFalse(Instant.parse(row.captured()).isBefore(Instant.parse(last.captured())), "captured order");
                }
            }
            if (x.first) assertEquals(1L, row.revision(), "first revision of a new match");
            var expected = independent();
            var stored = row.fields();
            var problems = new ArrayList<String>();
            for (String key : new TreeSet<>(expected.stringPropertyNames())) {
                if (!Objects.equals(expected.getProperty(key), stored.getProperty(key))) {
                    problems.add(key + " stored=" + stored.getProperty(key) + " model=" + expected.getProperty(key));
                }
            }
            for (String key : stored.stringPropertyNames()) {
                if (!expected.containsKey(key)) problems.add("unexpected stored key " + key);
            }
            assertTrue(problems.isEmpty(), () -> "fidelity after " + where + ": " + problems);
            for (var e : x.keys.entrySet()) {
                if (e.getValue() == null) {
                    assertNull(stored.getProperty(e.getKey()), e.getKey() + " should be absent after " + where);
                } else {
                    assertEquals(e.getValue(), stored.getProperty(e.getKey()), e.getKey() + " after " + where);
                }
            }
            for (var e : x.sets.entrySet()) {
                assertEquals(e.getValue(), parseSet(stored.getProperty(e.getKey())), e.getKey() + " after " + where);
            }
            for (var c : x.custom) c.accept(stored);
            if (game.phase() != GameSession.Phase.FINISHED) {
                assertEquals(0L, count("games"), "unfinished match in games after " + where);
            }
            last = row;
        }

        void integrity(Row row, String where) throws Exception {
            assertEquals(1L, count("match_checkpoints"), "rows for one match after " + where);
            UUID.fromString(row.matchId());
            if (matchId == null) matchId = row.matchId();
            assertEquals(matchId, row.matchId(), "match id changed after " + where);
            assertArrayEquals(sha256(row.board(), row.state()), row.digest(), "digest after " + where);
            assertEquals(game.started().toString(), row.started(), "started column after " + where);
            assertEquals(game.difficulty().name(), row.difficulty(), "difficulty column after " + where);
            compareBoard(decodeBoard(row.board()), game.board(), where);
        }

        /** The model as this test reads it: getters and fields, never GameSession.checkpoint. */
        Properties independent() throws Exception {
            var p = new Properties();
            p.setProperty("format", "1");
            p.setProperty("current", Integer.toString(game.currentIndex()));
            p.setProperty("turn", Integer.toString(game.turn()));
            p.setProperty("phase", game.phase().name());
            p.setProperty("dice", game.dice() == null ? "" : game.dice().toString());
            p.setProperty("sixes", Integer.toString(game.consecutiveSixes()));
            p.setProperty("ultra", Boolean.toString(game.isUltraNextRoll()));
            p.setProperty("extra", Integer.toString(game.pendingExtraRolls()));
            p.setProperty("surpriseRoll", Boolean.toString(game.isSurpriseRollInProgress()));
            p.setProperty("effects", join((Collection<?>) field(game, "effectPlayerStack")));
            p.setProperty("delegated", "{}");
            p.setProperty("status", game.status());
            p.setProperty("skips", skipsString());
            p.setProperty("legal", join(game.legalPieceIds()));
            p.setProperty("ranking", join(game.ranking()));
            p.setProperty("pausedAt", pausedAt());
            p.setProperty("pausedMillis", Long.toString(pausedMillis()));
            for (int i = 0; i < game.players().size(); i++) {
                var player = game.players().get(i);
                p.setProperty("seat." + i + ".name", player.name());
                p.setProperty("seat." + i + ".color", player.color().name());
                p.setProperty("seat." + i + ".control", controls.get(player.color()).name());
                assertEquals(seated.get(i), player.color(), "seat order");
                for (var piece : player.pieces()) {
                    p.setProperty(piece.id() + ".position", Integer.toString(piece.pathIndex()));
                    p.setProperty(piece.id() + ".state", piece.state().name());
                }
            }
            var suspended = (List<?>) field(game, "suspendedTurns");
            for (int i = 0; i < suspended.size(); i++) p.setProperty("suspended." + i, render(suspended.get(i)));
            for (int i = 0; i < game.events().size(); i++) p.setProperty("event." + i, game.events().get(i));
            var arrived = (Piece) field(game, "arrivedPiece");
            if (arrived != null) p.setProperty("arrival", arrived.id());
            var square = (String) field(game, "arrivalSquare");
            if (square != null) p.setProperty("square", square);
            var choice = game.pendingOpponentBackwardSelection();
            Object selection = field(game, "opponentSelection");
            if (selection != null) {
                p.setProperty("opponent.trigger", ((Piece) invoke(selection, "trigger")).id());
                p.setProperty("opponent.square", (String) invoke(selection, "square"));
                p.setProperty("opponent.die", Integer.toString(choice.orElseThrow().die()));
                p.setProperty("opponent.targets", join(choice.orElseThrow().targets()));
            }
            Object pending = field(game, "pendingQuestion");
            if (pending != null) {
                var q = (Question) field(pending, "question");
                p.setProperty("question", q.id());
                p.setProperty("question.piece", ((Piece) field(pending, "piece")).id());
                for (int i = 0; i < q.choices().size(); i++) p.setProperty("choice." + i, q.choices().get(i));
                Object answer = field(pending, "answer");
                if (answer != null) p.setProperty("selected", String.valueOf(invoke(answer, "selected")));
            }
            var bank = field(controller, "questions");
            @SuppressWarnings("unchecked")
            var remaining = (Map<Difficulty, List<Question>>) field(bank, "remaining");
            for (var e : remaining.entrySet()) {
                p.setProperty("remaining." + e.getKey().name() + ".count", Integer.toString(e.getValue().size()));
                for (int i = 0; i < e.getValue().size(); i++) {
                    p.setProperty("remaining." + e.getKey().name() + "." + i, e.getValue().get(i).id());
                }
            }
            p.setProperty("timer.active", Boolean.toString(field(frame, "timerSession") != null));
            p.setProperty("timer.elapsed", String.valueOf(field(frame, "turnElapsed")));
            p.setProperty("timer.noMove", String.valueOf(field(frame, "noMoveElapsed")));
            p.setProperty("timer.timeouts", String.valueOf(field(frame, "timeoutsInRow")));
            return p;
        }

        void verifyRotation(List<Question> bank) {
            for (var level : Difficulty.values()) {
                var ids = new TreeSet<String>();
                int count = Integer.parseInt(last.fields().getProperty("remaining." + level.name() + ".count"));
                for (int i = 0; i < count; i++) ids.add(last.fields().getProperty("remaining." + level.name() + "." + i));
                var expected = bank.stream().filter(q -> q.difficulty() == level).map(Question::id)
                        .collect(Collectors.toCollection(TreeSet::new));
                assertEquals(expected, ids, "stored question rotation " + level);
                assertEquals(count, ids.size(), "duplicate question in rotation " + level);
            }
        }

        String skipsString() throws Exception { return join((Collection<?>) field(game, "skips")); }

        // ------------------------------------------------------------------ backup and recovery
        List<Path> generations() throws Exception {
            try (var files = Files.list(dir)) {
                return files.filter(f -> f.getFileName().toString().matches("cheetah-auto-[0-9]{19}[.]backup"))
                        .sorted().toList();
            }
        }

        Path newestGeneration() throws Exception {
            var all = generations();
            return all.isEmpty() ? null : all.get(all.size() - 1);
        }

        void verifyAutoSnapshotHoldsFirstRevision() throws Exception {
            drain();
            drain();
            var newest = newestGeneration();
            assertNotNull(newest, "no automatic backup");
            assertFalse(baselineGenerations.contains(newest), "the first checkpoint did not trigger a backup");
            var inSnapshot = rowIn(newest);
            assertNotNull(inSnapshot, "the backup after the first save has no checkpoint");
            sameRow("backup = revision 1", last, inSnapshot);
        }

        /** A process restart on this profile: open (and recover) the database, then load the question bank. */
        void restart() throws Exception {
            database.DatabaseManager.start(dir);
            new QuestionRepository(dir.resolve("questions.xlsx")).loadForPlay();
        }

        /** Field-by-field image of every match table (BLOBs as hex). */
        Map<String, List<List<String>>> matchDump() throws Exception {
            var d = new LinkedHashMap<String, List<List<String>>>();
            d.put("games", query("SELECT id,played,difficulty,seconds FROM games ORDER BY id"));
            d.put("game_players", query("SELECT game,place,name,seat,color,control FROM game_players ORDER BY game,place"));
            d.put("replays", query("SELECT game,hex(recording),hex(hebrew) FROM replays ORDER BY game"));
            d.put("game_events", query("SELECT id,game,seq,kind,elapsed_ms,turn,seat,surprise FROM game_events ORDER BY id"));
            d.put("dice_rolls", query("SELECT event,regular,special,multiplier,movement,opponent FROM dice_rolls ORDER BY event"));
            d.put("piece_movements", query("SELECT event,ordinal,piece,route,captured FROM piece_movements ORDER BY event,ordinal"));
            d.put("question_attempts", query("SELECT event,source_id,prompt,selected,correct_slot,selected_text,correct_text FROM question_attempts ORDER BY event"));
            return d;
        }

        /** After a completed match: lose the database and every backup, restart, rebuild from CSV + replay file. */
        void rebuildAfterDatabaseLoss() throws Exception {
            drain();
            var before = matchDump();
            assertEquals(1, before.get("games").size(), "games before the loss");
            Path csv = dir.resolve("history.csv");
            byte[] csvBytes = Files.readAllBytes(csv);
            var history = new HistoryRepository(csv);
            Path sidecar = history.replayDirectory().resolve(entry.gameId() + ".replay.gz");
            byte[] sidecarBytes = Files.readAllBytes(sidecar);
            var original = new ReplayRepository(history).load(entry).orElseThrow();
            Files.delete(dir.resolve("cheetah.db"));
            try (var gens = Files.newDirectoryStream(dir, "cheetah-auto-*.backup")) {
                for (var g : gens) Files.delete(g);
            }
            restart();
            new HistoryRepository(csv).reconcile();
            drain();
            var after = matchDump();
            for (var table : before.keySet()) {
                assertEquals(before.get(table), after.get(table), "rebuilt " + table + " differs field by field");
            }
            assertArrayEquals(csvBytes, Files.readAllBytes(csv), "the rebuild changed the CSV");
            assertArrayEquals(sidecarBytes, Files.readAllBytes(sidecar), "the rebuild changed the replay file");
            // the replay file lost: playback falls back to SQLite, which is refused on the event thread by design
            Files.delete(sidecar);
            assertTrue(new ReplayRepository(new HistoryRepository(csv)).load(entry).isEmpty(),
                    "SQLite replay served on the event thread");
            var fromDb = CompletableFuture
                    .supplyAsync(() -> new ReplayRepository(new HistoryRepository(csv)).load(entry))
                    .get(60, TimeUnit.SECONDS);
            assertTrue(fromDb.isPresent(), "no SQLite replay after the replay file was deleted");
            assertEquals(original.frames().toString(), fromDb.get().frames().toString(), "SQLite replay frames");
            assertEquals(original.players().toString(), fromDb.get().players().toString(), "SQLite replay players");
        }

        void recoverFromAutomaticSnapshot() throws Exception {
            drain();
            var inSnapshot = rowIn(newestGeneration());
            Files.delete(dir.resolve("cheetah.db"));
            restart();
            var restored = row();
            sameRow("restored = newest backup", inSnapshot, restored);
            last = restored;
        }

        void recoverFromCorruption() throws Exception {
            drain();
            var before = row();
            database.DatabaseBackup.rotate(db());
            sameRow("manual backup = live", before, rowIn(newestGeneration()));
            var bytes = Files.readAllBytes(dir.resolve("cheetah.db"));
            for (int i = 0; i < 100; i++) bytes[i] = (byte) 0x5A;
            Files.write(dir.resolve("cheetah.db"), bytes);
            restart();
            try (var files = Files.list(dir)) {
                assertTrue(files.anyMatch(f -> f.getFileName().toString().startsWith("cheetah-damaged-")),
                        "the damaged database was not preserved");
            }
            var restored = row();
            sameRow("restored after corruption", before, restored);
            last = restored;
        }

        void recoverManual(String where) throws Exception {
            drain();
            var before = row();
            database.DatabaseBackup.rotate(db());
            Files.delete(dir.resolve("cheetah.db"));
            restart();
            var restored = row();
            sameRow("backup/delete/restart at " + where, before, restored);
            var expected = independent();
            for (String key : expected.stringPropertyNames()) {
                assertEquals(expected.getProperty(key), restored.fields().getProperty(key), "restored " + key);
            }
            last = restored;
        }

        void sameRow(String what, Row a, Row b) {
            assertNotNull(a, what + ": no reference row");
            assertNotNull(b, what + ": no restored row");
            assertEquals(a.matchId(), b.matchId(), what + " match id");
            assertEquals(a.revision(), b.revision(), what + " revision");
            assertEquals(a.started(), b.started(), what + " started");
            assertEquals(a.captured(), b.captured(), what + " captured");
            assertEquals(a.difficulty(), b.difficulty(), what + " difficulty");
            assertArrayEquals(a.board(), b.board(), what + " board");
            assertArrayEquals(a.state(), b.state(), what + " state");
            assertArrayEquals(a.digest(), b.digest(), what + " digest");
            assertEquals(a.fields(), b.fields(), what + " fields");
        }

        // ------------------------------------------------------------------ completion
        void finished(List<PlayerColor> ranking) throws Exception {
            drain();
            assertEquals(GameSession.Phase.FINISHED, game.phase(), "the match did not finish");
            assertEquals(ranking, game.ranking(), "final ranking");
            assertTrue(notices.contains("final"), "the final rankings were not shown");
            assertEquals(0L, count("match_checkpoints"), "the finished match kept its checkpoint");
            var before = snapshot();
            aiCallback();
            controller.roll();
            controller.timeOut();
            controller.pass();
            assertEquals(before, snapshot(), "a late input changed a finished match");
            drain();
            assertEquals(0L, count("match_checkpoints"), "a late input stored a checkpoint after the end");
            var history = (HistoryRepository) field(controller, "history");
            var entries = history.readEntries();
            assertEquals(1, entries.size(), "history rows");
            entry = entries.get(0);
            var lines = Files.readAllLines(dir.resolve("history.csv"));
            assertEquals(2, lines.size(), "CSV lines");
            var expectedNames = new ArrayList<>(ranking.stream().map(PlayerColor::label).toList());
            while (expectedNames.size() < 4) expectedNames.add("");
            String[] cells = lines.get(1).split(",", -1);
            assertEquals(8, cells.length, "CSV columns");
            assertEquals("1", cells[0], "game id");
            assertEquals(game.difficulty().name().toLowerCase(), cells[1], "difficulty");
            for (int i = 0; i < 4; i++) assertEquals(expectedNames.get(i), cells[3 + i], "place " + (i + 1));
            assertTrue(cells[7].matches("\\d\\d:\\d\\d:\\d\\d"), "duration format " + cells[7]);
            long wall = (System.nanoTime() - createdNanos) / 1_000_000_000L + 1;
            assertTrue(entry.seconds() >= 0 && entry.seconds() <= wall, "duration " + entry.seconds() + " > wall " + wall);
            assertEquals(entry.date(), cells[2].trim(), "date");
            assertEquals(1L, count("games"), "games rows");
            assertEquals(List.of("1", entry.date(), game.difficulty().name(), Long.toString(entry.seconds())),
                    query("SELECT id,played,difficulty,seconds FROM games").get(0), "games row");
            var players = query("SELECT place,name,seat,color,control FROM game_players ORDER BY place");
            assertEquals(ranking.size(), players.size(), "game_players rows");
            for (int i = 0; i < ranking.size(); i++) {
                var color = ranking.get(i);
                assertEquals(List.of(Integer.toString(i + 1), color.label(), Integer.toString(seated.indexOf(color)),
                        color.name(), controls.get(color).name()), players.get(i), "game_players place " + (i + 1));
            }
            var replay = new ReplayRepository(history).load(entry).orElseThrow(() -> new AssertionError("no replay"));
            var frames = replay.frames();
            assertEquals(Replay.Kind.FINISH, frames.get(frames.size() - 1).kind(), "replay end");
            assertEquals(ranking, frames.get(frames.size() - 1).ranking(), "replay ranking");
            assertEquals((long) frames.size(), count("game_events"), "game_events rows = frames");
            var kinds = query("SELECT kind FROM game_events ORDER BY seq").stream().map(r -> r.get(0)).toList();
            assertEquals(frames.stream().map(f -> f.kind().name()).toList(), kinds, "event kinds");
            long rolls = frames.stream().filter(f -> f.kind() == Replay.Kind.ROLL && f.dice() != null).count();
            long opponents = frames.stream().filter(f -> f.kind() == Replay.Kind.OPPONENT && f.opponentDie() > 0).count();
            assertEquals(rolls + opponents, count("dice_rolls"), "dice_rolls rows");
            long motions = frames.stream().mapToLong(f -> f.motions().size()).sum();
            assertEquals(motions, count("piece_movements"), "piece_movements rows");
            byte[] sidecar = Files.readAllBytes(history.replayDirectory().resolve(entry.gameId() + ".replay.gz"));
            assertArrayEquals(sidecar, blob("SELECT recording FROM replays WHERE game=1"), "replay recording = replay file");
            for (var participant : replay.players()) {
                assertEquals(controls.get(participant.color()), participant.control(), "replay control");
            }
        }

        // ------------------------------------------------------------------ dialogs
        void pump() {
            for (Window window : Window.getWindows()) {
                if (!(window instanceof JDialog dialog) || !dialog.isShowing()) continue;
                try {
                    long first = opened.computeIfAbsent(dialog, ignored -> System.nanoTime());
                    if (System.nanoTime() - first > 20_000_000_000L) {
                        throw new AssertionError("Dialog did not close: " + dialog.getTitle() + " " + text(dialog));
                    }
                    String title = String.valueOf(dialog.getTitle());
                    if (dialog.getClass().getSimpleName().equals("FirstPlayerDialog")) {
                        firstPlayer(dialog);
                        continue;
                    }
                    var choices = components(dialog, JRadioButton.class);
                    if (choices.size() == 4) {
                        answer(dialog, choices);
                        continue;
                    }
                    if (titled(title, "SURPRISE EFFECT")) {
                        notices.add("surprise");
                    } else if (titled(title, "CHEETAH LUDO  •  FINAL RANKINGS")) {
                        notices.add("final");
                    } else if (leaving && titled(title, "Exit current game")) {
                        click(dialog, "LEAVE GAME");
                        continue;
                    } else {
                        throw new AssertionError("Unexpected dialog '" + title + "': " + text(dialog));
                    }
                    dialog.dispose();
                } catch (Throwable error) {
                    if (dialogFailure == null) {
                        dialogFailure = error instanceof AssertionError assertion ? assertion
                                : new AssertionError("Dialog handling failed", error);
                    }
                    dialog.dispose();
                }
            }
        }

        void firstPlayer(JDialog dialog) throws Exception {
            for (var button : components(dialog, JButton.class)) {
                if (button.getText() != null && button.getText().contains("START GAME") && button.isEnabled()) {
                    button.doClick(0);
                    return;
                }
            }
            var selection = field(dialog, "selection");
            if ((boolean) invoke(selection, "finished")) return;
            int roller = (int) invoke(selection, "currentRoller");
            @SuppressWarnings("unchecked")
            var ctl = (List<AiLevel>) field(dialog, "controls");
            if (!ctl.get(roller).automated() && (int) field(dialog, "rollingCard") < 0) {
                Method roll = dialog.getClass().getDeclaredMethod("roll");
                roll.setAccessible(true);
                roll.invoke(dialog);
            }
        }

        void answer(JDialog dialog, List<JRadioButton> choices) throws Exception {
            if (handled.contains(dialog)) return;
            handled.add(dialog);
            drain();
            questionRows.add(row());
            long enabled = choices.stream().filter(Component::isEnabled).count();
            if (enabled == 0) return;                       // an AI answers by itself
            choices.get(0).doClick(0);
            var submit = components(dialog, JButton.class).stream()
                    .filter(button -> button.getText().equals(Messages.get("CHECK ANSWER")))
                    .findFirst().orElseThrow();
            submit.doClick(0);
            submit.doClick(0);
        }

        void click(JDialog dialog, String text) {
            for (var button : components(dialog, AbstractButton.class)) {
                if (text.equals(button.getText()) || Messages.get(text).equals(button.getText())) {
                    button.doClick(0);
                    return;
                }
            }
            throw new AssertionError("no button " + text + " in " + dialog.getTitle());
        }

        void checkDialogs() {
            if (dialogFailure != null) throw dialogFailure;
        }

        void close() {
            pump.stop();
            if (aiDelay != null) aiDelay.stop();
            try {
                drain();                        // no storage work may outlive this profile directory
                drain();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }

        Object call(String name) throws ReflectiveOperationException {
            Method method = GameController.class.getDeclaredMethod(name);
            method.setAccessible(true);
            try {
                return method.invoke(controller);
            } catch (InvocationTargetException error) {
                if (error.getCause() instanceof RuntimeException runtime) throw runtime;
                if (error.getCause() instanceof Error fatal) throw fatal;
                throw error;
            }
        }

        // ------------------------------------------------------------------ reading
        List<Object> snapshot() {
            return List.of(game.events().size(), game.phase(), game.temporaryEffectDepth(), game.current().color(),
                    String.valueOf(game.dice()), game.pendingOpponentBackwardSelection().isPresent(), positions(),
                    game.turn(), game.consecutiveSixes(), game.pendingExtraRolls(), game.isUltraNextRoll(),
                    game.clockPaused());
        }

        Map<String, String> positions() {
            var result = new java.util.TreeMap<String, String>();
            for (var player : game.players()) {
                for (var piece : player.pieces()) result.put(piece.id(), piece.state() + "@" + piece.pathIndex());
            }
            return result;
        }

        String piecesOf(PlayerColor color) {
            return positions().entrySet().stream().filter(e -> e.getKey().startsWith(color.name().toLowerCase() + "-"))
                    .map(Object::toString).collect(Collectors.joining(","));
        }

        java.sql.Connection connect() throws java.sql.SQLException {
            var config = new Properties();
            config.setProperty("open_mode", "1");
            return java.sql.DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("cheetah.db"), config);
        }

        java.sql.Connection writer() throws java.sql.SQLException {
            var config = new Properties();
            config.setProperty("open_mode", "2");
            return java.sql.DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("cheetah.db"), config);
        }

        Row row() throws Exception {
            return Files.exists(dir.resolve("cheetah.db")) ? rowAt(dir.resolve("cheetah.db")) : null;
        }

        Row rowIn(Path file) throws Exception { return rowAt(file); }

        long count(String table) throws Exception {
            try (var c = connect(); var s = c.createStatement(); var r = s.executeQuery("SELECT count(*) FROM " + table)) {
                assertTrue(r.next());
                return r.getLong(1);
            }
        }

        List<List<String>> query(String sql) throws Exception {
            var rows = new ArrayList<List<String>>();
            try (var c = connect(); var s = c.createStatement(); var r = s.executeQuery(sql)) {
                int n = r.getMetaData().getColumnCount();
                while (r.next()) {
                    var row = new ArrayList<String>();
                    for (int i = 1; i <= n; i++) row.add(r.getString(i));
                    rows.add(row);
                }
            }
            return rows;
        }

        byte[] blob(String sql) throws Exception {
            try (var c = connect(); var s = c.createStatement(); var r = s.executeQuery(sql)) {
                assertTrue(r.next(), "no row for " + sql);
                return r.getBytes(1);
            }
        }
    }

    /** Expected values worked out from the rules and the scenario. */
    static final class X {
        final Match m;
        final Map<String, String> keys = new LinkedHashMap<>();
        final Map<String, Set<String>> sets = new LinkedHashMap<>();
        final List<Consumer<Properties>> custom = new ArrayList<>();
        boolean first;

        X(Match m) { this.m = m; }
        X first() { first = true; return this; }
        X k(String key, Object value) {
            keys.put(key, value instanceof Enum<?> constant ? constant.name() : String.valueOf(value));
            return this;
        }
        X absent(String key) { keys.put(key, null); return this; }
        X cur(PlayerColor color) { return k("current", m.seated.indexOf(color)); }
        X piece(String id, Piece.State state, int index) {
            return k(id + ".position", index).k(id + ".state", state.name());
        }
        X legalSet(String... ids) { sets.put("legal", new TreeSet<>(List.of(ids))); return this; }
        X castleExcept(PlayerColor color, String moved) {
            for (int p = 0; p < 4; p++) if (!id(color, p).equals(moved)) piece(id(color, p), Piece.State.CASTLE, -1);
            return this;
        }
        /** suspended.d = currentPlayer, turn, consecutiveSixes, pendingExtraRolls, ultraNextRoll */
        X suspended(int depth, int player, int turn, int sixes, int extra, boolean ultra) {
            custom.add(p -> {
                String s = p.getProperty("suspended." + depth);
                assertNotNull(s, "suspended." + depth);
                assertEquals(player, Integer.parseInt(textField(s, "currentPlayer")), "suspended player");
                assertEquals(turn, Integer.parseInt(textField(s, "turn")), "suspended turn");
                assertEquals(sixes, Integer.parseInt(textField(s, "consecutiveSixes")), "suspended sixes");
                assertEquals(extra, Integer.parseInt(textField(s, "pendingExtraRolls")), "suspended extra");
                assertEquals(Boolean.toString(ultra), textField(s, "ultraNextRoll"), "suspended ultra");
                assertNull(p.getProperty("suspended." + (depth + 1)), "deeper suspended turn");
            });
            return this;
        }
    }

    record Row(String matchId, long revision, String started, String captured, String difficulty, byte[] board,
               byte[] state, byte[] digest, Properties fields) {}

    static Row rowAt(Path file) throws Exception {
        var config = new Properties();
        config.setProperty("open_mode", "1");
        try (var c = java.sql.DriverManager.getConnection("jdbc:sqlite:" + file, config);
             var s = c.createStatement();
             var r = s.executeQuery("SELECT match_id,revision,started,captured,difficulty,board,state,digest FROM match_checkpoints")) {
            if (!r.next()) return null;
            var row = new Row(r.getString(1), r.getLong(2), r.getString(3), r.getString(4), r.getString(5),
                    r.getBytes(6), r.getBytes(7), r.getBytes(8), new Properties());
            assertFalse(r.next(), "more than one checkpoint row in " + file.getFileName());
            row.fields().loadFromXML(new ByteArrayInputStream(row.state()));
            return row;
        }
    }

    // =========================================================================================== independent helpers

    /** This test's own reader of the stored board image (DataOutput: difficulty, cells row-major, routes). */
    static Map<String, Object> decodeBoard(byte[] image) throws Exception {
        var in = new DataInputStream(new ByteArrayInputStream(image));
        var result = new LinkedHashMap<String, Object>();
        var difficulty = Difficulty.valueOf(in.readUTF());
        result.put("difficulty", difficulty);
        int size = difficulty.boardSize();
        for (int row = 1; row <= size; row++) {
            for (int column = 1; column <= size; column++) {
                result.put(row + "," + column, List.of(in.readUTF(), in.readUTF(), in.readUTF(), in.readUTF(), in.readUTF()));
            }
        }
        for (var color : PlayerColor.values()) {
            result.put(color + ".path", strings(in));
            result.put(color + ".home", strings(in));
            result.put(color + ".castle", List.of(in.readUTF(), in.readUTF(), in.readUTF(), in.readUTF()));
            result.put(color + ".start", in.readUTF());
        }
        assertEquals(-1, in.read(), "trailing bytes in the stored board");
        return result;
    }

    private static List<String> strings(DataInputStream in) throws Exception {
        int n = in.readInt();
        var list = new ArrayList<String>();
        for (int i = 0; i < n; i++) list.add(in.readUTF());
        return list;
    }

    static void compareBoard(Map<String, Object> stored, Board live, String where) {
        assertEquals(live.difficulty(), stored.get("difficulty"), "board difficulty " + where);
        for (int row = 1; row <= live.size(); row++) {
            for (int column = 1; column <= live.size(); column++) {
                var cell = live.cell(row, column);
                assertEquals(List.of(cell.type(), cell.color(), cell.symbol(), cell.arrow(), cell.specialColor()),
                        stored.get(row + "," + column), "board cell " + row + "," + column + " " + where);
            }
        }
        for (var color : PlayerColor.values()) {
            assertEquals(live.path(color), stored.get(color + ".path"), "path " + color);
            assertEquals(live.home(color), stored.get(color + ".home"), "home " + color);
            assertEquals(List.of(live.castleSlot(color, 0), live.castleSlot(color, 1), live.castleSlot(color, 2),
                    live.castleSlot(color, 3)), stored.get(color + ".castle"), "castle " + color);
            assertEquals(live.start(color), stored.get(color + ".start"), "start " + color);
        }
    }

    static String render(Object turnState) throws Exception {
        var parts = new ArrayList<String>();
        for (RecordComponent c : turnState.getClass().getRecordComponents()) {
            Method accessor = c.getAccessor();
            accessor.setAccessible(true);
            Object value = accessor.invoke(turnState);
            parts.add(c.getName() + "=" + (value instanceof Collection<?> col ? join(col) : String.valueOf(value)));
        }
        return turnState.getClass().getSimpleName() + "[" + String.join(", ", parts) + "]";
    }

    static String join(Collection<?> items) {
        return "[" + items.stream().map(String::valueOf).collect(Collectors.joining(", ")) + "]";
    }

    static Set<String> parseSet(String stored) {
        if (stored == null || stored.equals("[]")) return new TreeSet<>();
        return new TreeSet<>(List.of(stored.substring(1, stored.length() - 1).split(", ")));
    }

    static String textField(String turnState, String name) {
        var match = java.util.regex.Pattern.compile("(?:\\[|, )" + name + "=([^,\\]]*)").matcher(turnState);
        if (!match.find()) throw new AssertionError(name + " missing in " + turnState);
        return match.group(1);
    }

    static String id(PlayerColor color, int number) { return color.name().toLowerCase() + "-" + number; }

    /** Clockwise order from a colour among the seated colours. */
    static List<PlayerColor> clockwise(List<PlayerColor> seated, PlayerColor from) {
        var order = new ArrayList<PlayerColor>();
        for (int k = 0; k < 4; k++) {
            var c = COLORS.get((from.ordinal() + k) % 4);
            if (seated.contains(c)) order.add(c);
        }
        return order;
    }

    static PlayerColor next(List<PlayerColor> seated, PlayerColor from) { return clockwise(seated, from).get(1 % seated.size()); }

    /** Draws for a normal roll: regular die, then the special die where the board has one (special = multiplier + 1). */
    static int[] rollDraws(Difficulty board, int regular, int multiplier) {
        return board == Difficulty.EASY ? new int[]{regular - 1} : new int[]{regular - 1, multiplier};
    }

    static String dice(Difficulty board, int regular, int multiplier, boolean ultra) {
        int special = board == Difficulty.EASY && !ultra ? 1 : multiplier + 1;
        int mult = board == Difficulty.EASY && !ultra ? 1 : multiplier;
        return "DiceRoll[regular=" + regular + ", special=" + special + ", multiplier=" + mult + ", movement="
                + regular * mult + ", ultraBoost=" + (ultra || board == Difficulty.HARD) + "]";
    }

    /** A plain shared square: no star, start, arrow, question or surprise ("-" in the templates). */
    static boolean plain(Board.Cell cell) { return "-".equals(cell.symbol()) || cell.symbol().isEmpty(); }

    static boolean special(Board.Cell cell) {
        return "question".equals(cell.symbol()) || "surprise".equals(cell.symbol());
    }

    static Board.Cell withSymbol(Board.Cell cell, String symbol, String color) {
        return new Board.Cell(cell.row(), cell.column(), cell.type(), cell.color(), symbol, cell.arrow(), color);
    }

    static Question question(Difficulty difficulty) {
        return new Question("ck-" + difficulty.name(), difficulty, "Fixture", "Pick a color",
                List.of("Red", "Blue", "Green", "Yellow"), 0, "Fixture explanation.");
    }

    static boolean titled(String title, String key) { return title.equals(key) || title.equals(Messages.get(key)); }

    static String text(Container root) { return collect(root); }

    static String collect(Component root) {
        var parts = new ArrayList<String>();
        if (root instanceof JLabel label && label.getText() != null) parts.add(label.getText());
        if (root instanceof JTextComponent area && area.getText() != null) parts.add(area.getText());
        if (root instanceof Container container) {
            for (var child : container.getComponents()) {
                String nested = collect(child);
                if (!nested.isEmpty()) parts.add(nested);
            }
        }
        return String.join(" | ", parts);
    }

    static <T> List<T> components(Component root, Class<T> type) {
        var result = new ArrayList<T>();
        if (type.isInstance(root)) result.add(type.cast(root));
        if (root instanceof Container container) {
            for (var child : container.getComponents()) result.addAll(components(child, type));
        }
        return result;
    }

    static Object field(Object target, String name) throws ReflectiveOperationException {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException next) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    static void set(Object target, String name, Object value) throws ReflectiveOperationException {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    static Object invoke(Object target, String name) throws ReflectiveOperationException {
        Method method = target.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(target);
    }

    static void drain() throws InterruptedException {
        var done = new CountDownLatch(1);
        database.ProfileSync.submit(done::countDown);
        assertTrue(done.await(40, TimeUnit.SECONDS), "The storage worker did not finish");
    }

    static byte[] sha256(byte[] board, byte[] state) throws Exception {
        var hash = MessageDigest.getInstance("SHA-256");
        hash.update(board);
        hash.update(state);
        return hash.digest();
    }

    /** Scripted draws first; with strict off the rest come from a fixed seed (board generation only). */
    static final class Hybrid extends Random {
        final Deque<Integer> values = new ArrayDeque<>();
        boolean strict;

        Hybrid(long seed) { super(seed); }

        void load(int... next) {
            values.clear();
            for (int value : next) values.add(value);
        }

        boolean isEmpty() { return values.isEmpty(); }

        @Override public int nextInt(int bound) {
            Integer value = values.poll();
            if (value == null) {
                if (strict) throw new AssertionError("Unscripted random draw with bound " + bound);
                return super.nextInt(bound);
            }
            if (value < 0 || value >= bound) throw new AssertionError("Scripted " + value + " is outside " + bound);
            return value;
        }
    }
}
