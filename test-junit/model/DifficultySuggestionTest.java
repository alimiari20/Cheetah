package model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Raghad Tarabeh / Iteration 3: the "suggest difficulty" help of the question editor.
 * The AI model is replaced by a stub, so the tests run on every computer and always give the same result.
 */
class DifficultySuggestionTest {
    private static final List<String> DIFFERENT = List.of("Alpha", "Beta", "Gamma", "Delta");

    /** The other texts the stub has seen; a new map for every test. */
    private final Map<String, Integer> otherTexts = new HashMap<>();
    private QuestionAnalysis analysis;

    @BeforeEach
    void setUp() {
        analysis = new QuestionAnalysis(this::meaning);
    }

    /** Stub of the AI model: one direction for each kind of question and one for each other text. */
    private float[] meaning(String text) {
        String words = text.toLowerCase(Locale.ROOT);
        if (words.matches("(?s)(analyze|diagnose|reason|evaluate)\\b.*")) return direction(2);
        if (words.matches("(?s)(compare|given|interpret|explain)\\b.*")) return direction(1);
        if (words.matches("(?s)(what|which|recall)\\b.*")) return direction(0);
        return direction(3 + otherTexts.computeIfAbsent(text.replaceAll("^Same .*", "Same"), unused -> otherTexts.size()));
    }

    private static float[] direction(int axis) {
        float[] vector = new float[64];
        vector[axis] = 1;
        return vector;
    }

    private QuestionAnalysis.DifficultySuggestion suggest(String prompt, List<String> choices) throws IOException {
        return analysis.suggest(null, prompt, choices, 0, List.of());
    }

    // UT-RT-111
    @ParameterizedTest
    @CsvSource({"Recall the definition of a test case., EASY", "Compare a stub and a driver., MEDIUM",
            "Diagnose why the release failed., HARD"})
    void theSuggestionFollowsTheKindOfQuestion(String prompt, Difficulty expected) throws IOException {
        assertEquals(expected, suggest(prompt, DIFFERENT).difficulty());
    }

    // UT-RT-112
    @Test
    void answersWithTheSameMeaningAreReportedAsClose() throws IOException {
        assertTrue(suggest("Recall the name.", List.of("Same one", "Same two", "Same three", "Same four")).closeChoices());
    }

    // UT-RT-113
    @Test
    void answersWithDifferentMeaningsAreNotReportedAsClose() throws IOException {
        assertFalse(suggest("Recall the name.", DIFFERENT).closeChoices());
    }

    // UT-RT-114
    @Test
    void anEmptyQuestionCannotGetASuggestion() {
        assertThrows(IllegalArgumentException.class, () -> suggest(" ", DIFFERENT));
    }

    // UT-RT-115
    @Test
    void anEmptyAnswerCannotGetASuggestion() {
        assertThrows(IllegalArgumentException.class, () -> suggest("Recall the name.", List.of("Alpha", "", "Gamma", "Delta")));
    }

    // UT-RT-116
    @ParameterizedTest
    @ValueSource(ints = {-1, 4})
    void aMissingCorrectAnswerCannotGetASuggestion(int correct) {
        assertThrows(IllegalArgumentException.class,
                () -> analysis.suggest(null, "Recall the name.", DIFFERENT, correct, List.of()));
    }

    // UT-RT-117
    @Test
    void withoutTheModelTheSuggestionIsReportedAsUnavailable() {
        var offline = new QuestionAnalysis(text -> { throw new IllegalStateException("no model"); });
        var error = assertThrows(IOException.class,
                () -> offline.suggest(null, "Recall the name.", DIFFERENT, 0, List.of()));
        assertEquals("Offline question analysis is unavailable.", error.getMessage());
    }

    // UT-RT-118
    @Test
    void anAbbreviationIsComparedWithItsFullName() throws IOException {
        assertEquals(1, analysis.similarity("The MVC pattern", "The Model-View-Controller pattern"), 1e-6);
    }
}
