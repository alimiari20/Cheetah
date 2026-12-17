package model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * US9 - Educational questions (Iteration 2) - unit tests.
 * Written by Raghad Tarabeh as part of the V&V plan (SDP 7.2).
 * SRS 3.2.5.3.2 - 3.2.5.3.5 and 3.2.9.3.3 - 3.2.9.3.4.
 */
class QuestionRulesTest {

    private final GameEngine engine = new GameEngine(new BoardRepository());

    private GameSession game() {
        return engine.start(Difficulty.EASY, List.of("Player 1", "Player 2"));
    }

    private static Question question(Difficulty level) {
        return new Question("q-" + level, level, "Testing", "Question?",
                List.of("A", "B", "C", "D"), 0, "Explanation");
    }

    /** SRS 3.2.5.3.4: a correct answer moves forward 1, 2 or 3 squares by question level. */
    @ParameterizedTest
    @CsvSource({"EASY, 1", "MEDIUM, 2", "HARD, 3"})
    void correctAnswerMovesForwardByQuestionLevel(Difficulty level, int steps) {
        GameSession session = game();
        Piece piece = session.findPiece("red-0");
        piece.place(session.board(), 10);
        engine.resolveQuestion(session, piece.id(), question(level), true);
        assertEquals(10 + steps, piece.pathIndex());
    }

    /** SRS 3.2.5.3.4: a wrong answer moves backward by the same number of squares. */
    @ParameterizedTest
    @CsvSource({"EASY, 1", "MEDIUM, 2", "HARD, 3"})
    void wrongAnswerMovesBackwardByQuestionLevel(Difficulty level, int steps) {
        GameSession session = game();
        Piece piece = session.findPiece("red-0");
        piece.place(session.board(), 10);
        engine.resolveQuestion(session, piece.id(), question(level), false);
        assertEquals(10 - steps, piece.pathIndex());
    }

    /** SRS 3.2.5.3.5: a wrong answer never moves a piece past its own start square or back to the castle. */
    @Test
    void wrongAnswerStopsOnTheStartSquare() {
        GameSession session = game();
        Piece piece = session.findPiece("red-0");
        piece.place(session.board(), 1);
        engine.resolveQuestion(session, piece.id(), question(Difficulty.HARD), false);
        assertEquals(0, piece.pathIndex());
        assertEquals(Piece.State.TRACK, piece.state());
    }

    /** SRS 3.2.5.3.2: no question repeats until every question of that level has appeared. */
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void eachLevelCyclesWithoutRepeats(Difficulty level) {
        QuestionBank bank = new QuestionBank(new Random(7));
        Set<String> wholeLevel = new HashSet<>();
        for (Question q : bank.all()) if (q.difficulty() == level) wholeLevel.add(q.id());

        for (int cycle = 1; cycle <= 2; cycle++) {
            Set<String> seen = new HashSet<>();
            for (int draw = 0; draw < wholeLevel.size(); draw++) seen.add(bank.next(level).id());
            assertEquals(wholeLevel, seen, "every question of the level appears once in cycle " + cycle);
        }
    }

    /** SRS 3.2.9.3.3: every question has four options, exactly one correct answer and a level. */
    @Test
    void everyQuestionHasFourOptionsAndOneCorrectAnswer() {
        for (Question q : new QuestionBank(new Random(1)).all()) {
            assertEquals(4, q.choices().size(), q.id() + " options");
            assertTrue(Set.of(0, 1, 2, 3).contains(q.correctIndex()), q.id() + " correct answer " + q.correctIndex());
            assertTrue(Difficulty.questionLevels().contains(q.difficulty()), q.id() + " level");
        }
    }

    /** SRS 3.2.9.3.4: at least 30 questions across the three levels. */
    @Test
    void bankHasAtLeastThirtyQuestions() {
        QuestionBank bank = new QuestionBank(new Random(1));
        assertTrue(bank.total() >= 30, "Only " + bank.total() + " questions");
    }

    /** SRS 3.2.9.3.4: every level has questions. */
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void bankHasQuestionsOnEveryLevel(Difficulty level) {
        QuestionBank bank = new QuestionBank(new Random(1));
        assertTrue(bank.all().stream().anyMatch(q -> q.difficulty() == level), "No " + level + " question");
    }
}
