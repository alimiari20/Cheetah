package model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

/**
 * US10 acceptance test (Iteration 2) - for Product Owner review.
 * "As a player, I want surprise events to influence gameplay."
 * Acceptance criteria: SRS 3.2.6.3.1 - 3.2.6.3.7.
 */
class US10AcceptanceTest {

    private final GameEngine engine = new GameEngine(new BoardRepository());

    private static final class Fixed extends Random {
        private final int value;
        Fixed(int value) { this.value = value; }
        @Override public int nextInt(int bound) { return Math.floorMod(value, bound); }
    }

    private GameSession game() {
        return engine.start(Difficulty.MEDIUM, List.of("Raghad", "Lana"));
    }

    @Test
    void everySurpriseShowsAMessageToThePlayer() {
        for (SurpriseOutcome outcome : SurpriseOutcome.values()) {
            if (outcome == SurpriseOutcome.OPPONENT_BACKWARD) continue;   // needs the player's choice, see below
            GameSession session = game();
            Piece piece = session.findPiece("red-0");
            piece.place(session.board(), 8);
            GameEngine.SurpriseFeedback feedback = engine.applySurprise(session, piece.id(), outcome, new Fixed(0));
            assertEquals(outcome, feedback.outcome());
            assertTrue(feedback.message() != null && !feedback.message().isBlank(), outcome + " message");
        }
    }


}
