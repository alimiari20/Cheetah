package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import controller.GameController;
import java.awt.GraphicsEnvironment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JSlider;
import javax.swing.JTable;
import model.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The page of finished matches with one ordinary match and one Ludo 13 match in the profile. */
class HistoryScreenTest {
    @TempDir Path home;
    private ScreenPlayer player;

    @BeforeEach
    void openTheHistory() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        player = new ScreenPlayer(home);
        var finished = RegularFixtures.finished(List.of("Ana", "Ben"));
        var entry = player.history().save(finished.session());
        new ReplayRepository(player.history()).save(entry, finished.replay());
        TeamHistoryScreenTest.finishedMatch(player.history());
        ScreenPlayer.get(() -> {
            new GameController(player.frame, new GameEngine(new BoardRepository()), player.history(), new Random(1)).start();
            player.frame.showMainMenu();
            return null;
        });
        player.press("GAME HISTORY");
        player.await("the list", () -> rows() == 1);
    }

    @AfterEach
    void closeTheGame() throws Exception {
        if (player != null) player.close();
    }

    @Test
    void theFilterAddsAndSeparatesTheLudo13Matches() throws Exception {
        player.awaitText("COMPLETED MATCHES  •  1");
        choose(1);
        player.await("both matches", () -> rows() == 2);
        choose(2);
        player.await("the Ludo 13 match alone", () -> winners().equals(List.of("Maya & Adam")));
        choose(0);
        player.await("the ordinary match alone", () -> winners().equals(List.of("Ana")));
    }

    @Test
    void aRecordedMatchCanBeWatched() throws Exception {
        player.press("WATCH REPLAY");
        player.awaitText("Match setup");
        player.press("BACK TO GAME HISTORY");
        player.await("the list", () -> rows() == 1);
        choose(2);
        player.await("the Ludo 13 match", () -> winners().equals(List.of("Maya & Adam")));
        player.press("WATCH REPLAY");
        player.await("its replay", () -> ScreenPlayer.all(player.front(), JSlider.class).stream().anyMatch(JSlider::isShowing));
        player.awaitText("Turn 1  ·  ");
    }

    @Test
    void theStatisticsNameThePlayersOfTheChosenMatches() throws Exception {
        player.press("Statistics");
        player.awaitText("Games 1");
        assertTrue(names().contains("Ana") && !names().contains("Maya"), names());
        ScreenPlayer.get(() -> { GameDialog.top(player.frame).goBack(); return null; });
        choose(2);
        player.await("the Ludo 13 match", () -> winners().equals(List.of("Maya & Adam")));
        player.press("Statistics");
        player.awaitText("Games 1");
        assertTrue(names().contains("Maya") && !names().contains("Ana"), names());
    }

    @Test
    void anExportAsksBeforeItReplacesAFileAndAddsTheEnding() throws Exception {
        Path file = home.resolve("matches.csv");
        Files.writeString(file, "mine");
        export(home.resolve("matches"));
        player.awaitText("Replace existing file?");
        player.press("No");
        player.await("the list", () -> !player.dialogOpen());
        assertEquals("mine", Files.readString(file));
        export(home.resolve("matches"));
        player.press("Yes");
        player.awaitText("Saved to:\n" + file.toAbsolutePath());
        player.press("OK");
        assertTrue(Files.readString(file).contains("Ana"));
    }

    @Test
    void withBothKindsOnTheListTheExportAsksWhichOne() throws Exception {
        choose(1);
        player.await("both matches", () -> rows() == 2);
        player.press("EXPORT CSV ↗");
        player.awaitText("Choose export");
        player.press("Team CSV");
        Path file = home.resolve("teams.csv");
        save(file);
        player.awaitText(file.toString());
        assertTrue(Files.readString(file).contains("\"Maya\""));
    }

    private void export(Path file) throws Exception {
        player.press("EXPORT CSV ↗");
        save(file);
    }

    private void save(Path file) throws Exception {
        player.await("the file window", () -> !ScreenPlayer.all(player.front(), JFileChooser.class).isEmpty());
        ScreenPlayer.begin(() -> {
            var chooser = ScreenPlayer.all(player.front(), JFileChooser.class).get(0);
            chooser.setSelectedFile(file.toFile());
            chooser.approveSelection();
        });
    }

    private void choose(int filter) throws Exception {
        ScreenPlayer.begin(() -> {
            for (JComboBox<?> box : ScreenPlayer.all(player.front(), JComboBox.class))
                if (box.isShowing() && box.getItemCount() == 3) box.setSelectedIndex(filter);
        });
    }

    /** Everything written in the open window, also in its tables. */
    private String names() throws Exception {
        return ScreenPlayer.get(() -> {
            var text = new StringBuilder(player.texts().toString());
            for (JTable table : ScreenPlayer.all(player.front(), JTable.class))
                for (int row = 0; row < table.getRowCount(); row++)
                    for (int column = 0; column < table.getColumnCount(); column++) text.append('\n').append(table.getValueAt(row, column));
            return text.toString();
        });
    }

    private int rows() { return winners().size(); }

    /** The winners on the list; empty while another window is open over it. */
    private List<Object> winners() {
        List<Object> winners = new ArrayList<>();
        for (JTable table : ScreenPlayer.all(player.front(), JTable.class))
            if (table.isShowing()) for (int row = 0; row < table.getRowCount(); row++) winners.add(table.getValueAt(row, 3));
        return winners;
    }
}
