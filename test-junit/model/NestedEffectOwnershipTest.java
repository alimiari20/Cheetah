package model;

import controller.GameController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import view.GameFrame;
import view.Messages;
import view.Theme;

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
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * NEW-02 regression at controller level. When Opponent Backward lands a piece on a special square, the nested effect
 * belongs to that piece's owner at every depth: a human decides for themselves and an AI decides with its own level,
 * whoever started the chain, and nobody else's input, turn timer or AI callback may act for that owner. Resolving the
 * nested effect is not a regular turn, so the suspended turn resumes with its six counter and earned roll.
 *
 * <p>The chain runs through the production {@link GameController}: human actions use its public roll, selectPiece,
 * pass and timeOut, AI actions use its scheduled AI callback, and every dialog it opens is answered or closed the way a
 * player would. Only the start is staged with the engine: the initiator A rolls onto a surprise square and draws
 * Opponent Backward, then the controller takes over at A's target choice, where the original defect delegated the
 * victim's decisions to an AI initiator.
 *
 * <p>Geometry, in path indices of each colour's own route (every index used is on that colour's own side of the shared
 * track, so no two colours meet and the same layout fits every colour pair): A's piece starts on 2 and rolls 3 (or a
 * six) onto a surprise; A's die 5 sends the victim B's piece from 13 back to 10, a surprise or question square; a nested
 * Opponent Backward uses die 3 (two squares); a nested UltraBoost roll moves 4 squares. A third colour C waits on 12
 * (sent back to a surprise on 10) and a fourth colour D on 11 (sent back to a surprise on 9) for chains of depth three.
 * Easy boards have no special squares, so no nested effect can start there.
 */
class NestedEffectOwnershipTest {
    private static final GameEngine ENGINE = new GameEngine(new BoardRepository());
    private static final long AI_SEED = 431;
    private static final List<PlayerColor> COLORS = List.of(PlayerColor.values());
    private static final AiLevel[] LEVELS = {AiLevel.EASY, AiLevel.MEDIUM, AiLevel.HARD};
    private static final AiLevel[][] DIFFERENT_LEVELS = {
            {AiLevel.EASY, AiLevel.MEDIUM}, {AiLevel.EASY, AiLevel.HARD}, {AiLevel.MEDIUM, AiLevel.EASY},
            {AiLevel.MEDIUM, AiLevel.HARD}, {AiLevel.HARD, AiLevel.EASY}, {AiLevel.HARD, AiLevel.MEDIUM}};

    private static final int START = 2;
    private static final int VICTIM = 13;
    private static final int VICTIM_LANDING = 10;       // A's die 5 moves a piece three squares back
    private static final int THIRD = 12;
    private static final int THIRD_LANDING = 10;        // a nested die 3 moves a piece two squares back
    private static final int NESTED_BACK = 2;
    private static final int FOURTH = 11;
    private static final int FOURTH_LANDING = 9;
    private static final int ULTRA_STEPS = 4;           // UltraBoost roll: regular 2, special 3 (x2)

    // SurpriseOutcome.draw reads nextInt(100): 0-9, 10-19, 20-29, 30-59, 60-89, 90-99.
    private static final int DRAW_DIRECT_FINISH = 5, DRAW_OPPONENT_BACKWARD = 15, DRAW_RETURN_TO_CASTLE = 25,
            DRAW_BACKWARD_THREE = 45, DRAW_LOSE_NEXT_TURN = 75, DRAW_ULTRABOOST = 95;

    enum Nested {
        ULTRABOOST, DIRECT_FINISH, OPPONENT_BACKWARD, RETURN_TO_CASTLE, BACKWARD_THREE, LOSE_NEXT_TURN, QUESTION,
        DEPTH_TWO_INITIATOR, DEPTH_TWO_THIRD, DEPTH_THREE, FINISH_VICTIM, FINISH_INITIATOR_DEPTH_TWO
    }

    /** Who controls the initiator A and the displaced piece's owner B: H = human, A = AI. */
    enum Combo {
        HH(false, false), AH(true, false), HA(false, true), AA(true, true);
        final boolean initiatorAi, victimAi;

        Combo(boolean initiatorAi, boolean victimAi) {
            this.initiatorAi = initiatorAi;
            this.victimAi = victimAi;
        }
    }

    record Case(Difficulty board, List<PlayerColor> seated, PlayerColor initiator, PlayerColor victim,
                PlayerColor third, PlayerColor fourth, AiLevel initiatorControl, AiLevel victimControl,
                AiLevel thirdControl, AiLevel fourthControl, AiLevel othersControl, int sixes, boolean victimSkip,
                Nested nested, boolean timeout) {
        AiLevel controlOf(PlayerColor color) {
            if (color == initiator) return initiatorControl;
            if (color == victim) return victimControl;
            if (color == third) return thirdControl;
            if (color == fourth) return fourthControl;
            return othersControl;
        }

        @Override public String toString() {
            return initiator + " " + initiatorControl + " -> " + victim + " " + victimControl
                    + (third == null ? "" : " -> " + third + " " + thirdControl)
                    + (fourth == null ? "" : " -> " + fourth + " " + fourthControl) + ", " + nested + ", "
                    + board.name().charAt(0) + board.name().substring(1).toLowerCase() + " " + seated.size() + "p"
                    + ", sixes " + sixes + (victimSkip ? ", victim skip pending" : "") + (timeout ? ", timer" : "");
        }
    }

    /** The same role result for different colours: decisions, who plays next, counters and pieces. */
    record Outcome(List<String> trace, String current, GameSession.Phase phase, int sixes, int extraRolls,
                   int turnsPassed, String pieces, List<String> rolls, List<String> notices) {}

    // ------------------------------------------------------------------------------------------------ the tests

    @ParameterizedTest(name = "{0}")
    @MethodSource("everyOrderedPair")
    void theDisplacedOwnerPlaysTheirNestedUltraBoost(Case c, @TempDir Path directory) throws Exception {
        run(c, directory);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("everyNestedOutcome")
    void everyNestedOutcomeKeepsItsOwnerAndTheSuspendedTurn(Case c, @TempDir Path directory) throws Exception {
        run(c, directory);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("deeperChains")
    void eachDepthOfAChainIsDecidedByThatPiecesOwner(Case c, @TempDir Path directory) throws Exception {
        run(c, directory);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("timerExpiries")
    void turnTimerExpiryActsOnlyForAHumanEffectOwner(Case c, @TempDir Path directory) throws Exception {
        run(c, directory);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("completions")
    void aMatchThatEndsInsideANestedEffectStaysFinished(Case c, @TempDir Path directory) throws Exception {
        run(c, directory);
    }

    /** Colour independence: the twelve ordered colour pairs give the same result in role terms. */
    @ParameterizedTest(name = "{0}")
    @EnumSource(Combo.class)
    void everyColourPairGivesTheSameResult(Combo combo, @TempDir Path directory) throws Exception {
        var outcomes = new LinkedHashMap<String, Outcome>();
        for (var pair : orderedPairs()) {
            var c = make(Difficulty.MEDIUM, 4, pair[0], pair[1], null,
                    combo.initiatorAi ? AiLevel.HARD : AiLevel.HUMAN, combo.victimAi ? AiLevel.EASY : AiLevel.HUMAN,
                    null, AiLevel.HUMAN, 1, false, Nested.ULTRABOOST, false);
            outcomes.put(pair[0] + "->" + pair[1], run(c, directory.resolve(pair[0] + "-" + pair[1])));
        }
        assertEquals(12, outcomes.size());
        assertEquals(1, new HashSet<>(outcomes.values()).size(), () -> "Colour-dependent result: " + outcomes);
    }

    @Test
    void easyBoardsHaveNoSquareThatCanStartANestedEffect() {
        assertTrue(ENGINE.start(Difficulty.EASY, List.of("Red", "Green", "Yellow", "Blue")).board().cells().stream()
                .noneMatch(NestedEffectOwnershipTest::special));
        for (int seed = 0; seed < 8; seed++) {
            var game = ENGINE.startNewGame(Difficulty.EASY, List.of("Red", "Green", "Yellow", "Blue"), 0, COLORS,
                    new Random(seed));
            assertTrue(game.board().cells().stream().noneMatch(NestedEffectOwnershipTest::special),
                    "Easy board " + seed + " has a question or surprise square");
        }
    }

    // ------------------------------------------------------------------------------------------------ the cases

    /** 12 ordered colour pairs x 4 controls; player count, board, six counter, levels and skips rotate. */
    static Stream<Case> everyOrderedPair() {
        var cases = new ArrayList<Case>();
        var pairs = orderedPairs();
        for (int p = 0; p < pairs.size(); p++) {
            for (Combo combo : Combo.values()) {
                int i = combo.ordinal();
                cases.add(make((p + i) % 2 == 0 ? Difficulty.MEDIUM : Difficulty.HARD, 2 + p % 3,
                        pairs.get(p)[0], pairs.get(p)[1], null,
                        initiatorLevel(combo, p), victimLevel(combo, p), null,
                        p % 2 == 0 ? AiLevel.HUMAN : AiLevel.EASY, (p + i) % 3, (p + i) % 4 == 1,
                        Nested.ULTRABOOST, false));
            }
        }
        return cases.stream();
    }

    /** The six surprise outcomes and a question, each under the four controls. */
    static Stream<Case> everyNestedOutcome() {
        Nested[] outcomes = {Nested.DIRECT_FINISH, Nested.OPPONENT_BACKWARD, Nested.RETURN_TO_CASTLE,
                Nested.BACKWARD_THREE, Nested.LOSE_NEXT_TURN, Nested.ULTRABOOST, Nested.QUESTION};
        var cases = new ArrayList<Case>();
        var pairs = orderedPairs();
        for (int o = 0; o < outcomes.length; o++) {
            for (Combo combo : Combo.values()) {
                int i = combo.ordinal(), n = o * 4 + i;
                var pair = pairs.get((n * 5 + o) % 12);
                cases.add(make((o + i) % 2 == 0 ? Difficulty.HARD : Difficulty.MEDIUM, 2 + (o + i) % 3,
                        pair[0], pair[1], null, initiatorLevel(combo, n), victimLevel(combo, n), null,
                        AiLevel.MEDIUM, (o + 2 * i) % 3,
                        outcomes[o] != Nested.LOSE_NEXT_TURN && (o + i) % 4 == 2, outcomes[o], false));
            }
        }
        return cases.stream();
    }

    /**
     * Depth two: the victim's nested Opponent Backward sends a piece onto another surprise. Its owner is the initiator
     * (eight cases over the four controls) or a third colour (all eight human/AI mixes of A, B and C). Depth three: the
     * third colour's nested Opponent Backward sends a fourth colour's piece onto a surprise.
     */
    static Stream<Case> deeperChains() {
        var cases = new ArrayList<Case>();
        var pairs = orderedPairs();
        for (int i = 0; i < 8; i++) {
            Combo combo = Combo.values()[i % 4];
            var pair = pairs.get((i * 5 + 1) % 12);
            cases.add(make(i % 2 == 0 ? Difficulty.MEDIUM : Difficulty.HARD, 2 + i % 3, pair[0], pair[1], null,
                    initiatorLevel(combo, i + 3), victimLevel(combo, i + 3), null, AiLevel.HUMAN, i % 3,
                    i == 5, Nested.DEPTH_TWO_INITIATOR, false));
        }
        for (int i = 0; i < 8; i++) {
            boolean initiatorAi = (i & 1) != 0, victimAi = (i & 2) != 0, thirdAi = (i & 4) != 0;
            PlayerColor a = COLORS.get(i % 4);
            PlayerColor b = COLORS.get((a.ordinal() + (i < 4 ? 1 : 2)) % 4);
            PlayerColor third = COLORS.get((a.ordinal() + (i < 4 ? 3 : 1)) % 4);
            // A and B choose among two targets here; Medium and Hard take the most advanced one, so the chain is
            // deterministic and a level mix-up would change the target. C may use any level.
            AiLevel initiatorControl = initiatorAi ? ((i >> 1) % 2 == 0 ? AiLevel.HARD : AiLevel.MEDIUM) : AiLevel.HUMAN;
            AiLevel victimControl = victimAi
                    ? (initiatorControl == AiLevel.HARD ? AiLevel.MEDIUM : AiLevel.HARD) : AiLevel.HUMAN;
            cases.add(make((i / 2) % 2 == 0 ? Difficulty.MEDIUM : Difficulty.HARD, 3 + i % 2, a, b, third,
                    initiatorControl, victimControl, thirdAi ? LEVELS[i % 3] : AiLevel.HUMAN, AiLevel.EASY, i % 3,
                    false, Nested.DEPTH_TWO_THIRD, false));
        }
        // Depth three, A -> B -> C -> D: eight human/AI mixes that cover every pair of owners in all four ways.
        String[] mixes = {"HHHH", "AAAA", "AHAH", "HAHA", "AAHH", "HHAA", "AHHA", "HAAH"};
        AiLevel[] choosing = {AiLevel.HARD, AiLevel.MEDIUM};   // A, B and C choose among targets; neighbours differ
        for (int i = 0; i < mixes.length; i++) {
            PlayerColor a = COLORS.get(i % 4);
            int step = i < 4 ? 1 : 3;
            PlayerColor b = COLORS.get((a.ordinal() + step) % 4);
            PlayerColor third = COLORS.get((a.ordinal() + 2 * step) % 4);
            PlayerColor fourth = COLORS.get((a.ordinal() + 3 * step) % 4);
            AiLevel[] controls = new AiLevel[4];
            for (int r = 0; r < 4; r++) {
                controls[r] = mixes[i].charAt(r) == 'H' ? AiLevel.HUMAN : r < 3 ? choosing[(r + i) % 2] : LEVELS[i % 3];
            }
            cases.add(new Case(i % 2 == 0 ? Difficulty.HARD : Difficulty.MEDIUM, COLORS, a, b, third, fourth,
                    controls[0], controls[1], controls[2], controls[3], AiLevel.HUMAN, i % 3, false,
                    Nested.DEPTH_THREE, false));
        }
        return cases.stream();
    }

    /** A human owner lets the turn timer expire on the compulsory nested roll and move; an AI owner ignores it. */
    static Stream<Case> timerExpiries() {
        var cases = new ArrayList<Case>();
        var pairs = orderedPairs();
        for (Combo combo : Combo.values()) {
            for (int v = 0; v < 3; v++) {
                int i = combo.ordinal(), n = i * 3 + v;
                var pair = pairs.get((i * 3 + v * 4 + 2) % 12);
                cases.add(make((i + v) % 2 == 0 ? Difficulty.MEDIUM : Difficulty.HARD, 2 + v, pair[0], pair[1], null,
                        initiatorLevel(combo, n), victimLevel(combo, n), null, AiLevel.HUMAN, (i + v) % 3, false,
                        v < 2 ? Nested.ULTRABOOST : Nested.DEPTH_TWO_INITIATOR, true));
            }
        }
        return cases.stream();
    }

    /** The victim finishes at depth one, or the initiator finishes at depth two, and the match ends. */
    static Stream<Case> completions() {
        var cases = new ArrayList<Case>();
        var pairs = orderedPairs();
        for (Combo combo : Combo.values()) {
            for (int f = 0; f < 2; f++) {
                int i = combo.ordinal(), n = i * 2 + f;
                var pair = pairs.get((n * 7 + 3) % 12);
                cases.add(make((i + f) % 2 == 0 ? Difficulty.HARD : Difficulty.MEDIUM, 2, pair[0], pair[1], null,
                        initiatorLevel(combo, n), victimLevel(combo, n), null, AiLevel.HUMAN, (i + f) % 2, false,
                        f == 0 ? Nested.FINISH_VICTIM : Nested.FINISH_INITIATOR_DEPTH_TWO, false));
            }
        }
        return cases.stream();
    }

    private static AiLevel initiatorLevel(Combo combo, int n) {
        if (!combo.initiatorAi) return AiLevel.HUMAN;
        return combo == Combo.AA ? DIFFERENT_LEVELS[n % 6][0] : LEVELS[n % 3];
    }

    private static AiLevel victimLevel(Combo combo, int n) {
        if (!combo.victimAi) return AiLevel.HUMAN;
        return combo == Combo.AA ? DIFFERENT_LEVELS[n % 6][1] : LEVELS[(n + 1) % 3];
    }

    private static List<PlayerColor[]> orderedPairs() {
        var pairs = new ArrayList<PlayerColor[]>();
        for (var a : COLORS) for (var b : COLORS) if (a != b) pairs.add(new PlayerColor[]{a, b});
        return pairs;
    }

    private static Case make(Difficulty board, int players, PlayerColor a, PlayerColor b, PlayerColor third,
                             AiLevel initiatorControl, AiLevel victimControl, AiLevel thirdControl,
                             AiLevel othersControl, int sixes, boolean victimSkip, Nested nested, boolean timeout) {
        var seated = new ArrayList<>(List.of(a, b));
        if (third != null) seated.add(third);
        for (var color : COLORS) if (seated.size() < players && !seated.contains(color)) seated.add(color);
        seated.sort(Comparator.naturalOrder());
        return new Case(board, List.copyOf(seated), a, b, third, null, initiatorControl, victimControl,
                thirdControl, null, othersControl, sixes, victimSkip, nested, timeout);
    }

    // ------------------------------------------------------------------------------------------------ the driver

    private Outcome run(Case c, Path directory) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Drives the production GameController and its Swing dialogs");
        Files.createDirectories(directory);
        var outcome = new AtomicReference<Outcome>();
        var failure = new AtomicReference<Throwable>();
        SwingUtilities.invokeAndWait(() -> {
            // Test windows must not take the desktop focus from the person using the computer.
            AWTEventListener quiet = event -> {
                if (event instanceof HierarchyEvent change
                        && (change.getChangeFlags() & HierarchyEvent.DISPLAYABILITY_CHANGED) != 0
                        && change.getChanged() instanceof Window window && window.isDisplayable()) {
                    window.setAutoRequestFocus(false);
                    window.setFocusableWindowState(false);
                }
            };
            Toolkit.getDefaultToolkit().addAWTEventListener(quiet, AWTEvent.HIERARCHY_EVENT_MASK);
            Theme.install();
            var frame = new GameFrame();
            Match match = null;
            try {
                match = new Match(c, frame, directory);
                outcome.set(match.play());
            } catch (Throwable error) {
                failure.set(error);
            } finally {
                frame.showMainMenu();
                if (match != null) match.close();
                frame.dispose();
                Toolkit.getDefaultToolkit().removeAWTEventListener(quiet);
            }
        });
        if (failure.get() instanceof Error error) throw error;
        if (failure.get() instanceof Exception error) throw error;
        return outcome.get();
    }

    private final class Match {
        final Case c;
        final GameFrame frame;
        final GameController controller;
        final GameSession game;
        final Map<PlayerColor, AiLevel> controls = new EnumMap<>(PlayerColor.class);
        final Script dice = new Script();
        final Timer aiDelay;
        final Timer pump = new Timer(10, event -> pump());
        final Piece a, b, third, fourth;
        final int landing;
        final int turnBefore;
        final Set<PlayerColor> skipsBefore;
        final List<String> trace = new ArrayList<>();
        final List<String> rolls = new ArrayList<>();
        final List<String> notices = new ArrayList<>();
        final List<String> questions = new ArrayList<>();
        final Map<JDialog, Long> opened = new IdentityHashMap<>();
        final Set<JDialog> answered = Collections.newSetFromMap(new IdentityHashMap<>());
        AssertionError dialogFailure;

        Match(Case c, GameFrame frame, Path directory) throws ReflectiveOperationException {
            this.c = c;
            this.frame = frame;
            Board base = ENGINE.start(c.board(), List.of("Red", "Green", "Yellow", "Blue")).board();
            var cells = new HashMap<String, Board.Cell>();
            for (var cell : base.cells()) cells.put(cell.id(), special(cell) ? withSymbol(cell, "", "") : cell);
            landing = START + (c.sixes() > 0 ? 6 : 3);
            mark(cells, base, c.initiator(), landing, "surprise");
            mark(cells, base, c.victim(), VICTIM_LANDING, c.nested() == Nested.QUESTION ? "question" : "surprise");
            if (c.nested() == Nested.DEPTH_TWO_INITIATOR || c.nested() == Nested.FINISH_INITIATOR_DEPTH_TWO) {
                mark(cells, base, c.initiator(), landing - NESTED_BACK, "surprise");
            }
            if (c.nested() == Nested.DEPTH_TWO_THIRD || c.nested() == Nested.DEPTH_THREE) {
                mark(cells, base, c.third(), THIRD_LANDING, "surprise");
            }
            if (c.nested() == Nested.DEPTH_THREE) mark(cells, base, c.fourth(), FOURTH_LANDING, "surprise");

            game = new GameSession(base.withCells(cells),
                    c.seated().stream().map(color -> new Player(color.label(), color)).toList());
            game.currentPlayer(c.seated().indexOf(c.initiator()));
            assertEquals(GameSession.Phase.ROLL, game.phase());
            a = piece(c.initiator(), c.nested() == Nested.FINISH_INITIATOR_DEPTH_TWO);
            b = piece(c.victim(), c.nested() == Nested.FINISH_VICTIM);
            a.place(game.board(), START);
            b.place(game.board(), VICTIM);
            boolean thirdPlays = c.nested() == Nested.DEPTH_TWO_THIRD || c.nested() == Nested.DEPTH_THREE;
            third = thirdPlays ? game.findPlayer(c.third()).pieces().get(0) : null;
            if (third != null) third.place(game.board(), THIRD);
            fourth = c.nested() == Nested.DEPTH_THREE ? game.findPlayer(c.fourth()).pieces().get(0) : null;
            if (fourth != null) fourth.place(game.board(), FOURTH);
            var squares = new ArrayList<String>();
            for (int index : new int[]{START, landing, landing - NESTED_BACK, landing - NESTED_BACK + ULTRA_STEPS}) {
                squares.add(base.path(c.initiator()).get(index));
            }
            for (int index : new int[]{VICTIM, VICTIM_LANDING, VICTIM_LANDING + ULTRA_STEPS, VICTIM_LANDING - 3}) {
                squares.add(base.path(c.victim()).get(index));
            }
            if (third != null) {
                for (int index : new int[]{THIRD, THIRD_LANDING, THIRD_LANDING + ULTRA_STEPS}) {
                    squares.add(base.path(c.third()).get(index));
                }
            }
            if (fourth != null) {
                for (int index : new int[]{FOURTH, FOURTH_LANDING, FOURTH_LANDING + ULTRA_STEPS}) {
                    squares.add(base.path(c.fourth()).get(index));
                }
            }
            assertEquals(squares.size(), new HashSet<>(squares).size(), "Fixture squares overlap: " + squares);

            // A's turn up to the Opponent Backward choice, as the controller would have run it.
            if (c.victimSkip()) game.applyTurnLoss(c.victim());
            if (c.sixes() > 0) game.consecutiveSixes(c.sixes() - 1);
            var roll = ENGINE.roll(game, new Script(c.sixes() > 0 ? 5 : 2, 1));     // regular 6 or 3, special x1
            assertEquals(landing - START, roll.movement());
            ENGINE.move(game, a.id());
            assertEquals(landing, a.pathIndex());
            var choice = ENGINE.beginOpponentBackward(game, a.id(), new Script(4));    // die 5
            var expectedTargets = new HashSet<>(Set.of(b.id()));
            if (third != null) expectedTargets.add(third.id());
            if (fourth != null) expectedTargets.add(fourth.id());
            assertEquals(expectedTargets, choice.targets());
            assertEquals(c.sixes(), game.consecutiveSixes());
            assertEquals(c.sixes() > 0 ? 1 : 0, game.pendingExtraRolls());
            skipsBefore = skips();
            turnBefore = game.turn();

            for (var color : c.seated()) controls.put(color, c.controlOf(color));
            controller = new GameController(frame, ENGINE, new HistoryRepository(directory.resolve("history.csv")),
                    dice);
            frame.addNotify();
            aiDelay = (Timer) field(controller, "aiDelay");
            // AI turns run only when this test fires the controller's own AI callback.
            aiDelay.stop();
            aiDelay.setInitialDelay(Integer.MAX_VALUE);
            aiDelay.setDelay(Integer.MAX_VALUE);
            @SuppressWarnings("unchecked")
            var roles = (Map<PlayerColor, AiLevel>) field(controller, "playerControls");
            roles.clear();
            roles.putAll(controls);
            ((Random) field(controller, "aiRandom")).setSeed(AI_SEED);
            set(controller, "session", game);
            set(controller, "recorder", new ReplayRecorder(game, roles));
            set(controller, "questions", new QuestionBank(new Random(1), List.of(
                    question(Difficulty.EASY), question(Difficulty.MEDIUM), question(Difficulty.HARD))));
            set(controller, "matchSaved", false);
            frame.setPlayerControls(roles);
            call("observeSession");
            frame.setOpponentSelectionIds(choice.targets());
            frame.showGame();
            frame.render(game);
            dice.load(script(c.nested()));
            pump.start();
        }

        Outcome play() throws ReflectiveOperationException {
            int guard = 0;
            while (game.phase() != GameSession.Phase.FINISHED
                    && (game.hasTemporaryEffectPlayer() || game.pendingOpponentBackwardSelection().isPresent())) {
                assertTrue(++guard <= 12, () -> "The chain did not settle: " + trace + " in " + c);
                step();
            }
            checkDialogs();
            assertTrue(dice.used(), () -> "Scripted draws left over: " + dice.values + " in " + c);
            assertEquals(expectedTrace(c.nested()), trace, () -> "Decision owners in " + c);
            verifyResult();
            verifyReplay();
            return new Outcome(List.copyOf(trace), role(game.current().color()), game.phase(),
                    game.consecutiveSixes(), game.pendingExtraRolls(), game.turn() - turnBefore, pieces(),
                    List.copyOf(rolls), List.copyOf(notices));
        }

        /** One decision of the nested chain, made by its owner and refused to everybody else. */
        void step() throws ReflectiveOperationException {
            PlayerColor owner = game.current().color();
            int depth = game.temporaryEffectDepth();
            AiLevel expected = controls.getOrDefault(owner, AiLevel.HUMAN);
            String kind = kind();
            String where = role(owner) + "@" + depth + ":" + kind + " (" + owner + ") in " + c;
            assertEquals(expected, call("activeControl"), "Control of " + where);
            assertEquals(expected.automated(), (boolean) call("readyForAi"), "AI scheduling for " + where);
            trace.add(role(owner) + "@" + depth + ":" + kind);
            if (kind.equals("roll")) rolls.add(role(owner));
            var before = snapshot();
            if (expected.automated()) {
                humanInput(kind);
                controller.timeOut();
                checkDialogs();
                assertEquals(before, snapshot(), "A player click or the turn timer acted for the AI owner at " + where);
                aiCallback();
            } else {
                aiCallback();
                checkDialogs();
                assertEquals(before, snapshot(), "An AI callback acted for the human owner at " + where);
                if (c.timeout() && !kind.equals("select-opponent")) controller.timeOut();
                else humanInput(kind);
            }
            checkDialogs();
            assertNotEquals(before, snapshot(), "The owner's own action was not accepted at " + where);
        }

        String kind() {
            if (game.pendingOpponentBackwardSelection().isPresent()) return "select-opponent";
            if (game.phase() == GameSession.Phase.ROLL) return "roll";
            return game.legalPieceIds().isEmpty() ? "pass" : "move";
        }

        void humanInput(String kind) {
            switch (kind) {
                case "select-opponent" -> controller.selectPiece(target());
                case "roll" -> controller.roll();
                case "move" -> controller.selectPiece(game.legalPieceIds().iterator().next());
                default -> controller.pass();
            }
        }

        /** A human's target along the chain: A sends B back, B sends C (else A) back, C sends D back. */
        String target() {
            var targets = game.pendingOpponentBackwardSelection().orElseThrow().targets();
            PlayerColor owner = game.current().color();
            Piece wanted = owner == c.initiator() ? b
                    : owner == c.victim() ? (third != null ? third : a)
                    : owner == c.third() ? fourth : null;
            if (wanted != null && targets.contains(wanted.id())) return wanted.id();
            return targets.iterator().next();
        }

        /** The controller's scheduled AI callback, fired the way its Swing timer fires it. */
        void aiCallback() {
            for (var listener : aiDelay.getActionListeners()) {
                listener.actionPerformed(new ActionEvent(aiDelay, ActionEvent.ACTION_PERFORMED, "AI callback"));
            }
        }

        List<Object> snapshot() {
            return List.of(game.events().size(), game.phase(), game.temporaryEffectDepth(), game.current().color(),
                    String.valueOf(game.dice()), game.pendingOpponentBackwardSelection().isPresent(), pieces());
        }

        void verifyResult() throws ReflectiveOperationException {
            assertEquals(0, game.temporaryEffectDepth(), "A nested effect stayed open");
            assertFalse(game.pendingOpponentBackwardSelection().isPresent());
            if (c.nested() == Nested.FINISH_VICTIM || c.nested() == Nested.FINISH_INITIATOR_DEPTH_TWO) {
                assertEquals(GameSession.Phase.FINISHED, game.phase());
                assertEquals(c.nested() == Nested.FINISH_VICTIM ? c.victim() : c.initiator(), game.ranking().get(0));
                assertTrue((boolean) field(controller, "matchSaved"), "The finished match was not saved");
                assertTrue(notices.contains("final"), "The final rankings were not shown");
                var before = snapshot();
                aiCallback();
                controller.roll();
                controller.timeOut();
                assertEquals(before, snapshot(), "A finished match resumed the suspended turn");
                return;
            }
            switch (c.nested()) {
                case ULTRABOOST -> track(b, VICTIM_LANDING + ULTRA_STEPS);
                case DIRECT_FINISH -> assertEquals(Piece.State.FINISHED, b.state());
                case RETURN_TO_CASTLE -> assertEquals(Piece.State.CASTLE, b.state());
                case BACKWARD_THREE -> track(b, VICTIM_LANDING - 3);
                case LOSE_NEXT_TURN -> track(b, VICTIM_LANDING);
                case QUESTION -> {
                    assertEquals(Piece.State.TRACK, b.state());
                    assertNotEquals(VICTIM_LANDING, b.pathIndex(), "The answered question did not move the piece");
                }
                case OPPONENT_BACKWARD -> {
                    track(b, VICTIM_LANDING);
                    track(a, landing - NESTED_BACK);
                }
                case DEPTH_TWO_INITIATOR -> {
                    track(b, VICTIM_LANDING);
                    track(a, landing - NESTED_BACK + ULTRA_STEPS);
                }
                case DEPTH_TWO_THIRD -> {
                    track(b, VICTIM_LANDING);
                    track(a, landing);
                    track(third, THIRD_LANDING + ULTRA_STEPS);
                }
                case DEPTH_THREE -> {
                    track(b, VICTIM_LANDING);
                    track(third, THIRD_LANDING);
                    track(fourth, FOURTH_LANDING + ULTRA_STEPS);
                }
                default -> fail("Unexpected nested case " + c.nested());
            }
            if (c.nested() != Nested.OPPONENT_BACKWARD && c.nested() != Nested.DEPTH_TWO_INITIATOR) {
                track(a, landing);                          // the initiator's move stays as it was
            }
            assertEquals(c.nested() == Nested.QUESTION
                            ? List.of(c.victim() + ":" + (c.victimControl().automated() ? 0 : 4)) : List.of(),
                    questions, "Who answered the question (owner:enabled choices)");

            // The suspended turn: the nested effect is not a regular turn of anybody.
            var skips = EnumSet.noneOf(PlayerColor.class);
            skips.addAll(skipsBefore);
            if (c.nested() == Nested.LOSE_NEXT_TURN) skips.add(c.victim());
            PlayerColor next = c.sixes() > 0 ? c.initiator() : advance(c.seated(), c.initiator(), skips);
            assertEquals(next, game.current().color(), "Who plays after the nested effect in " + c);
            assertEquals(GameSession.Phase.ROLL, game.phase());
            assertEquals(c.sixes(), game.consecutiveSixes(), "Six counter after the nested effect in " + c);
            assertEquals(0, game.pendingExtraRolls(), "Earned rolls after the nested effect in " + c);
            assertEquals(c.sixes() > 0 ? 0 : 1, game.turn() - turnBefore, "Regular turns started in " + c);
            assertEquals(skips, skips(), "Pending Lose Next Turn penalties in " + c);
            assertEquals(controls.get(next), call("activeControl"), "Control after the nested effect in " + c);
            if (!controls.get(next).automated()) {
                var before = snapshot();
                aiCallback();
                assertEquals(before, snapshot(), "A late AI callback acted for the next human player in " + c);
            }
        }

        void verifyReplay() throws ReflectiveOperationException {
            @SuppressWarnings("unchecked")
            var frames = (List<Replay.Frame>) field(field(controller, "recorder"), "frames");
            assertEquals(rolls, frames.stream().filter(frame -> frame.kind() == Replay.Kind.ROLL)
                    .map(frame -> role(c.seated().get(frame.currentPlayer()))).toList(), "Recorded rolls in " + c);
            var last = frames.get(frames.size() - 1);
            if (game.phase() == GameSession.Phase.FINISHED) {
                assertEquals(Replay.Kind.FINISH, last.kind());
                return;
            }
            assertEquals(game.currentIndex(), last.currentPlayer(), "Replay player after the chain in " + c);
            assertEquals(game.phase(), last.phase());
            assertEquals(game.consecutiveSixes(), last.sixes());
            assertEquals(game.pendingExtraRolls(), last.extraRolls());
        }

        void track(Piece piece, int index) {
            assertEquals(Piece.State.TRACK, piece.state(), piece.id() + " in " + c);
            assertEquals(index, piece.pathIndex(), piece.id() + " in " + c);
        }

        Piece piece(PlayerColor color, boolean last) {
            var pieces = game.findPlayer(color).pieces();
            if (!last) return pieces.get(0);
            int end = game.board().path(color).size() - 1;
            for (int k = 0; k < 3; k++) pieces.get(k).place(game.board(), end);
            return pieces.get(3);
        }

        Set<PlayerColor> skips() {
            var result = EnumSet.noneOf(PlayerColor.class);
            for (var color : c.seated()) if (game.hasSkippedTurn(color)) result.add(color);
            return result;
        }

        String role(PlayerColor color) {
            if (color == c.initiator()) return "A";
            if (color == c.victim()) return "B";
            if (color == c.third()) return "C";
            if (color == c.fourth()) return "D";
            return "other";
        }

        String pieces() {
            return "A " + a.state() + "@" + a.pathIndex() + ", B " + b.state() + "@" + b.pathIndex()
                    + (third == null ? "" : ", C " + third.state() + "@" + third.pathIndex())
                    + (fourth == null ? "" : ", D " + fourth.state() + "@" + fourth.pathIndex());
        }

        /** Closes surprise and final-ranking dialogs, answers a human's question and fails on anything else. */
        void pump() {
            for (Window window : Window.getWindows()) {
                if (!(window instanceof JDialog dialog) || !dialog.isShowing()) continue;
                try {
                    long first = opened.computeIfAbsent(dialog, ignored -> System.nanoTime());
                    if (System.nanoTime() - first > 8_000_000_000L) {
                        throw new AssertionError("Dialog did not close: " + dialog.getTitle() + " " + text(dialog));
                    }
                    var choices = components(dialog, JRadioButton.class);
                    if (choices.size() == 4) {
                        answer(dialog, choices);
                        continue;
                    }
                    var show = components(dialog, JButton.class).stream()
                            .filter(button -> Messages.get("SHOW QUESTION").equals(button.getText())).findFirst();
                    if (show.isPresent()) {
                        show.get().doClick(0);
                        continue;
                    }
                    String title = String.valueOf(dialog.getTitle());
                    if (titled(title, "SURPRISE EFFECT")) {
                        notices.add(role(game.current().color()) + "@" + game.temporaryEffectDepth());
                    } else if (titled(title, "CHEETAH LUDO  •  FINAL RANKINGS")) {
                        notices.add("final");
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

        /** Records who the question was shown to; a human owner picks the first choice and continues. */
        void answer(JDialog dialog, List<JRadioButton> choices) {
            if (answered.contains(dialog)) return;
            answered.add(dialog);
            long enabled = choices.stream().filter(Component::isEnabled).count();
            questions.add(game.current().color() + ":" + enabled);
            if (enabled == 0) return;                       // an AI owner answers by itself
            choices.get(0).doClick(0);
            var submit = components(dialog, JButton.class).stream()
                    .filter(button -> button.getText().equals(Messages.get("CHECK ANSWER")))
                    .findFirst().orElseThrow();
            submit.doClick(0);
            submit.doClick(0);
        }

        void checkDialogs() {
            if (dialogFailure != null) throw dialogFailure;
        }

        void close() {
            pump.stop();
            if (aiDelay != null) aiDelay.stop();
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
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static List<String> expectedTrace(Nested nested) {
        return switch (nested) {
            case ULTRABOOST -> List.of("A@0:select-opponent", "B@1:roll", "B@1:move");
            case OPPONENT_BACKWARD, FINISH_INITIATOR_DEPTH_TWO -> List.of("A@0:select-opponent", "B@1:select-opponent");
            case DEPTH_TWO_INITIATOR -> List.of("A@0:select-opponent", "B@1:select-opponent", "A@2:roll", "A@2:move");
            case DEPTH_TWO_THIRD -> List.of("A@0:select-opponent", "B@1:select-opponent", "C@2:roll", "C@2:move");
            case DEPTH_THREE -> List.of("A@0:select-opponent", "B@1:select-opponent", "C@2:select-opponent",
                    "D@3:roll", "D@3:move");
            default -> List.of("A@0:select-opponent");
        };
    }

    /** The controller's draws after A's choice: surprise outcomes, nested Opponent Backward dice, UltraBoost rolls. */
    private static int[] script(Nested nested) {
        return switch (nested) {
            case ULTRABOOST -> new int[]{DRAW_ULTRABOOST, 1, 2};
            case DIRECT_FINISH, FINISH_VICTIM -> new int[]{DRAW_DIRECT_FINISH};
            case OPPONENT_BACKWARD -> new int[]{DRAW_OPPONENT_BACKWARD, 2};
            case RETURN_TO_CASTLE -> new int[]{DRAW_RETURN_TO_CASTLE};
            case BACKWARD_THREE -> new int[]{DRAW_BACKWARD_THREE};
            case LOSE_NEXT_TURN -> new int[]{DRAW_LOSE_NEXT_TURN};
            case QUESTION -> new int[]{};
            case DEPTH_TWO_INITIATOR, DEPTH_TWO_THIRD -> new int[]{DRAW_OPPONENT_BACKWARD, 2, DRAW_ULTRABOOST, 1, 2};
            case DEPTH_THREE -> new int[]{DRAW_OPPONENT_BACKWARD, 2, DRAW_OPPONENT_BACKWARD, 2, DRAW_ULTRABOOST, 1, 2};
            case FINISH_INITIATOR_DEPTH_TWO -> new int[]{DRAW_OPPONENT_BACKWARD, 2, DRAW_DIRECT_FINISH};
        };
    }

    /** Independent of the engine: clockwise from a player, each pending penalty forfeits one turn. */
    private static PlayerColor advance(List<PlayerColor> seated, PlayerColor from, Set<PlayerColor> skips) {
        for (int offset = 1; offset <= 2 * COLORS.size(); offset++) {
            PlayerColor next = COLORS.get((from.ordinal() + offset) % COLORS.size());
            if (!seated.contains(next)) continue;
            if (skips.remove(next)) continue;
            return next;
        }
        throw new AssertionError("Nobody can play after " + from);
    }

    private static boolean special(Board.Cell cell) {
        return "question".equals(cell.symbol()) || "surprise".equals(cell.symbol());
    }

    private static void mark(Map<String, Board.Cell> cells, Board board, PlayerColor color, int index, String symbol) {
        String square = board.path(color).get(index);
        cells.put(square, withSymbol(cells.get(square), symbol, "question".equals(symbol) ? "green" : ""));
    }

    private static Board.Cell withSymbol(Board.Cell cell, String symbol, String color) {
        return new Board.Cell(cell.row(), cell.column(), cell.type(), cell.color(), symbol, cell.arrow(), color);
    }

    private static Question question(Difficulty difficulty) {
        return new Question("nested-" + difficulty, difficulty, "Fixture", "Pick a color",
                List.of("Red", "Blue", "Green", "Yellow"), 0, "Fixture explanation.");
    }

    private static boolean titled(String title, String key) {
        return title.equals(key) || title.equals(Messages.get(key));
    }

    private static String text(Container root) {
        return collect(root);
    }

    private static String collect(Component root) {
        var parts = new ArrayList<String>();
        if (root instanceof JLabel label && label.getText() != null) parts.add(label.getText());
        if (root instanceof JTextComponent area && area.getText() != null) parts.add(area.getText());
        if (root instanceof Container container) {
            for (var child : container.getComponents()) {
                String nested = collect(child);
                if (!nested.isEmpty()) parts.add(nested);
            }
        }
        return parts.stream().collect(Collectors.joining(" | "));
    }

    private static <T> List<T> components(Component root, Class<T> type) {
        var result = new ArrayList<T>();
        if (type.isInstance(root)) result.add(type.cast(root));
        if (root instanceof Container container) {
            for (var child : container.getComponents()) result.addAll(components(child, type));
        }
        return result;
    }

    private static Object field(Object target, String name) throws ReflectiveOperationException {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void set(Object target, String name, Object value) throws ReflectiveOperationException {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    /** A dice and surprise source that returns exactly the scripted values and fails on any other draw. */
    private static final class Script extends Random {
        private final Deque<Integer> values = new ArrayDeque<>();

        Script(int... values) {
            load(values);
        }

        void load(int... next) {
            values.clear();
            for (int value : next) values.add(value);
        }

        boolean used() {
            return values.isEmpty();
        }

        @Override public int nextInt(int bound) {
            Integer value = values.poll();
            if (value == null) throw new AssertionError("Unscripted random draw with bound " + bound);
            if (value < 0 || value >= bound) throw new AssertionError("Scripted " + value + " is outside " + bound);
            return value;
        }
    }
}
