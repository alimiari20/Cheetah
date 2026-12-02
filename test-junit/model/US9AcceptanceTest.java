package model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

/**
 * US9 acceptance test (Iteration 2) - for Product Owner review.
 * "As a player, I want educational questions to affect gameplay according to the defined rules."
 * Acceptance criteria: SRS 3.2.5.3.1 - 3.2.5.3.5.
 */
class US9AcceptanceTest {

    private final GameEngine engine = new GameEngine(new BoardRepository());
    private final QuestionBank bank = new QuestionBank(new Random(3));

    private GameSession game() {
        return engine.start(Difficulty.HARD, List.of("Raghad", "Lana"));
    }

    @Test
    void playerAnswersAnEasyQuestionCorrectlyAndMovesOneSquare() {
        GameSession session = game();
        Piece piece = session.findPiece("red-0");
        piece.place(session.board(), 10);
        Question question = bank.next(Difficulty.EASY);       // green question square
        engine.resolveQuestion(session, piece.id(), question, true);
        assertEquals(11, piece.pathIndex());
    }

    @Test
    void playerAnswersAHardQuestionWronglyAndMovesThreeSquaresBack() {
        GameSession session = game();
        Piece piece = session.findPiece("red-0");
        piece.place(session.board(), 10);
        Question question = bank.next(Difficulty.HARD);       // red question square
        engine.resolveQuestion(session, piece.id(), question, false);
        assertEquals(7, piece.pathIndex());
    }

    @Test
    void theNextQuestionOfTheSameLevelIsADifferentQuestion() {
        Question first = bank.next(Difficulty.MEDIUM);
        Question second = bank.next(Difficulty.MEDIUM);
        assertEquals(Difficulty.MEDIUM, second.difficulty());
        assertNotEquals(first.id(), second.id());
    }

    @Test
    void aWrongAnswerNearTheStartLeavesThePieceOnItsStartSquare() {
        GameSession session = game();
        Piece piece = session.findPiece("red-0");
        piece.place(session.board(), 1);
        engine.resolveQuestion(session, piece.id(), bank.next(Difficulty.HARD), false);
        assertEquals(session.board().start(PlayerColor.RED), piece.squareId(session.board()));
    }
}
