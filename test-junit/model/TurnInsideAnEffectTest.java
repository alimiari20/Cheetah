package model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Raghad Tarabeh / Iteration 3: an opponent plays for a moment inside another player's turn
 * (surprise "Opponent Backward"), and the checks on the square of a question.
 */
class TurnInsideAnEffectTest {
    private GameEngine engine;
    private GameSession game;

    @BeforeEach
    void setUp() {
        engine = new GameEngine(new BoardRepository());
        game = engine.start(Difficulty.HARD, List.of("Owner", "Opponent", "Next"), 0,
                List.of(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW));
    }

    /** Stub: every die shows six. */
    private static Random sixes() {
        return new Random() {
            private static final long serialVersionUID = 1L;
            @Override public int nextInt(int bound) { return bound - 1; }
        };
    }

    /** Red lands on a question square of the given colour by a real move of one square. */
    private Piece redOnQuestion(String colour) {
        Piece piece = game.findPiece("red-0");
        SurpriseFixture.mark(game, game.board().path(PlayerColor.RED).get(5), "question", colour);
        piece.place(game.board(), 4);
        engine.shiftPiece(game, piece, 1);
        game.recordArrival(piece, 4);
        return piece;
    }

    private static Question question(Difficulty level) {
        return new Question("q-1", level, "Testing", "Which answer?", List.of("A", "B", "C", "D"), 1, "B.");
    }

    // UT-RT-119
    @Test
    void timeOutInsideAnEffectEndsTheEffect() {
        engine.beginOpponentEffect(game, "green-0");
        engine.timeOut(game);
        assertFalse(game.hasTemporaryEffectPlayer());
    }

    // UT-RT-120
    @Test
    void timeOutInsideAnEffectGivesTheTurnToThePlayerAfterTheOwner() {
        engine.beginOpponentEffect(game, "yellow-0");
        engine.timeOut(game);
        assertEquals(PlayerColor.GREEN, game.current().color());
    }

    // UT-RT-121
    @Test
    void theThirdSixInsideAnEffectCancelsTheRollAndEndsTheEffect() {
        engine.beginOpponentEffect(game, "yellow-0");
        game.consecutiveSixes(2);
        engine.roll(game, sixes());
        assertFalse(game.hasTemporaryEffectPlayer());
        assertEquals(Piece.State.CASTLE, game.findPiece("yellow-0").state());
        assertEquals(PlayerColor.GREEN, game.current().color());
    }

    // UT-RT-122
    @Test
    void timeOutAfterTheMatchChangesNothing() {
        game.phase(GameSession.Phase.FINISHED);
        int turn = game.turn();
        engine.timeOut(game);
        assertEquals(turn, game.turn());
        assertEquals(PlayerColor.RED, game.current().color());
    }

    // UT-RT-123
    @ParameterizedTest
    @CsvSource({"green, EASY", "yellow, MEDIUM", "red, HARD"})
    void theColourOfTheSquareGivesTheQuestionLevel(String colour, Difficulty level) {
        Piece piece = redOnQuestion(colour);
        assertEquals(level, engine.questionLandingDifficulty(game, piece.id()));
    }

    // UT-RT-124
    @Test
    void aPieceInTheCastleHasNoQuestion() {
        assertThrows(IllegalStateException.class, () -> engine.questionLandingDifficulty(game, "red-0"));
    }

    // UT-RT-125
    @Test
    void aPieceOfAnotherPlayerCannotGetTheQuestion() {
        game.findPiece("green-0").place(game.board(), 5);
        assertThrows(IllegalArgumentException.class, () -> engine.questionLandingDifficulty(game, "green-0"));
    }

    // UT-RT-126
    @Test
    void aQuestionOfTheWrongLevelIsRejected() {
        Piece piece = redOnQuestion("green");
        assertThrows(IllegalArgumentException.class,
                () -> engine.beginQuestion(game, piece.id(), question(Difficulty.HARD)));
    }

    // UT-RT-127
    /**
     * Model-level serialization only: {@code GameSession.checkpoint} called directly while a question is open. The
     * application does not store a checkpoint at this moment: it saves between actions, after the question is
     * resolved, so a persisted checkpoint never holds an open question or a chosen answer (checked through the real
     * controller by ControllerCheckpointTest UT-CK-09).
     */
    @Test
    void theSerializedSessionKeepsTheOpenQuestionAndTheChosenAnswer() {
        Piece piece = redOnQuestion("green");
        var pending = engine.beginQuestion(game, piece.id(), question(Difficulty.EASY));
        game.submitAnswer(pending, 3);
        var saved = game.checkpoint(Map.of(), Map.of());
        assertEquals("q-1", saved.getProperty("question"));
        assertEquals("red-0", saved.getProperty("question.piece"));
        assertEquals("3", saved.getProperty("selected"));
    }

    // UT-RT-128
    @Test
    void theSavedStateHasNoQuestionWhenNoneIsOpen() {
        assertNull(game.checkpoint(Map.of(), Map.of()).getProperty("question"));
    }
}
