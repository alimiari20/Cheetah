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
