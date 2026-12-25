package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JComboBox;
import javax.swing.JSlider;
import javax.swing.Timer;
import model.RecordedMatch;
import model.Replay;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The replay of an ordinary match, driven with its own buttons. */
class ReplayPlaybackTest {
    @TempDir Path home;
    private final Replay replay = RecordedMatch.withACapture();
    private ScreenPlayer player;
    private ReplayPage page;

    @BeforeEach
    void openTheReplay() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        player = new ScreenPlayer(home);
        page = ScreenPlayer.get(() -> {
            var opened = new ReplayPage(() -> {});
            player.frame.setContentPane(opened);
            player.frame.validate();
            opened.open(replay);
            return opened;
        });
    }

    @AfterEach
    void closeTheReplay() throws Exception {
        if (player == null) return;
        ScreenPlayer.get(() -> { page.close(); return null; });
        player.close();
    }

    @Test
    void everyStepSaysWhatHappened() throws Exception {
        assertFalse(player.offers("PREVIOUS EVENT"), "nothing comes before the setup");
        for (List<String> said : List.of(List.of("Event 2 of 5", "Recorded dice roll", "Regular die: 2"),
                List.of("Event 3 of 5", "Recorded move", "Piece 1 · Ana", "Captured piece 1 · Ben"),
                List.of("Event 4 of 5", "Turn continued"), List.of("Event 5 of 5", "Final rankings"))) {
            player.press("NEXT EVENT");
            for (String part : said) player.awaitText(part);
        }
        assertFalse(player.offers("NEXT EVENT"), "nothing comes after the end");
        player.press("PREVIOUS EVENT");
        player.awaitText("Event 4 of 5");
        player.press("RESTART REPLAY");
        player.awaitText("Match setup");
    }

    @Test
    void playingShowsTheCaptureAndStopsAtTheEnd() throws Exception {
        var steps = new ArrayList<Integer>();
        boolean[] captured = {false};
        var watch = new AtomicReference<Timer>();
        ScreenPlayer.get(() -> {
            fastest();
            slider().addChangeListener(event -> steps.add(slider().getValue()));
            watch.set(new Timer(10, event -> captured[0] |= board().isCapturePlaying()));
            watch.get().start();
            return null;
        });
        try {
            player.press("PLAY REPLAY");
            player.await("the end", () -> slider().getValue() == 4 && player.offers("PLAY REPLAY"));
        } finally {
            watch.get().stop();
        }
        assertEquals(List.of(1, 2, 3, 4), steps);
        assertTrue(captured[0], "the capture is played and not only shown afterwards");
        player.press("PLAY REPLAY");
        player.await("the replay from its beginning", () -> steps.contains(0));
    }

    @Test
    void pausingKeepsTheStep() throws Exception {
        player.press("PLAY REPLAY");
        player.press("PAUSE REPLAY");
        player.await("the pause", () -> player.offers("PLAY REPLAY"));
        int step = ScreenPlayer.get(() -> slider().getValue());
        Thread.sleep(1_000);
        assertEquals(step, ScreenPlayer.get(() -> slider().getValue()));
    }

    private void fastest() {
        for (JComboBox<?> box : ScreenPlayer.all(page, JComboBox.class)) box.setSelectedIndex(box.getItemCount() - 1);
    }

    private BoardPanel board() { return ScreenPlayer.all(page, BoardPanel.class).get(0); }
    private JSlider slider() { return ScreenPlayer.all(page, JSlider.class).get(0); }
}
