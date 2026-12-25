package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.swing.JTable;
import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.HistoryRepository;
import model.PlayerColor;
import model.Positions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Java writes numbers in the digits of the computer's language: 12 becomes ١٢ on an Arabic one.
 * The game has its own languages and must look and work the same on every computer.
 */
class ArabicComputerTest {
    @TempDir Path home;
    private final Locale computer = Locale.getDefault();
    private ScreenPlayer player;

    @BeforeEach
    void useAnArabicComputer() {
        Locale.setDefault(Locale.forLanguageTag("ar-PS"));
        assertEquals("١٢", String.format("%d", 12), "this computer writes Arabic digits");
    }

    @AfterEach
    void returnToTheRealComputer() throws Exception {
        Locale.setDefault(computer);
        if (player != null) player.close();
    }

    @Test
    void theLastMovesKeepTheirTurnAndThePlayersName() throws Exception {
        openTheGame();
        showAMatchWithOneMove();
        String screen = screen();
        assertTrue(screen.contains("TURN 1\n"), screen);
        assertTrue(screen.contains(">Lina</b> <b>Knight</b> moved 4 squares"), screen);
        assertFalse(screen.contains("TURN 0"), screen);
    }

    @Test
    void theLastMovesAreTranslatedInAHebrewGame() throws Exception {
        openTheGame();
        ScreenPlayer.get(() -> { Messages.apply(true); return null; });
        showAMatchWithOneMove();
        String screen = screen();
        assertTrue(screen.contains("כלי 1 של Lina התקדם 4 משבצות"), screen);
        assertFalse(screen.contains("moved"), screen);
    }

    @Test
    void theClockAndTheCountdownUseOrdinaryDigits() throws Exception {
        assertEquals("02:05", GameFrame.clockText(Duration.ofSeconds(125)));
        assertEquals("1:02:05", GameFrame.clockText(Duration.ofSeconds(3725)));
        openTheGame();
        showAMatchWithOneMove();
        String screen = screen();
        assertFalse(screen.matches("(?s).*[٠-٩].*"), screen);
    }

    @Test
    void theHistoryShowsTheDurationInOrdinaryDigits() throws Exception {
        openTheGame();
        var finished = new HistoryRepository.Entry("15/12/2026; 11:00:00", "HARD", 2, "Lina", "Lina, Omar", 3723, 1, List.of("Lina", "Omar"));
        var page = ScreenPlayer.get(() -> {
            var opened = new HistoryPage(() -> {}, () -> {}, entry -> {});
            opened.setEntries(List.of(finished), Set.of());
            return opened;
        });
        assertEquals("01:02:03", ScreenPlayer.get(() -> ScreenPlayer.all(page, JTable.class).get(0).getValueAt(0, 4)));
    }

    private void openTheGame() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        player = new ScreenPlayer(home);
    }

    /** The match is on the screen, and Lina has moved the Knight by four squares. */
    private void showAMatchWithOneMove() throws Exception {
        var engine = new GameEngine(new BoardRepository());
        var match = engine.start(Difficulty.EASY, List.of("Lina", "Omar"), 0, List.of(PlayerColor.RED, PlayerColor.GREEN));
        Positions.place(match, "red-0", 3);
        Positions.roll(engine, match, 4);
        engine.move(match, "red-0");
        ScreenPlayer.get(() -> {
            player.frame.render(match);
            player.frame.showGame();
            return null;
        });
        player.await("the board", () -> player.shown(BoardPanel.class).size() == 1);
    }

    private String screen() throws Exception {
        return ScreenPlayer.get(() -> String.join("\n", player.texts()));
    }
}
