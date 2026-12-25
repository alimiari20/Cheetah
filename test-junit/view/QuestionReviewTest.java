package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import model.Difficulty;
import model.Question;
import model.QuestionAnalysis.DifficultySuggestion;
import model.QuestionAnalysis.Match;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The administrator decides: a recommendation or a similar question changes nothing without a press. */
class QuestionReviewTest {
    @TempDir Path home;
    private ScreenPlayer player;

    @BeforeEach
    void openTheGame() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        player = new ScreenPlayer(home);
    }

    @AfterEach
    void closeTheGame() throws Exception {
        if (player != null) player.close();
    }

    @ParameterizedTest
    @CsvSource({"EASY, basic recall", "MEDIUM, interpretation", "HARD, multi-step reasoning"})
    void theRecommendedDifficultyIsExplainedAndUsedOnlyWhenAccepted(Difficulty difficulty, String reason) throws Exception {
        for (boolean accept : new boolean[] {true, false}) {
            var answer = ask(() -> QuestionReviewDialog.confirmDifficulty(player.frame, new DifficultySuggestion(difficulty, accept)));
            player.awaitText(difficulty.name());
            player.awaitText(reason);
            assertEquals(accept, ScreenPlayer.get(player::texts).contains("The answer choices are similar in meaning."));
            player.press(accept ? "USE RECOMMENDATION" : "CANCEL");
            assertEquals(accept, answer.get());
        }
    }

    @Test
    void aSimilarQuestionMayBeSavedOnPurpose() throws Exception {
        for (String press : List.of("SAVE AS INTENTIONALLY DIFFERENT", "EDIT QUESTION", "CANCEL")) {
            var answer = ask(() -> QuestionReviewDialog.confirmDuplicate(player.frame, question("What is a unit test?"),
                    new Match(question("What does a unit test check?"), .912, false)));
            player.awaitText("What is a unit test?");
            player.awaitText("What does a unit test check?");
            player.awaitText("Similarity: 0.912 · Existing difficulty: EASY");
            player.press(press);
            assertEquals(press.startsWith("SAVE"), answer.get(), press);
        }
    }

    @Test
    void theSameQuestionCannotBeSavedTwice() throws Exception {
        var answer = ask(() -> QuestionReviewDialog.confirmDuplicate(player.frame, question("Same?"), new Match(question("Same?"), 1, true)));
        player.awaitText("This question already exists. Edit the prompt before saving.");
        assertFalse(player.offers("SAVE AS INTENTIONALLY DIFFERENT"));
        player.press("EDIT QUESTION");
        assertFalse(answer.get());
    }

    private static Question question(String prompt) {
        return new Question("q", Difficulty.EASY, "Testing", prompt, List.of("a", "b", "c", "d"), 0, "Because.");
    }

    /** Opens a dialog in the event thread; the answer arrives when it is closed. */
    private static CompletableFuture<Boolean> ask(Supplier<Boolean> dialog) {
        var answer = new CompletableFuture<Boolean>();
        ScreenPlayer.begin(() -> answer.complete(dialog.get()));
        return answer;
    }
}
