package model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Random;

import org.junit.jupiter.api.Test;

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
    @Test
    void correctAnswerMovesForwardByQuestionLevel() {
        int[] steps = {1, 2, 3};
        Difficulty[] levels = {Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD};
        for (int i = 0; i < levels.length; i++) {
            GameSession session = game();
            Piece piece = session.findPiece("red-0");
            piece.place(session.board(), 10);
            engine.resolveQuestion(session, piece.id(), question(levels[i]), true);
            assertEquals(10 + steps[i], piece.pathIndex(), levels[i] + " correct answer");
        }
    }

    /** SRS 3.2.5.3.4: a wrong answer moves backward by the same number of squares. */
    @Test
    void wrongAnswerMovesBackwardByQuestionLevel() {
        int[] steps = {1, 2, 3};
        Difficulty[] levels = {Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD};
        for (int i = 0; i < levels.length; i++) {
            GameSession session = game();
            Piece piece = session.findPiece("red-0");
            piece.place(session.board(), 10);
            engine.resolveQuestion(session, piece.id(), question(levels[i]), false);
            assertEquals(10 - steps[i], piece.pathIndex(), levels[i] + " wrong answer");
        }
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
    @Test
    void eachLevelCyclesWithoutRepeats() {
        QuestionBank bank = new QuestionBank(new Random(7));
        Map<Difficulty, Integer> poolSize = new EnumMap<>(Difficulty.class);
        for (Question q : bank.all()) poolSize.merge(q.difficulty(), 1, Integer::sum);

        for (Map.Entry<Difficulty, Integer> level : poolSize.entrySet()) {
            for (int cycle = 0; cycle < 2; cycle++) {
                Set<String> seen = new HashSet<>();
                for (int draw = 0; draw < level.getValue(); draw++) {
                    Question q = bank.next(level.getKey());
                    assertEquals(level.getKey(), q.difficulty());
                    assertTrue(seen.add(q.id()), level.getKey() + " repeated " + q.id() + " in cycle " + (cycle + 1));
                }
            }
        }
    }

    /** SRS 3.2.9.3.3: every question has four options, exactly one correct answer and a level. */
    @Test
    void everyQuestionHasFourOptionsAndOneCorrectAnswer() {
        for (Question q : new QuestionBank(new Random(1)).all()) {
            assertEquals(4, q.choices().size(), q.id() + " options");
            assertTrue(q.correctIndex() >= 0 && q.correctIndex() < 4, q.id() + " correct answer");
            assertTrue(Difficulty.questionLevels().contains(q.difficulty()), q.id() + " level");
        }
    }

    /** SRS 3.2.9.3.4: at least 30 questions across the three levels. */
    @Test
    void bankHasAtLeastThirtyQuestionsOnEveryLevel() {
        QuestionBank bank = new QuestionBank(new Random(1));
        assertTrue(bank.total() >= 30, "Only " + bank.total() + " questions");
        Set<Difficulty> levels = new HashSet<>();
        for (Question q : bank.all()) levels.add(q.difficulty());
        assertEquals(Set.of(Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD), levels);
    }
}
