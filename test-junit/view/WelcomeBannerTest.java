package view;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.JLayeredPane;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.UUID;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** The greeting on the main menu, its melody and the moving clouds behind it. */
class WelcomeBannerTest {
    private Preferences settings;

    @BeforeEach
    void freshSettings() {
        settings = Preferences.userRoot().node("/com/cheetahludo/test/" + UUID.randomUUID());
        Accessibility.load(settings);
    }

    @AfterEach
    void defaultsAgain() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Messages.apply(false);
            Accessibility.reset();
        });
        settings.removeNode();
    }

    @Test
    void aClickClosesTheGreeting() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            JLayeredPane pane = new JLayeredPane();
            pane.setSize(1000, 700);
            WelcomeBanner banner = WelcomeBanner.show(pane);
            assertEquals(1, pane.getComponentCount());
            assertTrue(new Rectangle(pane.getSize()).contains(banner.getBounds()));
            banner.dispatchEvent(new MouseEvent(banner, MouseEvent.MOUSE_PRESSED, 0, 0, 5, 5, 1, false));
            assertEquals(0, pane.getComponentCount());
            banner.close();                                       // closing again changes nothing
        });
    }

    @Test
    void theGreetingShowsOnTheMenuAndGoesAwayByItself() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        GameFrame[] frame = new GameFrame[1];
        try {
            SwingUtilities.invokeAndWait(() -> {
                Theme.install();
                frame[0] = new GameFrame();
                frame[0].setVisible(true);
                frame[0].showGame();
                frame[0].showWelcome();
                assertEquals(0, greetings(frame[0]), "never over a match");
                frame[0].showMainMenu();
                frame[0].showWelcome();
                assertEquals(1, greetings(frame[0]));
            });
            long end = System.nanoTime() + 30_000_000_000L;
            int[] left = {1};
            while (left[0] > 0 && System.nanoTime() < end) {
                Thread.sleep(100);
                SwingUtilities.invokeAndWait(() -> left[0] = greetings(frame[0]));
            }
            assertEquals(0, left[0], "gone without a click");
        } finally {
            SwingUtilities.invokeAndWait(() -> frame[0].dispose());
        }
    }

    @Test
    void theGreetingIsTranslatedAndSpokenAfterAMelody() throws Exception {
        SwingUtilities.invokeAndWait(() -> Messages.apply(true));
        assertNotEquals(WelcomeBanner.ENGLISH, Messages.get(WelcomeBanner.ENGLISH));
        byte[] melody = D13Soundscape.render(D13Soundscape.Cue.WELCOME);
        int words = (int) (D13Soundscape.GREETING_AT * D13Soundscape.RATE) * 2;
        assertTrue(loudest(melody, 0, words) > 5000, "the melody");
        assertTrue(loudest(melody, words, melody.length) > 15000, "the spoken greeting is part of the game");
        assertTrue(loudest(melody, 0, melody.length) < 32767, "not cut off");
    }

    private static int loudest(byte[] pcm, int from, int to) {
        int most = 0;
        for (int i = from; i < to; i += 2) most = Math.max(most, Math.abs((short) (pcm[i] & 0xFF | pcm[i + 1] << 8)));
        return most;
    }

    @Test
    void theCloudsMoveOnlyInsideTheirStrip() {
        for (int[] size : new int[][]{{1390, 800}, {874, 560}, {1000, 900}}) {
            BufferedImage before = scene(size, 0), after = scene(size, 25);
            Rectangle strip = Savanna.cloudArea(size[0], size[1]);
            int moved = 0;
            for (int y = 0; y < size[1]; y++)
                for (int x = 0; x < size[0]; x++)
                    if (before.getRGB(x, y) != after.getRGB(x, y)) {
                        moved++;
                        assertTrue(strip.contains(x, y), x + "," + y + " lies outside " + strip);
                    }
            assertTrue(moved > 0, "the clouds moved");
        }
    }

    private static BufferedImage scene(int[] size, double drift) {
        BufferedImage image = new BufferedImage(size[0], size[1], BufferedImage.TYPE_INT_RGB);
        Savanna.paint(image.createGraphics(), size[0], size[1], drift);
        return image;
    }

    private static int greetings(GameFrame frame) {
        int count = 0;
        for (var part : frame.getLayeredPane().getComponents()) if (part instanceof WelcomeBanner) count++;
        return count;
    }
}
