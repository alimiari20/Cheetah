package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import controller.GameController;
import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.TreeMap;
import java.util.regex.Pattern;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JPasswordField;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import model.BoardRepository;
import model.GameEngine;
import model.RequirementsMap;
import model.TestRun;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import security.AdminAuthService;

/** The administrator at the real requirements map: the way in, a requirement, its tests, and the results. */
class RequirementsMapScreenTest {
    private static final String PASSWORD = "a password for this test", CODE = "a code for this test only";
    private static final String THIRD_SIX = "3.2.3.3.6", ITS_TEST = "AliUS8Test.thirdSixCancelsTheHardRoll";
    @TempDir Path home;
    private ScreenPlayer player;
    private RequirementsMap map;

    @BeforeEach
    void openTheMap() throws Exception {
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
        player.press("REQUIREMENTS MAP");
        player.awaitText("REQUIREMENTS WITH A TEST");
        map = RequirementsMap.load(home);                                // the saved run, whatever Maven is writing now
        ScreenPlayer.get(() -> { player.frame.showRequirementsMap(map); return null; });
    }

    @AfterEach
    void closeTheGame() throws Exception {
        ScreenPlayer.get(() -> { Messages.apply(false); Accessibility.reset(); return null; });
        if (player != null) player.close();
    }

    // RM-01
    @Test
    void theMapShowsEveryRequirementAndWhatNeedsAttention() throws Exception {
        assertEquals(map.requirements().size(), ScreenPlayer.get(() -> cells("").size()));
        assertEquals(map.attention().size(), buttons("OPEN"));
        assertTrue(labels().contains(map.tested() + " / " + map.requirements().size()), labels());
        assertTrue(labels().contains("Checks: " + map.run().runs()), labels());
    }

    // RM-02
    @Test
    void aRequirementShowsItsTextItsTestsAndTheirResults() throws Exception {
        press(THIRD_SIX);
        var requirement = map.requirements().stream().filter(r -> r.id().equals(THIRD_SIX)).findFirst().orElseThrow();
        String shown = areas();
        assertTrue(shown.contains(requirement.text()), shown);
        for (var check : requirement.checks()) assertTrue(shown.contains(check.name()), check.name() + " in " + shown);
        player.press("WHAT NEEDS ATTENTION");
        player.await("the list", () -> buttons("OPEN") == map.attention().size());
    }

    // RM-03
    @Test
    void afterANewRunTheOpenRequirementTurnsToFailed() throws Exception {
        press(THIRD_SIX);
        var results = new TreeMap<>(map.run().results());
        results.put(ITS_TEST, new TestRun.Result(1, 0, 1, 0));
        var requirements = map.requirements().stream().map(r -> new RequirementsMap.Requirement(r.id(), r.text(),
                r.checks().stream().map(c -> new RequirementsMap.Check(c.name(), results.get(c.name()))).toList(), r.note(), r.textChanged())).toList();
        var broken = new RequirementsMap(requirements, new TestRun(map.run().finished(), map.run().system(), "", results), true);
        ScreenPlayer.get(() -> { player.frame.showRequirementsMap(broken); return null; });
        assertTrue(ScreenPlayer.get(() -> cells(THIRD_SIX + ":").get(0).getToolTipText()).endsWith("Failed"));
        assertTrue(areas().contains("Failed: 1"), areas());
        player.awaitText("The code changed after this run. Run the tests again.");
    }

    // RM-04
    @Test
    void theSearchFindsATestAndSaysWhenThereIsNothing() throws Exception {
        search("thirdSixCancelsTheHardRoll");
        assertEquals(map.search("thirdSixCancelsTheHardRoll").size(), buttons("OPEN"));
        search("no such words anywhere");
        assertEquals(0, buttons("OPEN"));
        player.awaitText("Nothing was found.");
        search("");
        assertEquals(map.attention().size(), buttons("OPEN"));
    }

    // RM-05
    @Test
    void theHebrewScreenHasNoEnglishTitlesOrButtons() throws Exception {
        ScreenPlayer.get(() -> { Messages.apply(true); return null; });
        press(THIRD_SIX);
        var english = Pattern.compile("[A-Za-z]{2,}");
        for (String text : ScreenPlayer.get(() -> {
            var texts = new java.util.ArrayList<String>();
            var page = page();
            for (var label : ScreenPlayer.all(page, JLabel.class)) if (label.isShowing()) texts.add(label.getText());
            for (var button : ScreenPlayer.all(page, AbstractButton.class)) if (button.isShowing()) texts.add(button.getText());
            return texts;
        }))
            assertFalse(text != null && english.matcher(text.replace("SRS", "").replace(map.run().system(), "")).find(), text);
    }

    // RM-06
    @ParameterizedTest @ValueSource(booleans = {false, true})
    void inTheSmallestWindowEveryCellKeepsItsSize(boolean wideFont) throws Exception {
        ScreenPlayer.get(() -> { Accessibility.set(Accessibility.Option.READABLE_FONT, wideFont); return null; });
        ScreenPlayer.get(() -> { player.frame.setSize(player.frame.getMinimumSize()); player.frame.validate(); return null; });
        for (var cell : ScreenPlayer.get(() -> cells(""))) {
            assertTrue(cell.getHeight() >= 30 && cell.getWidth() >= 20, cell.getToolTipText() + " " + cell.getSize());
            assertTrue(cell.getX() + cell.getWidth() <= cell.getParent().getWidth(), cell.getToolTipText());
        }
    }

    // RM-07
    @Test
    void aPlayerHasNoWayIn() throws Exception {
        player.press("← DASHBOARD");
        player.press("PLAYER MODE");
        player.await("the menu", () -> player.offers("ADMIN LOGIN"));
        assertFalse(player.offers("REQUIREMENTS MAP"));
        ScreenPlayer.get(() -> { player.frame.showRequirementsMap(map); return null; });
        assertTrue(player.offers("ADMIN LOGIN"), "the menu stays");
    }

    private RequirementsMapPage page() { return ScreenPlayer.all(player.frame, RequirementsMapPage.class).get(0); }

    private List<AbstractButton> cells(String id) {
        return ScreenPlayer.all(page(), AbstractButton.class).stream().filter(button -> button.getToolTipText() != null
                && button.getToolTipText().matches("\u200E?3\\..*") && button.getToolTipText().contains(id)).toList();
    }

    private void press(String id) throws Exception {
        ScreenPlayer.get(() -> { cells(id + ":").get(0).doClick(0); return null; });
    }

    private void search(String words) throws Exception {
        ScreenPlayer.get(() -> { ScreenPlayer.all(page(), JTextField.class).get(0).setText(words); return null; });
    }

    private long buttons(String text) throws Exception {
        return ScreenPlayer.get(() -> ScreenPlayer.all(page(), AbstractButton.class).stream()
                .filter(button -> button.isShowing() && text.equals(button.getText())).count());
    }

    private String labels() throws Exception {
        return ScreenPlayer.get(() -> String.join("\n", ScreenPlayer.all(page(), JLabel.class).stream()
                .filter(Component::isShowing).map(JLabel::getText).toList()));
    }

    private String areas() throws Exception {
        return ScreenPlayer.get(() -> String.join("\n", ScreenPlayer.all(page(), JTextArea.class).stream()
                .filter(Component::isShowing).map(JTextArea::getText).toList())).replaceAll("[\u200B\u200E]", "");
    }

    private void enter(String secret) throws Exception {
        player.await("an empty field", () -> !fields().isEmpty() && player.offers("LOGIN"));
        ScreenPlayer.get(() -> { fields().get(0).setText(secret); return null; });
        player.press("LOGIN");
        player.await("the check", () -> fields().isEmpty() || fields().get(0).getPassword().length == 0);
    }

    private List<JPasswordField> fields() {
        return ScreenPlayer.all(player.front(), JPasswordField.class).stream().filter(Component::isShowing).toList();
    }
}
