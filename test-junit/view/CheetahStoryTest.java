package view;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.AbstractButton;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.UUID;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** The story of the cheetah behind the buttons of the main menu. No check here waits for the clock or needs the focus. */
class CheetahStoryTest {
    private Preferences settings;
    private GameFrame frame;

    @BeforeEach
    void freshSettings() {
        settings = Preferences.userRoot().node("/com/cheetahludo/test/" + UUID.randomUUID());
        Accessibility.load(settings);
    }

    @AfterEach
    void defaultsAgain() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            if (frame != null) frame.dispose();
            Messages.apply(false);
            Accessibility.reset();
        });
        settings.removeNode();
    }

    @Test
    void theStoryStartsAndEndsWithTheUsualMenu() {
        assertEquals(0, CheetahStory.seen(0));
        assertEquals(1, CheetahStory.seen(CheetahStory.LENGTH / 2));
        assertEquals(0, CheetahStory.seen(CheetahStory.LENGTH));
        assertTrue(CheetahStory.LENGTH <= 35_000, "short enough to watch");
    }

    @Test
    void everyMomentIsDrawnAtEverySizeInBothLanguages() throws Exception {
        for (boolean hebrew : new boolean[]{false, true}) SwingUtilities.invokeAndWait(() -> {
            Messages.apply(hebrew);
            for (int[] size : new int[][]{{1390, 800}, {874, 560}}) {
                int third = size[0] * 36 / 100;
                Rectangle free = new Rectangle(hebrew ? 0 : third, 0, size[0] - third, size[1]);
                BufferedImage before = null;
                for (int age = 700; age < CheetahStory.LENGTH - 800; age += 900) {
                    BufferedImage now = picture(size, free, age);
                    if (before != null) assertTrue(differences(before, now) > 100, "something moves before " + age);
                    before = now;
                }
            }
        });
    }

    @Test
    void theMusicIsAsLongAsTheStoryAndNotCutOff() {
        byte[] music = D13Soundscape.renderStory();
        assertEquals(CheetahStory.LENGTH / 1000.0, music.length / 2.0 / D13Soundscape.RATE, .01);
        int loudest = 0;
        for (int i = 0; i < music.length; i += 2)
            loudest = Math.max(loudest, Math.abs((short) (music[i] & 0xFF | music[i + 1] << 8)));
        assertTrue(loudest > 5000 && loudest < 25_000, "heard, but quieter than the greeting: " + loudest);
    }

    @Test
    void theMenuStaysUsableWhileTheStoryPlays() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        SwingUtilities.invokeAndWait(() -> {
            int[] played = new int[1];
            PlayerMenuPage page = new PlayerMenuPage(() -> played[0]++, () -> {}, () -> {}, () -> {}, () -> {});
            page.playStory();
            assertTrue(page.storyAge() >= 0);
            button(page, "NEW GAME").doClick();
            assertEquals(1, played[0]);
        });
    }

    @Test
    void theStoryWaitsForTheGreetingAndRestsAfterAMatch() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            frame = new GameFrame();
            frame.setVisible(true);
            frame.showMainMenu();
            frame.showWelcome();
            assertEquals(-1, menu().storyAge(), "the greeting comes first");
            for (Component part : frame.getLayeredPane().getComponents()) if (part instanceof WelcomeBanner banner) banner.close();
        });
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(menu().storyAge() >= 0, "after the greeting");
            frame.showGame();
            frame.showMainMenu();
            assertEquals(-1, menu().storyAge(), "the usual menu first");
        });
    }

    @Test
    void withReducedMotionTheMenuStandsStill() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        SwingUtilities.invokeAndWait(() -> {
            PlayerMenuPage page = new PlayerMenuPage(() -> {}, () -> {}, () -> {}, () -> {}, () -> {});
            page.playStory();
            Accessibility.set(Accessibility.Option.REDUCE_MOTION, true);
            assertEquals(-1, page.storyAge());
        });
    }

    private PlayerMenuPage menu() { return find(frame, PlayerMenuPage.class, null); }

    private static AbstractButton button(Container root, String text) { return find(root, AbstractButton.class, text); }

    private static <T extends Component> T find(Container root, Class<T> type, String text) {
        for (Component part : root.getComponents()) {
            if (type.isInstance(part) && (text == null || text.equals(((AbstractButton) part).getText()))) return type.cast(part);
            T inside = part instanceof Container container ? find(container, type, text) : null;
            if (inside != null) return inside;
        }
        return null;
    }

    private static BufferedImage picture(int[] size, Rectangle free, long age) {
        BufferedImage image = new BufferedImage(size[0], size[1], BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        CheetahStory.paint(g, size[0], size[1], free, 46, age * .002, age);
        g.dispose();
        return image;
    }

    private static int differences(BufferedImage a, BufferedImage b) {
        int count = 0;
        for (int y = 0; y < a.getHeight(); y++)
            for (int x = 0; x < a.getWidth(); x++) if (a.getRGB(x, y) != b.getRGB(x, y)) count++;
        return count;
    }
}
