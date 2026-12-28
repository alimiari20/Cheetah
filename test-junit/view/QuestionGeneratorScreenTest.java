package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import controller.GameController;
import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import javax.swing.JPasswordField;
import javax.swing.JTextArea;
import model.BoardRepository;
import model.GameEngine;
import model.Question;
import model.QuestionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import security.AdminAuthService;

/** The administrator at the real question generator: nothing enters the bank without a press on ADD or SAVE. */
class QuestionGeneratorScreenTest {
    private static final String PASSWORD = "a password for this test", CODE = "a code for this test only";
    private static final String MAKE = "MAKE QUESTIONS", LEFT = "Left to check: ";
    @TempDir Path home;
    private ScreenPlayer player;

    @BeforeEach
    void openTheGenerator() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        player = new ScreenPlayer(home);
        new AdminAuthService().provision(PASSWORD.toCharArray(), CODE.toCharArray());
        ScreenPlayer.get(() -> {
            new GameController(player.frame, new GameEngine(new BoardRepository()), player.history(), new Random(1)).start();
            player.frame.showMainMenu();
            return null;
        });
        player.press("ADMIN LOGIN");
        enter(PASSWORD);
        player.awaitText("Authentication Code");
        enter(CODE);
        player.press("QUESTION CONTROL CENTER");
        player.press("GENERATE QUESTIONS");
        player.awaitText("Nothing is saved before you press ADD");
    }

    @AfterEach
    void closeTheGame() throws Exception {
        if (player != null) player.close();
    }

    // GQ-01
    @Test
    void makingAndSkippingQuestionsSavesNothing() throws Exception {
        int before = bank().size();
        assertFalse(enabled("ADD"));
        player.press(MAKE);
        player.awaitText(LEFT + 10);
        player.press("SKIP");
        player.awaitText(LEFT + 9);
        for (int i = 0; i < 9; i++) player.press("SKIP");
        player.awaitText("All checked");
        assertFalse(enabled("ADD"));
        assertEquals(before, bank().size());
    }

    // GQ-02
    @Test
    void addSavesExactlyTheShownQuestionInBothLanguages() throws Exception {
        var before = bank();
        player.press(MAKE);
        player.awaitText(LEFT + 10);
        String shown = String.join("\n", player.texts());
        player.press("ADD");
        player.awaitText(LEFT + 9);
        var after = bank();
        assertEquals(before.size() + 1, after.size());
        Question added = after.stream().filter(question -> !before.contains(question)).findFirst().orElseThrow();
        assertTrue(shown.contains(added.text()) && shown.contains(added.hebrew().prompt()));
        assertTrue(shown.contains("✓ " + (char) ('A' + added.correctIndex()) + ". " + added.choices().get(added.correctIndex())));
    }

    // GQ-03
    @Test
    void editOpensTheEditorAndASavedDraftDoesNotWaitAnyMore() throws Exception {
        int before = bank().size();
        player.press(MAKE);
        player.awaitText(LEFT + 10);
        player.press("EDIT");
        player.await("the editor", () -> player.frame.isQuestionAdminVisible());
        ScreenPlayer.get(() -> {
            var prompt = areas().get(0);
            prompt.setText("Changed by the administrator: " + prompt.getText());
            return null;
        });
        player.press("SAVE QUESTION");
        player.await("the answer about the save", player::dialogOpen);
        // The model for similar meanings may be installed here, then it asks about a question that looks alike.
        if (!String.join(" ", player.texts()).contains("Question saved")) player.press("SAVE AS INTENTIONALLY DIFFERENT");
        player.awaitText("Question saved");
        player.press("OK");
        player.press("← QUESTION GENERATOR");
        player.awaitText(LEFT + 9);
        assertEquals(before + 1, bank().size());
        assertEquals(1, bank().stream().filter(question -> question.text().startsWith("Changed by the administrator: ")).count());
    }

    // GQ-04
    @Test
    void aDraftThatWasNotSavedAsksBeforeItIsLeft() throws Exception {
        player.press(MAKE);
        player.awaitText(LEFT + 10);
        player.press("EDIT");
        player.await("the editor", () -> player.frame.isQuestionAdminVisible());
        player.press("← QUESTION GENERATOR");
        player.await("the question about the draft", player::dialogOpen);
        assertTrue(player.frame.isQuestionAdminVisible());
    }

    // GQ-05
    @Test
    void linesThatCannotBeUsedAreListedAndThreeTermsAreNotEnough() throws Exception {
        ScreenPlayer.get(() -> {
            areas().stream().filter(JTextArea::isEditable).findFirst().orElseThrow()
                    .setText("Stub | A stand-in | Testing\nno separator\nSoup | Hot water | Cooking");
            return null;
        });
        player.press(MAKE);
        player.awaitText("No questions can be made");
        player.awaitText("Line 2: Write: term | meaning | topic");
        player.awaitText("Line 3: Not a course topic");
    }

    // GQ-06
    @Test
    void theBackButtonReturnsToTheControlCenterWithTheNewQuestion() throws Exception {
        int before = bank().size();
        player.press(MAKE);
        player.awaitText(LEFT + 10);
        player.press("ADD");
        player.awaitText(LEFT + 9);
        player.press("← CONTROL CENTER");
        player.awaitText("BANK HEALTH");
        player.awaitText("Questions: " + (before + 1));
    }

    private static List<Question> bank() throws Exception { return new QuestionRepository().list(); }

    private List<JTextArea> areas() {
        return ScreenPlayer.all(player.front(), JTextArea.class).stream().filter(Component::isShowing).toList();
    }

    private boolean enabled(String button) throws Exception {
        return ScreenPlayer.get(() -> ScreenPlayer.all(player.front(), javax.swing.AbstractButton.class).stream()
                .filter(one -> one.isShowing() && button.equals(one.getText())).findFirst().orElseThrow().isEnabled());
    }

    private void enter(String secret) throws Exception {
        player.await("an empty field", () -> ScreenPlayer.all(player.front(), JPasswordField.class).stream()
                .anyMatch(Component::isShowing) && player.offers("LOGIN"));
        ScreenPlayer.get(() -> {
            ScreenPlayer.all(player.front(), JPasswordField.class).stream().filter(Component::isShowing)
                    .findFirst().orElseThrow().setText(secret);
            return null;
        });
        player.press("LOGIN");
        player.await("the check", () -> ScreenPlayer.all(player.front(), JPasswordField.class).stream()
                .filter(Component::isShowing).allMatch(field -> field.getPassword().length == 0));
    }
}
