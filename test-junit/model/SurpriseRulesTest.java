package model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

/**
 * US10 - Surprise events (Iteration 2) - unit tests.
 * Written by Raghad Tarabeh as part of the V&V plan (SDP 7.2).
 * SRS 3.2.6.3.1 - 3.2.6.3.7.
 */
class SurpriseRulesTest {

    private final GameEngine engine = new GameEngine(new BoardRepository());

    /** A Random that returns fixed values, so every test can be repeated exactly. */
    private static final class FixedRandom extends Random {
        private final int[] values;
        private int index;
        FixedRandom(int... values) { this.values = values; }
        @Override public int nextInt(int bound) { return Math.floorMod(values[index++ % values.length], bound); }
    }

    private GameSession game() {
        return engine.start(Difficulty.EASY, List.of("Player 1", "Player 2"));
    }

    private Piece redOnSquare(GameSession session, int index) {
        Piece piece = session.findPiece("red-0");
        piece.place(session.board(), index);
        return piece;
    }

    /** SRS 3.2.6.3.1: the six outcomes have probabilities 10%, 10%, 10%, 30%, 30% and 10%. */
    @Test
    void outcomesFollowTheRequiredProbabilities() {
        Map<SurpriseOutcome, Integer> count = new EnumMap<>(SurpriseOutcome.class);
        for (int value = 0; value < 100; value++) {
            count.merge(SurpriseOutcome.draw(new FixedRandom(value)), 1, Integer::sum);
        }
        assertEquals(10, count.get(SurpriseOutcome.DIRECT_FINISH));
        assertEquals(10, count.get(SurpriseOutcome.OPPONENT_BACKWARD));
        assertEquals(10, count.get(SurpriseOutcome.RETURN_TO_CASTLE));
        assertEquals(30, count.get(SurpriseOutcome.BACKWARD_THREE));
        assertEquals(30, count.get(SurpriseOutcome.LOSE_NEXT_TURN));
        assertEquals(10, count.get(SurpriseOutcome.ULTRABOOST));
    }

    /** SRS 3.2.6.3.2: direct finish sends the piece straight to its final home square. */
    @Test
    void directFinishFinishesThePiece() {
        GameSession session = game();
        Piece piece = redOnSquare(session, 5);
        SurpriseFixture.apply(engine, session, piece.id(), SurpriseOutcome.DIRECT_FINISH, new FixedRandom(0));
        assertEquals(Piece.State.FINISHED, piece.state());
    }

    /** SRS 3.2.6.3.4: the piece returns to its castle. */
    @Test
    void returnToCastleSendsThePieceHome() {
        GameSession session = game();
        Piece piece = redOnSquare(session, 5);
        SurpriseFixture.apply(engine, session, piece.id(), SurpriseOutcome.RETURN_TO_CASTLE, new FixedRandom(0));
        assertEquals(Piece.State.CASTLE, piece.state());
    }

    /** SRS 3.2.6.3.5: the piece moves back three squares. */
    @Test
    void backwardThreeMovesThreeSquaresBack() {
        GameSession session = game();
        Piece piece = redOnSquare(session, 9);
        SurpriseFixture.apply(engine, session, piece.id(), SurpriseOutcome.BACKWARD_THREE, new FixedRandom(0));
        assertEquals(6, piece.pathIndex());
    }

    /** SRS 3.2.5.3.5: backward movement from a surprise stops on the start square. */
    @Test
    void backwardThreeStopsOnTheStartSquare() {
        GameSession session = game();
        Piece piece = redOnSquare(session, 2);
        SurpriseFixture.apply(engine, session, piece.id(), SurpriseOutcome.BACKWARD_THREE, new FixedRandom(0));
        assertEquals(0, piece.pathIndex());
        assertEquals(Piece.State.TRACK, piece.state());
    }

    /** SRS 3.2.6.3.3: the opponent piece moves back half the die result, rounded up. */
    @Test
    void opponentMovesBackHalfTheDieRoundedUp() {
        int[][] dieAndSteps = {{1, 1}, {2, 1}, {3, 2}, {4, 2}, {5, 3}, {6, 3}};
        for (int[] pair : dieAndSteps) {
            GameSession session = game();
            Piece green = session.findPiece("green-0");
            green.place(session.board(), 20);
            var command = SurpriseFixture.opponent(engine, session, green, pair[0]);
            command.execute();
            assertEquals(20 - pair[1], green.pathIndex(), "die " + pair[0]);
        }
    }

    /** SRS 3.2.6.3.6: the player loses exactly one next turn. */
    @Test
    void loseNextTurnSkipsExactlyOneTurn() {
        GameSession session = game();
        Piece piece = redOnSquare(session, 1);
        SurpriseFixture.apply(engine, session, piece.id(), SurpriseOutcome.LOSE_NEXT_TURN, new FixedRandom(0));
        engine.roll(session, new FixedRandom(0));
        engine.move(session, piece.id());
        engine.completeMove(session);
        assertEquals(PlayerColor.GREEN, session.current().color());

        engine.roll(session, new FixedRandom(0));
        engine.pass(session);
        assertEquals(PlayerColor.GREEN, session.current().color(), "Red's turn is skipped once");

        engine.roll(session, new FixedRandom(0));
        engine.pass(session);
        assertEquals(PlayerColor.RED, session.current().color(), "Red plays again after one skipped turn");
    }

    /** SRS 3.2.6.3.7: the next roll uses the regular die and the UltraBoost die. */
    @Test
    void ultraBoostGivesASpecialRoll() {
        GameSession session = game();
        Piece piece = redOnSquare(session, 1);
        SurpriseFixture.apply(engine, session, piece.id(), SurpriseOutcome.ULTRABOOST, new FixedRandom(0));
        assertTrue(session.isUltraNextRoll());
        engine.roll(session, new FixedRandom(1, 5));      // regular 2, UltraBoost 6
        assertTrue(session.dice().ultraBoost());
        assertEquals(10, session.dice().movement());       // 2 x (6 - 1)
    }
}
