package model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

/**
 * US8 acceptance test (Iteration 2) - for Product Owner review.
 * "As a player, I want Boost and UltraBoost dice according to the selected difficulty
 *  so that advanced movement rules are applied."
 * Acceptance criteria: SRS 3.2.3.3.2 - 3.2.3.3.4.
 */
class US8AcceptanceTest {

    private final GameEngine engine = new GameEngine(new BoardRepository());

    private static final class FixedDice extends Random {
        private final int[] values;
        private int index;
        FixedDice(int... values) { this.values = values; }
        @Override public int nextInt(int bound) { return Math.floorMod(values[index++ % values.length], bound); }
    }

    private GameSession gameWithRedOnTrack(Difficulty difficulty) {
        GameSession session = engine.start(difficulty, List.of("Raghad", "Lana"));
        session.findPiece("red-0").place(session.board(), 5);
        return session;
    }

    @Test
    void mediumPlayerRollsBoostAndMovesDieTimesNMinusOne() {
        GameSession session = gameWithRedOnTrack(Difficulty.MEDIUM);
        engine.roll(session, new FixedDice(3, 2));           // regular 4, Boost 3
        assertEquals(4, session.dice().regular());
        assertEquals(3, session.dice().special());
        assertEquals(8, session.dice().movement());          // 4 x (3 - 1)
        engine.move(session, "red-0");
        assertEquals(13, session.findPiece("red-0").pathIndex());
    }

    @Test
    void hardPlayerRollsUltraBoost() {
        GameSession session = gameWithRedOnTrack(Difficulty.HARD);
        engine.roll(session, new FixedDice(1, 4));           // regular 2, UltraBoost 5
        assertEquals(2, session.dice().regular());
        assertEquals(5, session.dice().special());
        assertEquals(8, session.dice().movement());          // 2 x (5 - 1)
    }

    @Test
    void boostOfOneGivesNoTrackMovement() {
        GameSession session = gameWithRedOnTrack(Difficulty.MEDIUM);
        engine.roll(session, new FixedDice(3, 0));           // regular 4, Boost 1
        assertEquals(0, session.dice().movement());
        assertFalse(session.legalPieceIds().contains("red-0"), "a zero multiplier must not move a track piece");
    }

    @Test
    void easyPlayerUsesOnlyTheRegularDie() {
        GameSession session = gameWithRedOnTrack(Difficulty.EASY);
        engine.roll(session, new FixedDice(3));
        assertEquals(4, session.dice().movement());
        assertFalse(session.dice().ultraBoost());
    }
}
