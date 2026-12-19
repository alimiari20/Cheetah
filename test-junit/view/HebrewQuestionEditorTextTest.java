package view;

import model.Difficulty;
import model.Question;
import model.QuestionTranslation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Translation quality (TQ-1): every message the bilingual question editor can show must have a Hebrew
 * version. These texts were added with answer alignment, draft protection and offline synchronization.
 */
class HebrewQuestionEditorTextTest {
    @BeforeEach void hebrew() { Messages.apply(true); }
    @AfterEach void english() { Messages.apply(false); }

    private static Question bilingual(List<String> english, List<String> hebrew, int correct) {
        return new Question("Q900", Difficulty.EASY, "Testing", "Which test checks one unit?", english, correct,
                "A unit test checks one unit.",
                new QuestionTranslation("איזו בדיקה בודקת יחידה אחת?", hebrew, "בדיקת יחידה בודקת יחידה אחת."));
    }

    private static void assertHebrew(String source) {
        String shown = Messages.get(source);
        assertNotEquals(source, shown, "No Hebrew text for: " + source);
        assertTrue(shown.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HEBREW),
                shown);
    }

    @Test
    void mismatchedAnswerOrderIsExplainedInHebrew() {
        var before = bilingual(List.of("Unit", "System", "Load", "Smoke"), List.of("יחידה", "מערכת", "עומס", "עשן"), 0);
        var draft = bilingual(List.of("System", "Unit", "Load", "Smoke"), List.of("יחידה", "עומס", "מערכת", "עשן"), 1);
        var rejected = assertThrows(IllegalArgumentException.class, () -> QuestionTranslation.alignEdit(before, draft));
        assertHebrew(rejected.getMessage());
    }

    @Test
    void answerPairReviewIsShownInHebrew() {
        var proposed = bilingual(List.of("Unit", "System", "Load", "Smoke"), List.of("יחידה", "מערכת", "עומס", "עשן"), 2);
        String review = GameFrame.alignmentReview(proposed);
        assertFalse(review.contains("Check the English and Hebrew"), review);
        assertFalse(review.contains("Correct:"), review);
        assertTrue(review.startsWith(Messages.get("Check the English and Hebrew answer pairs before saving.")), review);
        assertTrue(review.contains(Messages.get("Correct") + ": C. Load\nעומס"), review);
        assertHebrew("Check the English and Hebrew answer pairs before saving.");
        assertHebrew("Correct");
        assertHebrew("Save these answer pairs?");
    }

    @Test
    void englishReviewKeepsItsOriginalWording() {
        Messages.apply(false);
        var proposed = bilingual(List.of("Unit", "System", "Load", "Smoke"), List.of("יחידה", "מערכת", "עומס", "עשן"), 0);
        String review = GameFrame.alignmentReview(proposed);
        assertTrue(review.startsWith("Check the English and Hebrew answer pairs before saving.\n"), review);
        assertTrue(review.contains("\nCorrect: A. Unit\nיחידה\n"), review);
    }

    @Test
    void editorWarningsAndStorageMessagesHaveHebrew() throws Exception {
        assertHebrew("Delete this question and discard unsaved changes in both languages? This cannot be undone.");
        assertHebrew("Question Q900 must have four distinct answers (ignoring case and surrounding whitespace).");
        assertHebrew("Conflicting questions preserved. Restore the authenticated checkpoint.");
        assertHebrew("The save reached the authenticated backup but could not finish. Reopen the question bank to recover it.");
        var conflict = Class.forName("model.QuestionWorkbookStore").getDeclaredMethod("conflict");
        conflict.setAccessible(true);
        assertHebrew(((Exception) conflict.invoke(null)).getMessage());
    }
}
