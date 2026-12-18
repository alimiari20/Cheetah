package model;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static model.Difficulty.*;
import static org.junit.jupiter.api.Assertions.*;

class LanaQuestionBankTest {
    private static Question question(String id, Difficulty level) {
        return new Question(id, level, "Numbers", "Which number is even? " + id,
                List.of("1", "2", "3", "5"), 1, "Two is divisible by two.");
    }

    private static final List<Question> QUESTIONS = List.of(
            question("E1", EASY), question("E2", EASY),
            question("M1", MEDIUM), question("M2", MEDIUM), question("H1", HARD));

    // Always select the first available item so an unexpected refill is observable.
    private static Random firstAvailable() {
        return new Random() {
            @Override
            public int nextInt(int bound) {
                return 0;
            }
        };
    }

    @Test
    void rejectsMissingDrawRandom() {
        assertThrows(NullPointerException.class, () -> new QuestionBank(null, QUESTIONS));
    }

    @Test
    void rejectsBankWithoutMediumQuestions() {
        var incomplete = QUESTIONS.stream().filter(q -> q.difficulty() != MEDIUM).toList();

        assertThrows(IllegalStateException.class, () -> new QuestionBank(firstAvailable(), incomplete));
    }

    @Test
    void laterChangesToInputListDoNotChangeBank() {
        var input = new ArrayList<>(QUESTIONS);
        var bank = new QuestionBank(firstAvailable(), input);

        input.clear();

        assertEquals(QUESTIONS, bank.all());
    }

    @Test
    void drawingLeavesCallerListIntact() {
        var input = new ArrayList<>(QUESTIONS);
        var bank = new QuestionBank(firstAvailable(), input);

        bank.next(EASY);
        bank.nextForPlay(MEDIUM);

        assertEquals(QUESTIONS, input);
    }

    @Test
    void allReturnsAnUnmodifiableList() {
        var bank = new QuestionBank(firstAvailable(), QUESTIONS);
        var questions = bank.all();

        assertThrows(UnsupportedOperationException.class, () -> questions.remove(0));
    }

    @Test
    void totalCountsStoredQuestionsAfterPartialDraws() {
        var bank = new QuestionBank(firstAvailable(), QUESTIONS);

        bank.next(EASY);
        bank.next(HARD);

        assertEquals(5, bank.total());
    }

    @Test
    void directAndGameplayDrawsShareOneRotation() {
        var bank = new QuestionBank(firstAvailable(), QUESTIONS, new Random(7));

        bank.next(EASY);
        var played = bank.nextForPlay(EASY);

        assertEquals("E2", played.original().id());
    }

    @Test
    void refillingEasyPreservesTheRemainingMediumQuestion() {
        var bank = new QuestionBank(firstAvailable(), QUESTIONS);
        bank.next(MEDIUM);

        bank.next(EASY);
        bank.next(EASY);
        bank.next(EASY);

        assertEquals("M2", bank.next(MEDIUM).id());
    }

    @Test
    void singleQuestionLevelRefillsOnTheVeryNextDraw() {
        var bank = new QuestionBank(firstAvailable(), QUESTIONS);

        var first = bank.next(HARD);
        var second = bank.next(HARD);

        assertEquals(List.of("H1", "H1"), List.of(first.id(), second.id()));
    }

    @Test
    void banksBuiltFromTheSameQuestionsRotateIndependently() {
        var first = new QuestionBank(firstAvailable(), QUESTIONS);
        var second = new QuestionBank(firstAvailable(), QUESTIONS);

        first.next(EASY);

        assertEquals("E1", second.next(EASY).id());
    }

    @Test
    void gameplayWithoutChoiceRandomKeepsStoredAnswersAndIndex() {
        var bank = new QuestionBank(firstAvailable(), QUESTIONS);

        var play = bank.nextForPlay(HARD);

        assertEquals(QUESTIONS.get(4), play.displayed());
        assertEquals(List.of(0, 1, 2, 3), play.order());
    }

    @Test
    void shuffledGameplayOrderCannotBeEditedByTheCaller() {
        var bank = new QuestionBank(firstAvailable(), QUESTIONS, new Random(11));
        var play = bank.nextForPlay(EASY);

        assertThrows(UnsupportedOperationException.class, () -> play.order().clear());
    }

    @Test
    void bilingualShuffleMapsEverySlotAndKeepsStoredQuestion() {
        var english = List.of("One", "Two", "Three", "Five");
        var hebrew = List.of("\u05d0", "\u05d1", "\u05d2", "\u05d3");
        var original = new Question("E", EASY, "Numbers", "Which is even?", english, 1, "Two.",
                new QuestionTranslation("\u05de\u05d4?", hebrew, "\u05d1."));
        var bank = new QuestionBank(firstAvailable(),
                List.of(original, question("M", MEDIUM), question("H", HARD)), firstAvailable());

        var play = bank.nextForPlay(EASY);
        var displayed = play.displayed();
        assertEquals(List.of(1, 2, 3, 0), play.order());
        assertEquals(0, displayed.correctIndex());
        assertEquals("Two", displayed.answers(false).get(displayed.correctIndex()));
        assertEquals("\u05d1", displayed.answers(true).get(displayed.correctIndex()));
        for (int slot = 0; slot < 4; slot++) {
            int stored = play.order().get(slot);
            assertEquals(slot, play.displayIndex(stored));
            assertEquals(english.get(stored), displayed.answers(false).get(slot));
            assertEquals(hebrew.get(stored), displayed.answers(true).get(slot));
        }
        assertEquals(original, play.original());
        assertEquals(1, original.correctIndex());
        assertEquals(english, original.answers(false));
        assertEquals(hebrew, original.answers(true));
        assertEquals(original, bank.next(EASY));
    }

    @Test
    void interleavedDrawsRefillOnlyTheExhaustedLevel() {
        var questions = new ArrayList<>(QUESTIONS);
        questions.add(question("H2", HARD));
        questions.add(question("H3", HARD));
        var bounds = new ArrayList<Integer>();
        var draw = new Random() {
            @Override public int nextInt(int bound) {
                bounds.add(bound);
                return bound - 1;
            }
        };
        var bank = new QuestionBank(draw, questions, firstAvailable());
        var actual = new ArrayList<String>();
        for (var level : List.of(HARD, EASY, MEDIUM, EASY, EASY, HARD, MEDIUM, MEDIUM, HARD, HARD)) {
            actual.add(bank.nextForPlay(level).original().id());
        }
        assertEquals(List.of("H3", "E2", "M2", "E1", "E2", "H2", "M1", "M2", "H1", "H3"), actual);
        assertEquals(List.of(3, 2, 2, 1, 2, 2, 1, 2, 1, 3), bounds);
        assertEquals(7, bank.total());
    }
}
