package model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Raghad Tarabeh / Iteration 3: the bundled bank must cover reviews and maintenance
 * (Exercise 6 topics), at every difficulty, in English and Hebrew.
 */
class QuestionTopicCoverageTest {

    private static List<Question> inCategory(String category) throws IOException {
        return QuestionRepository.readBundledWorkbook().stream()
                .filter(q -> q.category().equals(category))
                .toList();
    }

    @Test
    void bankKeepsExactlyFortyQuestions() throws IOException {
        assertEquals(40, QuestionRepository.readBundledWorkbook().size());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void reviewsAreCoveredAtEveryDifficulty(Difficulty level) throws IOException {
        assertTrue(inCategory("Reviews").stream().anyMatch(q -> q.difficulty() == level),
                "No Reviews question at level " + level);
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void maintenanceIsCoveredAtEveryDifficulty(Difficulty level) throws IOException {
        assertTrue(inCategory("Maintenance").stream().anyMatch(q -> q.difficulty() == level),
                "No Maintenance question at level " + level);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Reviews", "Maintenance"})
    void newTopicQuestionsHaveHebrewTranslations(String category) throws IOException {
        for (Question question : inCategory(category)) {
            assertTrue(BundledQuestionTranslations.find(question).isPresent(),
                    "Missing Hebrew for " + question.id());
        }
    }
}
