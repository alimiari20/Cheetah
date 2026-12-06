package model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** SRS 3.2.9: an administrator can save questions even on a computer without the optional AI model files. */
class QuestionSaveWithoutModelTest {
    private static Question q(String id, String text) {
        return new Question(id, Difficulty.EASY, "Testing", text,
                List.of("Right answer", "Wrong one", "Wrong two", "Wrong three"), 0, "Because.");
    }

    @Test
    void exactDuplicateIsStillFoundWithoutTheModel() throws Exception {
        var analysis = new QuestionAnalysis();
        var bank = List.of(q("Q001", "What is unit testing?"), q("Q002", "What is a use case?"));
        var match = analysis.duplicate(q("NEW", "  what is UNIT testing?? "), bank);
        assertTrue(match.isPresent());
        assertTrue(match.get().exact());
        assertEquals("Q001", match.get().existing().id());
    }

    @Test
    void newQuestionDoesNotFailWhenTheModelIsMissing() {
        var analysis = new QuestionAnalysis();
        var bank = List.of(q("Q001", "What is unit testing?"));
        var result = assertDoesNotThrow(() -> analysis.duplicate(q("NEW", "Which diagram shows actors and goals?"), bank));
        if (analysis.lastCheckWasTextOnly()) assertTrue(result.isEmpty());
    }
}
