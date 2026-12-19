package model;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class QuestionAnalysisBoundaryTest {
    @TempDir Path assets;
    private String previous;
    private QuestionAnalysis analysis;
    private final Question original = question("q1", "What does a functional requirement describe?");
    private final Question paraphrase = question("q2", "What information is specified by a functional requirement?");

    @BeforeEach
    void useIsolatedModelDirectory() {
        previous = System.setProperty("cheetah.questionModel", assets.toString());
        analysis = new QuestionAnalysis();
    }

    @AfterEach
    void restoreModelDirectory() {
        if (previous == null) System.clearProperty("cheetah.questionModel");
        else System.setProperty("cheetah.questionModel", previous);
    }

    private static Question question(String id, String prompt) {
        return new Question(id, Difficulty.EASY, "Testing", prompt, List.of("A", "B", "C", "D"), 0, "Answer");
    }

    @Test
    void failureOnCandidateAfterDraftEncodingReportsExactOnly() throws IOException {
        var failing = new QuestionAnalysis(prompt -> {
            if (prompt.equals(original.text())) throw new IOException("Synthetic inference failure");
            return new float[] {1};
        });
        var result = failing.checkDuplicate(paraphrase, List.of(original));
        assertTrue(result.match().isEmpty());
        var exact = question("new", original.text());
        assertTrue(failing.duplicate(exact, List.of(original)).orElseThrow().exact());
        assertTrue(result.textOnly());
    }

    @Test
    void contextualComparisonRequiresInferenceAndPreservesIntent() throws IOException {
        var source = question("a", "Which diagram shows relationships between classes?");
        var equivalent = question("b", "What UML diagram depicts associations among classes?");
        assertTrue(analysis.duplicate(equivalent, List.of(source)).isEmpty());
        assertTrue(analysis.lastCheckWasTextOnly());
        var low = new QuestionAnalysis(prompt -> new float[]{0});
        assertFalse(low.duplicate(equivalent, List.of(source)).orElseThrow().exact());
        var high = new QuestionAnalysis(prompt -> new float[]{1});
        for (String different : List.of("Which diagram shows transitions between states?",
                "Which diagram shows relationships between objects?",
                "Which diagram does not show relationships between classes?")) {
            assertTrue(high.duplicate(question("c", different), List.of(source)).isEmpty());
        }
    }

    /** L3-R1: an extra "objects" must not hide a sequence-diagram paraphrase; other diagram kinds stay apart. */
    @Test
    void sameDiagramKindWithAnExtraObjectWordIsStillCompared() throws IOException {
        var sequence = question("seq", "Which diagram shows messages exchanged over time between objects?");
        var high = new QuestionAnalysis(prompt -> new float[]{1});
        for (String same : List.of("Which diagram shows messages over time?",
                "Which diagram shows the order of messages between objects?")) {
            var match = high.duplicate(question("n", same), List.of(sequence)).orElseThrow();
            assertSame(sequence, match.existing());
            assertFalse(match.exact());
        }
        for (String other : List.of("Which diagram shows interactions between objects?",
                "Which diagram shows relationships between classes?",
                "Which diagram shows transitions between states?",
                "Which diagram shows relationships between objects?")) {
            assertTrue(high.duplicate(question("n", other), List.of(sequence)).isEmpty(), other);
        }
        var hebrew = question("he", "איזה תרשים מציג את המסרים שמוחלפים לאורך זמן בין אובייקטים?");
        assertSame(hebrew, high.duplicate(question("n", "איזה תרשים מציג מסרים לאורך זמן?"), List.of(hebrew)).orElseThrow().existing());
        var low = new QuestionAnalysis(prompt -> new float[]{0});
        assertTrue(low.duplicate(question("n", "Which diagram shows messages over time?"), List.of(sequence)).isEmpty(),
                "Below the threshold a different concept set is still not a forced match");
    }

    @Test
    void cutoffIncludesEqualityAndExcludesTheNextLowerDouble() {
        assertTrue(QuestionAnalysis.meetsDuplicateThreshold(.83));
        assertFalse(QuestionAnalysis.meetsDuplicateThreshold(Math.nextDown(.83)));
    }

    @Test
    void editingOwnPromptDoesNotInheritPreviousFallbackStatus() throws IOException {
        analysis.duplicate(paraphrase, List.of(original));
        assertTrue(analysis.lastCheckWasTextOnly());
        assertTrue(analysis.duplicate(original, List.of(original)).isEmpty());
        assertFalse(analysis.lastCheckWasTextOnly());
    }

    @Test
    void failedModelInitializationStillAllowsNormalizedExactComparison() throws IOException {
        Files.writeString(assets.resolve("model.onnx"), "invalid model");
        Files.writeString(assets.resolve("tokenizer.json"), "{}");
        assertTrue(analysis.duplicate(paraphrase, List.of(original)).isEmpty());
        assertTrue(analysis.lastCheckWasTextOnly());
        var exact = question("new", "  WHAT does a functional    requirement describe?!");
        var match = analysis.duplicate(exact, List.of(original)).orElseThrow();
        assertTrue(match.exact());
        assertSame(original, match.existing());
    }
}
