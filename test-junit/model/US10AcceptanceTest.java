package model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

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

    /** OPPONENT_BACKWARD is not here: it needs the player's choice, see the next test. */
    @ParameterizedTest
    @EnumSource(value = SurpriseOutcome.class, mode = EnumSource.Mode.EXCLUDE, names = "OPPONENT_BACKWARD")
    void everySurpriseShowsAMessageToThePlayer(SurpriseOutcome outcome) {
        GameSession session = game();
        Piece piece = session.findPiece("red-0");
        piece.place(session.board(), 8);
        GameEngine.SurpriseFeedback feedback = SurpriseFixture.apply(engine, session, piece.id(), outcome, new Fixed(0));
        assertEquals(outcome, feedback.outcome());
        assertNotNull(feedback.message());
        assertFalse(feedback.message().isBlank(), "the message is empty");
    }

    @Test
    void playerChoosesAnOpponentPieceThatMovesBack() {
        GameSession session = game();
        Piece opponent = session.findPiece("green-0");
        opponent.place(session.board(), 15);
        SurpriseFixture.opponent(engine, session, opponent, 5).execute();   // die 5 -> 3 squares
        assertEquals(12, opponent.pathIndex());
    }

    @Test
    void returnToCastleAndDirectFinishChangeThePieceState() {
        GameSession session = game();
        Piece first = session.findPiece("red-0");
        Piece second = session.findPiece("red-1");
        first.place(session.board(), 8);
        second.place(session.board(), 9);
        SurpriseFixture.apply(engine, session, first.id(), SurpriseOutcome.RETURN_TO_CASTLE, new Fixed(0));
        SurpriseFixture.apply(engine, session, second.id(), SurpriseOutcome.DIRECT_FINISH, new Fixed(0));
        assertEquals(Piece.State.CASTLE, first.state());
        assertEquals(Piece.State.FINISHED, second.state());
    }
}
