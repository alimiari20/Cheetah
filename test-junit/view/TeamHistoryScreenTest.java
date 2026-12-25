package view;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.GraphicsEnvironment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import javax.swing.*;
import model.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

/** A finished Ludo 13 match afterwards: its replay, step by step, and its export to a file. */
class TeamHistoryScreenTest {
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

    @Test
    void theReplayShowsEveryStepFromTheStartToTheVictory() throws Exception {
        var finished = finishedMatch(player.history());
        openReplay(finished);
        pause();
        ScreenPlayer.get(() -> { slider().setValue(0); return null; });
        player.awaitText("Turn 1  ·  Start");
        player.press("NEXT EVENT");
        player.awaitText("Maya · Red Knight " + (last() - 2) + " → " + last());
        player.awaitText("Tigers won · Maya & Adam");
        player.press("NEXT EVENT");
        assertEquals(1, (int) ScreenPlayer.get(() -> slider().getValue()), "nothing comes after the victory");
        player.press("PREVIOUS EVENT");
        player.awaitText("Turn 1  ·  Start");
    }

    @Test
    void theReplayRunsByItselfAndStartsAgainFromTheBeginning() throws Exception {
        openReplay(finishedMatch(player.history()));
        ScreenPlayer.get(() -> {
            speed().setSelectedItem("4×");
            return null;
        });
        player.await("the last step", () -> slider().getValue() == 1);
        pause();
        var seen = new ArrayList<Integer>();
        ScreenPlayer.get(() -> { slider().addChangeListener(e -> seen.add(slider().getValue())); return null; });
        player.press("Play / Pause");
        player.await("the whole match again", () -> seen.contains(0) && slider().getValue() == 1);
    }

    @Test
    void aReplayThatCannotBeReadIsExplained() throws Exception {
        var unknown = new Properties();
        unknown.setProperty("id", "no-such-match");
        ScreenPlayer.begin(() -> TeamHistory.play(player.frame, unknown));
        player.awaitText("Cannot open or save match data. Check the profile and try again.");
        player.press("OK");
        player.await("the menu", () -> GameDialog.top(player.frame) == null);
    }

    @Test
    void theExportWritesTheResultsToANewFileOnly() throws Exception {
        var rows = List.of(finishedMatch(player.history()));
        Path file = home.resolve("results.csv");
        export(rows, file);
        player.awaitText(file.toString());
        assertEquals(TeamHistory.csv(rows), Files.readString(file));
        player.press("OK");
        player.await("the menu", () -> GameDialog.top(player.frame) == null);

        Files.writeString(file, "mine");
        export(rows, file);
        player.awaitText("Save to a new file. Existing files are preserved.");
        player.press("OK");
        player.await("the menu", () -> GameDialog.top(player.frame) == null);
        assertEquals("mine", Files.readString(file), "an existing file is never replaced");
    }

    @Test
    void aCancelledExportWritesNothing() throws Exception {
        Path file = home.resolve("results.csv");
        ScreenPlayer.begin(() -> TeamHistory.export(player.frame, List.of()));
        player.await("the file window", () -> !ScreenPlayer.all(player.front(), JFileChooser.class).isEmpty());
        ScreenPlayer.get(() -> {
            var chooser = ScreenPlayer.all(player.front(), JFileChooser.class).get(0);
            chooser.setSelectedFile(file.toFile());
            chooser.cancelSelection();
            return null;
        });
        player.await("the menu", () -> !player.dialogOpen());
        assertFalse(Files.exists(file));
    }

    @Test
    void theStoryOfEveryKindOfStepNamesWhoDidIt() throws Exception {
        assertEquals("Start", story(Map.of(), 0));
        assertEquals("Seat controls changed", story(Map.of("replacement.RED", "HARD"), 1));
        assertEquals("Maya · Skip Omar", story(Map.of("action.skip", "GREEN"), 1));
        assertEquals("Maya · Red Knight Base → 0 · Captured Green Knight",
                story(Map.of("action.leg.0", "red-0,-1,0", "action.captures", "green-0"), 1));
        assertEquals("Maya · Red Knight 3 → 5 · Red Wizard 1 → 6",
                story(Map.of("action.leg.0", "red-0,3,5", "action.leg.1", "red-1,1,6"), 1));
        assertEquals("Maya · Correct answer · Blue · Red Knight (1)", story(Map.of("answer.id", "q", "answer.selected", "2",
                "answer.correct", "2", "answer.piece", "red-0", "answer.distance", "1"), 1));
        assertEquals("Maya · Wrong answer · Blue · Red Knight (-1)", story(Map.of("answer.id", "q", "answer.selected", "2",
                "answer.correct", "1", "answer.piece", "red-0", "answer.distance", "-1"), 1));
        assertEquals("Maya · Pass", story(Map.of("event", "Maya · Pass"), 1));
        assertEquals("Maya · Third six canceled", story(Map.of("event", "Maya · 6 · Third six canceled"), 1));
        assertEquals("Maya · 7 · Share steps", story(Map.of("face", "SEVEN"), 1));
        assertEquals("Something else", story(Map.of("event", "Something else"), 1));
    }

    private static String story(Map<String, String> step, int index) throws Exception {
        var before = new Properties();
        before.putAll(Map.of("current", "RED", "nameRED", "Maya", "choice2", "Blue"));
        var after = new Properties();
        after.putAll(Map.of("nameGREEN", "Omar"));
        after.putAll(step);
        var game = TeamMatchScreenTest.position(allHumans(), RED, null, Map.of()).game;
        return ScreenPlayer.get(() -> TeamHistory.describe(List.of(before, after), index, game));
    }

    private static Map<PlayerColor, AiLevel> allHumans() {
        var seats = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
        for (var color : PlayerColor.values()) seats.put(color, AiLevel.HUMAN);
        return seats;
    }

    /** A match of two saved steps: the position before the last move, and the victory. */
    static Properties finishedMatch(HistoryRepository history) throws Exception {
        var bank = new QuestionBank(new Random(1));
        var match = TeamMatchScreenTest.nearlyWon(allHumans());
        TeamMatch.save(history.teamDatabase(), match.frame("Start", bank));
        match.play(match.game.bestAction());
        TeamMatch.save(history.teamDatabase(), match.frame("Maya wins", bank));
        return history.teamEntries(true).get(0);
    }

    private static int last() {
        var session = TeamMatchScreenTest.position(allHumans(), RED, null, Map.of()).game.session();
        return session.findPiece("red-0").route(session.board()).size() - 1;
    }

    private void openReplay(Properties match) throws Exception {
        ScreenPlayer.begin(() -> TeamHistory.play(player.frame, match));
        player.await("the replay", () -> slider() != null && slider().isShowing());
    }

    /** The replay starts by itself: any drag of the slider stops it, as when a player looks for a step. */
    private void pause() throws Exception {
        ScreenPlayer.get(() -> {
            slider().setValueIsAdjusting(true);
            slider().setValueIsAdjusting(false);
            return null;
        });
    }

    private JSlider slider() {
        return ScreenPlayer.all(player.front(), JSlider.class).stream().findFirst().orElse(null);
    }

    private JComboBox<?> speed() {
        for (JComboBox<?> box : ScreenPlayer.all(player.front(), JComboBox.class)) if ("0.5×".equals(box.getItemAt(0))) return box;
        throw new AssertionError("no speed box");
    }

    private void export(List<Properties> rows, Path file) throws Exception {
        ScreenPlayer.begin(() -> TeamHistory.export(player.frame, rows));
        player.await("the file window", () -> !ScreenPlayer.all(player.front(), JFileChooser.class).isEmpty());
        ScreenPlayer.begin(() -> {
            var chooser = ScreenPlayer.all(player.front(), JFileChooser.class).get(0);
            chooser.setSelectedFile(file.toFile());
            chooser.approveSelection();
        });
    }
}
