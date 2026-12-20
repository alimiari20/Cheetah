package model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.Set;

import static model.GameSession.Phase.FINISHED;
import static model.GameSession.Phase.ROLL;
import static model.Piece.State.CASTLE;
import static model.PlayerColor.BLUE;
import static model.PlayerColor.GREEN;
import static model.PlayerColor.RED;
import static model.SurpriseOutcome.LOSE_NEXT_TURN;
import static model.SurpriseOutcome.RETURN_TO_CASTLE;
import static model.SurpriseOutcome.ULTRABOOST;
import static org.junit.jupiter.api.Assertions.*;

/** Iteration 3, section 2(c): unit tests for GameEngine, JU-RK-01 to JU-RK-15. Developer: Raghad Kabiya. */
class RaghadKabiyaGameEngineTest {
    private GameEngine engine;

    /** Fixture (JUnit 5 equivalent of JUnit 4 @Before): a fresh engine before every test. */
    @BeforeEach
    void setUp() {
        engine = new GameEngine(new BoardRepository());
    }

    @Test
    @DisplayName("JU-RK-01: A normal move captures only at its destination")
    void capturesAtDestinationButNotOnTheWay() {
        var game = start(Difficulty.EASY, RED, BLUE);
        var mover = place(game, "red-0", "R7-C10", 31);
        var passed = place(game, "blue-0", "R7-C11", 45);
        var victim = place(game, "blue-1", "R7-C12", 46);
        assertFalse(game.board().isSafe("R7-C12"));

        roll(game, 2);
        var move = engine.move(game, mover.id());

        assertEquals(2, move.steps());
        assertEquals("R7-C12", mover.squareId(game.board()));
        assertEquals(List.of("Blue's 2"), move.captures());
        assertEquals("R7-C11", passed.squareId(game.board()));
        assertEquals(CASTLE, victim.state());
        assertEquals("R11-C13", victim.squareId(game.board()));
    }

    @Test
    @DisplayName("JU-RK-02: A finishing six cannot produce another roll after game over")
    void terminalSixPreventsFurtherRolls() {
        var game = start(Difficulty.EASY, RED, BLUE);
        var last = stageRedOneSixFromFinishing(game);

        roll(game, 6);
        assertEquals(1, game.pendingExtraRolls());
        assertTrue(engine.move(game, last.id()).finished());
        assertEquals(FINISHED, game.phase());
        assertEquals(List.of(RED, BLUE), game.ranking());
        int turn = game.turn();
        var events = List.copyOf(game.events());
        engine.completeMove(game);
        assertThrows(IllegalStateException.class, () -> roll(game, 1));

        assertEquals(FINISHED, game.phase());
        assertEquals(turn, game.turn());
        assertEquals(events, game.events());
        assertEquals(List.of(RED, BLUE), game.ranking());
        assertEquals("R9-C8", last.squareId(game.board()));
    }

    @Test
    @DisplayName("JU-RK-03: An exact finish does not exclude another full home-lane move")
    void shorterHomeMoveRemainsSelectableAlongsideExactFinish() {
        var game = start(Difficulty.EASY, RED, BLUE);
        var exact = place(game, "red-0", "R11-C8", 54);
        var shorter = place(game, "red-1", "R12-C8", 53);

        roll(game, 2);
        assertEquals(Set.of(exact.id(), shorter.id()), game.legalPieceIds());
        var move = engine.move(game, shorter.id());

        assertEquals(2, move.steps());
        assertFalse(move.finished());
        assertEquals("R10-C8", shorter.squareId(game.board()));
        assertEquals("R11-C8", exact.squareId(game.board()));
        assertEquals(0, game.findPlayer(RED).finishedCount());
    }

    @Test
    @DisplayName("JU-RK-04: A starting-square block remains after a third piece leaves")
    void blockOfThreeRemainsABlockAfterOneLeaves() {
        var game = start(Difficulty.EASY, RED, BLUE);
        for (int i = 0; i < 3; i++) {
            place(game, "red-" + i, "R14-C7", 0);
        }
        var blue = place(game, "blue-0", "R15-C7", 12);
        assertEquals("R14-C7", blue.route(game.board()).get(13));
        assertTrue(game.board().isSafe("R14-C7"));

        roll(game, 1);
        assertEquals("R13-C7", engine.move(game, "red-0").squareId());
        engine.completeMove(game);
        assertEquals(BLUE, game.current().color());
        roll(game, 1);

        assertTrue(game.legalPieceIds().isEmpty());
        assertEquals("R15-C7", blue.squareId(game.board()));
        assertEquals("R14-C7", game.findPiece("red-1").squareId(game.board()));
        assertEquals("R14-C7", game.findPiece("red-2").squareId(game.board()));
    }

    @Test
    @DisplayName("JU-RK-05: A truncated move captures at the actual landing square")
    void capturesBeforeBlockWhenNoFullMoveExists() {
        var game = start(Difficulty.EASY, RED, BLUE, GREEN);
        var mover = place(game, "red-0", "R7-C10", 31);
        var victim = place(game, "green-0", "R7-C12", 20);
        var blockerA = place(game, "blue-0", "R7-C13", 47);
        var blockerB = place(game, "blue-1", "R7-C13", 47);
        assertFalse(game.board().isSafe("R7-C12"));
        assertEquals("R7-C14", mover.route(game.board()).get(35));

        roll(game, 4);
        assertEquals(Set.of(mover.id()), game.legalPieceIds());
        var move = engine.move(game, mover.id());

        assertEquals(2, move.steps());
        assertEquals("R7-C12", mover.squareId(game.board()));
        assertEquals(List.of("Green's 1"), move.captures());
        assertEquals(CASTLE, victim.state());
        assertEquals("R7-C13", blockerA.squareId(game.board()));
        assertEquals("R7-C13", blockerB.squareId(game.board()));
    }

    @Test
    @DisplayName("JU-RK-06: Return to Castle affects only the surprise trigger")
    void returnToCastlePreservesOpponentOnProtectedSurprise() {
        var game = start(Difficulty.MEDIUM, RED, BLUE);
        var trigger = place(game, "red-0", "R10-C17", 25);
        var other = place(game, "blue-0", "R11-C17", 42);
        assertSurprise(game, "R11-C17");

        roll(game, 1, 2);
        var move = engine.move(game, trigger.id());
        assertEquals("R11-C17", move.squareId());
        assertTrue(move.captures().isEmpty());
        assertEquals("R11-C17", other.squareId(game.board()));
        var effect = engine.applySurprise(game, trigger.id(), RETURN_TO_CASTLE, new Random(0));

        assertEquals(RETURN_TO_CASTLE, effect.outcome());
        assertEquals(CASTLE, trigger.state());
        assertEquals("R3-C3", trigger.squareId(game.board()));
        assertEquals("R11-C17", other.squareId(game.board()));
    }

    @Test
    @DisplayName("JU-RK-07: A forced retreat captures relative to the moving opponent")
    void opponentBackwardCapturesThirdPlayersPiece() {
        var game = start(Difficulty.MEDIUM, RED, BLUE, GREEN);
        var trigger = place(game, "red-0", "R10-C17", 25);
        var target = place(game, "blue-0", "R1-C9", 24);
        var victim = place(game, "green-0", "R1-C6", 53);
        assertSurprise(game, "R11-C17");
        assertFalse(game.board().isSafe("R1-C6"));
        assertEquals("R1-C6", target.route(game.board()).get(21));

        roll(game, 1, 2);
        engine.move(game, trigger.id());
        var choice = engine.beginOpponentBackward(game, trigger.id(), faces(5));
        assertEquals(5, choice.die());
        assertTrue(choice.targets().contains(target.id()));
        var move = engine.applyOpponentBackward(game, target.id());

        assertEquals(-3, move.steps());
        assertEquals("R1-C6", target.squareId(game.board()));
        assertEquals(List.of("Green's 1"), move.captures());
        assertEquals(CASTLE, victim.state());
        assertEquals("R11-C17", trigger.squareId(game.board()));
    }

    @Test
    @DisplayName("JU-RK-08: A nonterminal finishing six hands play to the next player")
    void finishingPlayerCannotSpendSixBonusInAnActiveMatch() {
        var game = start(Difficulty.EASY, RED, BLUE, GREEN);
        var last = stageRedOneSixFromFinishing(game);

        roll(game, 6);
        assertEquals(1, game.pendingExtraRolls());
        assertTrue(engine.move(game, last.id()).finished());
        assertEquals(List.of(RED), game.ranking());
        assertNotEquals(FINISHED, game.phase());
        engine.completeMove(game);

        assertEquals(ROLL, game.phase());
        assertEquals(GREEN, game.current().color());
        assertEquals(2, game.turn());
        assertEquals(0, game.pendingExtraRolls());
        assertEquals(List.of(RED), game.ranking());
        assertEquals(List.of(4L, 0L, 0L), finishedCounts(game));
    }

    @Test
    @DisplayName("JU-RK-09: A legal chain earning two rolls loses exactly one")
    void lossCancelsOneOfTwoEarnedRollsWithoutSkippingNextTurn() {
        var game = start(Difficulty.MEDIUM, RED, BLUE);
        var first = place(game, "red-0", "R5-C17", 20);
        var second = place(game, "red-1", "R16-C17", 31);
        assertSurprise(game, "R11-C17");
        assertSurprise(game, "R17-C12");

        roll(game, 6, 2);
        assertEquals("R11-C17", engine.move(game, first.id()).squareId());
        engine.applySurprise(game, first.id(), ULTRABOOST, new Random(0));
        engine.completeMove(game);
        assertTrue(roll(game, 6, 2).ultraBoost());
        assertEquals("R17-C12", engine.move(game, second.id()).squareId());
        assertEquals(2, game.pendingExtraRolls());
        assertEquals(1, game.consecutiveSixes());

        engine.applySurprise(game, second.id(), LOSE_NEXT_TURN, new Random(0));
        assertEquals(1, game.pendingExtraRolls());
        engine.completeMove(game);
        assertEquals(RED, game.current().color());
        assertFalse(roll(game, 1, 1).ultraBoost());
        engine.pass(game);
        assertEquals(BLUE, game.current().color());
        roll(game, 1, 1);
        engine.pass(game);

        assertEquals(RED, game.current().color());
        assertEquals(3, game.turn());
        assertEquals(ROLL, game.phase());
        assertEquals(0, game.pendingExtraRolls());
    }

    @Test
    @DisplayName("JU-RK-10: Ranking follows completion order, not seating order")
    void ranksPlayersInTheOrderTheyFinish() {
        var game = start(Difficulty.EASY, RED, BLUE, GREEN);
        var red = stageOneAwayFromFinishing(game, RED, 6);
        var blue = stageOneAwayFromFinishing(game, BLUE, 1);

        roll(game, 1);                       // red moves to 5 away
        engine.move(game, red.id());
        engine.completeMove(game);
        roll(game, 1);                       // green has no legal move
        engine.pass(game);
        roll(game, 1);                       // blue finishes first
        assertTrue(engine.move(game, blue.id()).finished());
        engine.completeMove(game);
        assertEquals(List.of(BLUE), game.ranking());
        assertNotEquals(FINISHED, game.phase());

        roll(game, 5);                       // red finishes second
        assertTrue(engine.move(game, red.id()).finished());

        assertEquals(FINISHED, game.phase());
        assertEquals(List.of(BLUE, RED, GREEN), game.ranking());
    }

    @Test
    @DisplayName("JU-RK-11: Moving a piece that is not a legal choice is rejected")
    void rejectsMovingAPieceThatIsNotLegal() {
        var game = start(Difficulty.EASY, RED, BLUE);
        var red = place(game, "red-0", "R7-C10", 31);
        roll(game, 2);
        assertEquals(Set.of(red.id()), game.legalPieceIds());

        var error = assertThrows(IllegalArgumentException.class, () -> engine.move(game, "blue-0"));

        assertEquals("Not a legal move: blue-0", error.getMessage());
        assertEquals("R7-C10", red.squareId(game.board()));
        assertEquals(RED, game.current().color());
    }

    @Test
    @DisplayName("JU-RK-12: Rolling again before moving is rejected")
    void rejectsASecondRollBeforeTheMove() {
        var game = start(Difficulty.EASY, RED, BLUE);
        place(game, "red-0", "R7-C10", 31);
        roll(game, 2);
        var phase = game.phase();

        assertThrows(IllegalStateException.class, () -> roll(game, 3));

        assertEquals(phase, game.phase());
        assertEquals(RED, game.current().color());
    }

    @Test
    @DisplayName("JU-RK-13: Passing is rejected while a legal move exists")
    void rejectsPassingWhenALegalMoveExists() {
        var game = start(Difficulty.EASY, RED, BLUE);
        var red = place(game, "red-0", "R7-C10", 31);
        roll(game, 2);

        var error = assertThrows(IllegalStateException.class, () -> engine.pass(game));

        assertEquals("Select a legal piece instead of passing", error.getMessage());
        assertEquals(Set.of(red.id()), game.legalPieceIds());
    }

    @Test
    @DisplayName("JU-RK-14: A game with fewer than two players cannot start")
    void rejectsAGameWithOnePlayer() {
        var error = assertThrows(IllegalArgumentException.class, () -> engine.startNewGame(
                Difficulty.EASY, List.of("Red"), 0, List.of(RED), new Random(1)));

        assertEquals("Choose 2 to 4 players", error.getMessage());
    }

    @Test
    @DisplayName("JU-RK-15: Two players cannot share a color")
    void rejectsTwoPlayersWithTheSameColor() {
        var error = assertThrows(IllegalArgumentException.class, () -> engine.startNewGame(
                Difficulty.EASY, List.of("Red", "Other"), 0, List.of(RED, RED), new Random(1)));

        assertEquals("Each player must have a unique color", error.getMessage());
    }

    private GameSession start(Difficulty difficulty, PlayerColor... colors) {
        return engine.start(difficulty, List.of(colors).stream().map(PlayerColor::label).toList(),
                0, List.of(colors));
    }

    private static Piece place(GameSession game, String id, String square, int routeIndex) {
        var piece = game.findPiece(id);
        assertEquals(square, piece.route(game.board()).get(routeIndex));
        piece.place(game.board(), routeIndex);
        return piece;
    }

    private static void assertSurprise(GameSession game, String square) {
        assertEquals("surprise", game.board().cell(square).symbol());
        assertTrue(game.board().isSafe(square));
    }

    private static Piece stageRedOneSixFromFinishing(GameSession game) {
        for (int i = 0; i < 3; i++) {
            place(game, "red-" + i, "R9-C8", 56);
        }
        var last = place(game, "red-3", "R15-C8", 50);
        assertEquals(6, last.route(game.board()).size() - 1 - last.pathIndex());
        assertEquals(3, game.findPlayer(RED).finishedCount());
        assertTrue(game.ranking().isEmpty());
        return last;
    }

    /** Three pieces of the color are home; the fourth is the given number of steps from home. */
    private static Piece stageOneAwayFromFinishing(GameSession game, PlayerColor color, int steps) {
        String prefix = color.name().toLowerCase(java.util.Locale.ROOT) + "-";
        int home = game.findPiece(prefix + "0").route(game.board()).size() - 1;
        for (int i = 0; i < 3; i++) {
            game.findPiece(prefix + i).place(game.board(), home);
        }
        var last = game.findPiece(prefix + 3);
        last.place(game.board(), home - steps);
        return last;
    }

    private static List<Long> finishedCounts(GameSession game) {
        return game.players().stream().map(Player::finishedCount).toList();
    }

    private DiceRoll roll(GameSession game, int... results) {
        return engine.roll(game, faces(results));
    }

    private static Random faces(int... results) {
        return new Random(0) {
            private int index;

            @Override
            public int nextInt(int bound) {
                assertTrue(index < results.length, "Unexpected extra die draw");
                int face = results[index++];
                assertTrue(face >= 1 && face <= bound, "Scripted face must be on the die");
                return face - 1;
            }
        };
    }
}
