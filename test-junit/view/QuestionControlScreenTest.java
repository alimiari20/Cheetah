package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import controller.GameController;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JPasswordField;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.QuestionBank;
import model.QuestionHealth;
import model.QuestionHealth.Topic;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import security.AdminAuthService;

/** The administrator at the real control center: the score, the map, the problems and the way to the editor and back. */
class QuestionControlScreenTest {
    private static final String PASSWORD = "a password for this test", CODE = "a code for this test only";
    private static final String CENTER = "QUESTION CONTROL CENTER", BACK = "← CONTROL CENTER";
    @TempDir Path home;
    private ScreenPlayer player;
    private QuestionHealth health;

    @BeforeEach
    void openTheControlCenter() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        player = new ScreenPlayer(home);
        new AdminAuthService().provision(PASSWORD.toCharArray(), CODE.toCharArray());
        ScreenPlayer.get(() -> {
            new GameController(player.frame, new GameEngine(new BoardRepository()), player.history(), new Random(1)).start();
            player.frame.showMainMenu();
            return null;
        });
        health = QuestionHealth.of(new QuestionBank(new Random(1)).all());
        player.press("ADMIN LOGIN");
        enter(PASSWORD);
        player.awaitText("Authentication Code");
        enter(CODE);
        player.press(CENTER);
        player.awaitText("BANK HEALTH");
    }

    @AfterEach
    void closeTheGame() throws Exception {
        if (player != null) player.close();
    }

    // QC-01
    @Test
    void theScoreAndEveryProblemAreShown() throws Exception {
        player.awaitText(health.score() + " / 100");
        long add = health.problems().stream().filter(problem -> problem.question() == null).count();
        assertEquals(add, buttons("ADD"));
        assertEquals(health.problems().size() - add, buttons("FIX"));
    }

    // QC-02
    @Test
    void aCellOfTheMapListsItsQuestionsAndTheProblemsComeBack() throws Exception {
        cell("Requirements   •   HARD");
        int listed = health.questions(Topic.REQUIREMENTS, Difficulty.HARD).size();
        player.await("the questions of the cell", () -> buttons("OPEN") == listed);
        player.press("ALL PROBLEMS");
        player.await("the problems", () -> buttons("OPEN") == 0 && buttons("ADD") > 0);
    }

    // QC-03
    @Test
    void addOpensANewQuestionWithItsTopicAndLevelAndNothingToDiscard() throws Exception {
        cell("Reviews   •   MEDIUM");
        player.press("ADD");
        player.await("the editor", () -> player.frame.isQuestionAdminVisible());
        assertTrue(ScreenPlayer.get(() -> texts(JTextField.class)).contains("Reviews"));
        assertEquals(Difficulty.MEDIUM, ScreenPlayer.get(() -> combo().getSelectedItem()));
        player.press(BACK);
        player.awaitText("BANK HEALTH");                        // no question about unsaved changes on the way
    }

    // QC-04
    @Test
    void fixOpensTheQuestionItself() throws Exception {
        var first = health.problems().stream().filter(problem -> problem.question() != null).findFirst().orElseThrow();
        player.press("FIX");
        player.await("the editor", () -> player.frame.isQuestionAdminVisible());
        assertTrue(ScreenPlayer.get(() -> texts(JTextArea.class)).contains(first.question().text()));
    }

    // QC-05
    @Test
    void aSavedQuestionRaisesTheScore() throws Exception {
        cell("Reviews   •   MEDIUM");
        player.press("ADD");
        player.await("the editor", () -> player.frame.isQuestionAdminVisible());
        write("Who leads a formal inspection meeting", "The moderator", "The customer", "The compiler", "The end user");
        player.press("SAVE QUESTION");
        player.awaitText("Question saved");
        player.press("OK");
        player.press(BACK);
        player.awaitText("BANK HEALTH");
        cell("Reviews   •   MEDIUM");
        player.await("two questions in the cell", () -> buttons("OPEN") == 2);
        player.press("ALL PROBLEMS");
        player.await("one gap less", () -> buttons("ADD") == health.gaps() - 1);
    }

    // QC-06
    @Test
    void theEditorOpenedFromTheDashboardStillReturnsThere() throws Exception {
        player.press("FIX");
        player.press(BACK);
        player.press("← DASHBOARD");
        player.press("QUESTION MANAGEMENT");
        player.await("the editor", () -> player.frame.isQuestionAdminVisible());
        assertFalse(player.offers(BACK));
        player.press("← DASHBOARD");
        player.await("the dashboard", () -> player.offers(CENTER));
    }

    // QC-07
    @Test
    void anUnsavedDraftIsNotLostOnTheWayBack() throws Exception {
        player.press("ADD");
        player.await("the editor", () -> player.frame.isQuestionAdminVisible());
        write("A draft", "a", "b", "c", "d");
        player.press(BACK);
        player.await("the question about the draft", player::dialogOpen);
        assertTrue(player.frame.isQuestionAdminVisible());
    }

    // QC-08
    @Test
    void thePageOpensOnlyForASignedInAdministrator() throws Exception {
        player.press("← DASHBOARD");
        player.press("PLAYER MODE");
        player.await("the menu", () -> player.offers("ADMIN LOGIN"));
        assertFalse(player.offers(CENTER));
    }

    // QC-09
    @Test
    void theListStartsAtItsFirstProblem() throws Exception {
        ScreenPlayer.get(() -> { player.frame.setSize(890, 670); player.frame.validate(); return null; });
        cell("Testing   •   EASY");
        player.press("ALL PROBLEMS");
        player.await("the problems", () -> buttons("ADD") > 0);
        for (var bar : player.shown(javax.swing.JScrollBar.class)) assertEquals(0, ScreenPlayer.get(bar::getValue));
    }

    private void enter(String secret) throws Exception {
        player.await("an empty field", () -> !fields(JPasswordField.class).isEmpty() && player.offers("LOGIN"));
        ScreenPlayer.get(() -> { fields(JPasswordField.class).get(0).setText(secret); return null; });
        player.press("LOGIN");
        player.await("the check", () -> fields(JPasswordField.class).isEmpty()
                || fields(JPasswordField.class).get(0).getPassword().length == 0);
    }

    private void cell(String place) throws Exception {
        ScreenPlayer.get(() -> {
            ScreenPlayer.all(player.front(), AbstractButton.class).stream()
                    .filter(button -> button.isShowing() && button.getToolTipText() != null
                            && button.getToolTipText().startsWith(place)).findFirst().orElseThrow().doClick(0);
            return null;
        });
    }

    private void write(String prompt, String... answers) throws Exception {
        ScreenPlayer.get(() -> {
            var areas = fields(JTextArea.class);
            areas.get(0).setText(prompt);
            areas.get(1).setText("Because of its role.");
            // The search field and the category come before the four answers.
            var lines = fields(JTextField.class).stream().filter(field -> field.getText().isEmpty()).toList();
            for (int i = 0; i < answers.length; i++) lines.get(lines.size() - 8 + i).setText(answers[i]);
            return null;
        });
    }

    private long buttons(String text) throws Exception {
        return ScreenPlayer.get(() -> ScreenPlayer.all(player.front(), AbstractButton.class).stream()
                .filter(button -> button.isShowing() && text.equals(button.getText())).count());
    }

    private <T extends java.awt.Component> List<T> fields(Class<T> type) {
        return ScreenPlayer.all(player.front(), type).stream().filter(java.awt.Component::isShowing).toList();
    }

    private <T extends javax.swing.text.JTextComponent> List<String> texts(Class<T> type) {
        return fields(type).stream().map(javax.swing.text.JTextComponent::getText).toList();
    }

    private JComboBox<?> combo() {
        return fields(JComboBox.class).stream()
                .filter(box -> box.getItemAt(0) instanceof Difficulty).findFirst().orElseThrow();
    }
}
