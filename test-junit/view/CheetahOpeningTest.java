package view;

import model.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** The orange look of the match against the cheetah, and the cheetah that opens it. */
class CheetahOpeningTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());
    private Preferences settings;
    private GameFrame frame;

    @BeforeEach
    void openGame() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        settings = Preferences.userRoot().node("/com/cheetahludo/test/" + UUID.randomUUID());
        Accessibility.load(settings);
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            frame = new GameFrame();
            frame.setVisible(true);
        });
    }

    @AfterEach
    void closeGame() throws Exception {
        if (frame == null) return;
        SwingUtilities.invokeAndWait(() -> {
            frame.dispose();
            Accessibility.reset();
        });
        assertFalse(Theme.isSunset());
        settings.removeNode();
    }

    private GameSession match(boolean cheetah) {
        GameSession session = engine.startNewGame(Difficulty.MEDIUM, List.of("A", "B"), 0,
                List.of(PlayerColor.RED, PlayerColor.GREEN), new Random(3));
        if (cheetah) GameEngine.releaseCheetah(session, new Random(3));
        return session;
    }

    private CheetahOpening opening() {
        for (var part : frame.getLayeredPane().getComponents()) if (part instanceof CheetahOpening found) return found;
        return null;
    }

    @Test
    void onlyTheMatchAgainstTheCheetahIsOrange() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            frame.render(match(false));
            frame.showGame();
            assertFalse(Theme.isSunset(), "the usual game stays blue");
            frame.showMainMenu();
            frame.render(match(true));
            frame.showGame();
            assertTrue(Theme.isSunset());
            frame.showMainMenu();
            assertFalse(Theme.isSunset(), "blue again on the menu");
        });
    }

    @Test
    void aClickSendsTheCheetahAwayAndLeavingTheMatchDoesToo() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            frame.showCheetahOpening();
            assertNull(opening(), "only over a match");
            frame.render(match(true));
            frame.showGame();
            frame.showCheetahOpening();
            assertTrue(frame.isCheetahOpening());
            CheetahOpening cheetah = opening();
            cheetah.dispatchEvent(new MouseEvent(cheetah, MouseEvent.MOUSE_PRESSED, 0, 0, 5, 5, 1, false));
            assertFalse(frame.isCheetahOpening());
            assertNull(opening());
            frame.showCheetahOpening();
            frame.showMainMenu();
            assertFalse(frame.isCheetahOpening());
            assertNull(opening());
        });
    }

    /** The match opens blue and turns orange behind the cheetah; with reduced motion nothing moves, so it is orange at once. */
    @Test
    void theUsualLookIsShownUntilTheCheetahHasPassed() throws Exception {
        for (boolean reduced : new boolean[]{false, true}) SwingUtilities.invokeAndWait(() -> {
            Accessibility.set(Accessibility.Option.REDUCE_MOTION, reduced);
            frame.showMainMenu();
            frame.render(match(true));
            frame.showGame();
            int orange = pixel();
            Theme.setSunset(false);
            int blue = pixel();
            Theme.setSunset(true);
            assertNotEquals(blue, orange);
            frame.showCheetahOpening();
            assertTrue(Theme.isSunset(), "the match itself is orange already");
            assertTrue(difference(shaded(reduced ? orange : blue), pixel()) < 12);
            opening().close();
            assertEquals(orange, pixel());
        });
    }

    /** The opening darkens the match under it a little. */
    private static int shaded(int color) {
        return Theme.blend(new java.awt.Color(color), new java.awt.Color(20, 6, 2), 120 / 255f).getRGB();
    }

    private static int difference(int first, int second) {
        int sum = 0;
        for (int shift : new int[]{0, 8, 16}) sum += Math.abs((first >> shift & 0xFF) - (second >> shift & 0xFF));
        return sum;
    }

    /** The colour of the header line on the right, where the cheetah comes last. */
    private int pixel() {
        var pane = frame.getLayeredPane();
        var image = new java.awt.image.BufferedImage(pane.getWidth(), pane.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        pane.paint(graphics);
        graphics.dispose();
        return image.getRGB(pane.getWidth() - 3, 3);
    }

    @Test
    void itLeavesByItselfAlsoWithReducedMotion() throws Exception {
        for (boolean reduced : new boolean[]{false, true}) {
            SwingUtilities.invokeAndWait(() -> {
                Accessibility.set(Accessibility.Option.REDUCE_MOTION, reduced);
                frame.render(match(true));
                frame.showGame();
                frame.showCheetahOpening();
                assertTrue(frame.isCheetahOpening());
            });
            long end = System.nanoTime() + 30_000_000_000L;
            boolean[] here = {true};
            while (here[0] && System.nanoTime() < end) {
                Thread.sleep(100);
                SwingUtilities.invokeAndWait(() -> here[0] = frame.isCheetahOpening());
            }
            assertFalse(here[0], "gone without a click, reduced motion " + reduced);
        }
    }

    @Test
    void theCheetahGrowlsAndThenSpeaks() {
        byte[] sound = D13Soundscape.render(D13Soundscape.Cue.CHEETAH);
        int line = (int) (D13Soundscape.LINE_AT * D13Soundscape.RATE) * 2;
        assertTrue(loudest(sound, 0, line) > 3000, "the growl");
        assertTrue(loudest(sound, line, sound.length) > 3000, "the spoken line is part of the game");
        assertTrue(loudest(sound, 0, sound.length) < 32767, "not cut off");
    }

    private static int loudest(byte[] pcm, int from, int to) {
        int most = 0;
        for (int i = from; i < to; i += 2) most = Math.max(most, Math.abs((short) (pcm[i] & 0xFF | pcm[i + 1] << 8)));
        return most;
    }
}
