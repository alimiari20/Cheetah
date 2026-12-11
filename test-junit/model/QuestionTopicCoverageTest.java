package model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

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

    @Test
    void reviewsAreCoveredAtEveryDifficulty() throws IOException {
        var reviews = inCategory("Reviews");
        assertTrue(reviews.size() >= 3);
        assertEquals(Set.of(Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD),
                reviews.stream().map(Question::difficulty).collect(Collectors.toSet()));
    }

    @Test
    void maintenanceIsCoveredAtEveryDifficulty() throws IOException {
        var maintenance = inCategory("Maintenance");
        assertTrue(maintenance.size() >= 3);
        assertEquals(Set.of(Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD),
                maintenance.stream().map(Question::difficulty).collect(Collectors.toSet()));
    }

    @Test
    void newTopicQuestionsHaveHebrewTranslations() throws IOException {
        for (String category : List.of("Reviews", "Maintenance")) {
            for (Question question : inCategory(category)) {
                assertTrue(BundledQuestionTranslations.find(question).isPresent(),
                        "Missing Hebrew for " + question.id());
            }
        }
    }
}
