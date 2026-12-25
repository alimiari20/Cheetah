package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.swing.Icon;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import model.PlayerColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The accessibility sidebar in the game window: where it opens and what its preview promises. */
class AccessibilitySidebarTest {
    @TempDir Path home;
    private final Map<String, String> saved = new HashMap<>();
    private ScreenPlayer player;

    @BeforeEach
    void openTheGame() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        for (String key : Theme.preferences().keys()) saved.put(key, Theme.preferences().get(key, null));
        player = new ScreenPlayer(home);
        ScreenPlayer.get(() -> { Accessibility.reset(); return null; });
    }

    @AfterEach
    void closeTheGame() throws Exception {
        if (player == null) return;
        player.close();
        Theme.preferences().clear();
        saved.forEach(Theme.preferences()::put);
        ScreenPlayer.get(() -> { Accessibility.load(Theme.preferences()); return null; });
    }

    @Test
    void itOpensAtTheSideOfItsButtonAndTheButtonClosesItAgain() throws Exception {
        waitUntilTheGameWindowStandsStill();
        for (boolean hebrew : new boolean[] {false, true}) {
            ScreenPlayer.get(() -> { Messages.apply(hebrew); return null; });
            JDialog panel = ScreenPlayer.get(() -> AccessibilityPanel.show(player.frame.getRootPane()));
            // the window manager needs a moment to put a new window in its place
            player.await("the sidebar at the " + (hebrew ? "right" : "left"),
                    () -> panel.isShowing() && panel.getBounds().equals(side(hebrew, panel.getWidth())));
            ScreenPlayer.get(() -> {
                assertNull(AccessibilityPanel.show(player.frame.getRootPane()), "the second press closes it");
                return null;
            });
            player.await("the closed sidebar", () -> !panel.isDisplayable());
        }
    }

    /** On a busy computer the window manager still moves the new game window for a moment. */
    private void waitUntilTheGameWindowStandsStill() throws Exception {
        var last = new Rectangle();
        int[] calm = {0};
        player.await("the game window in its place", () -> {
            var now = player.frame.getBounds();
            calm[0] = now.equals(last) ? calm[0] + 1 : 0;
            last.setBounds(now);
            return calm[0] == 20;
        });
    }

    /** The strip of this width at one side of the game window, as tall as the window. */
    private Rectangle side(boolean right, int width) {
        var content = player.frame.getContentPane();
        var at = content.getLocationOnScreen();
        return new Rectangle(right ? at.x + content.getWidth() - width : at.x, at.y, width, content.getHeight());
    }

    @Test
    void thePreviewShowsEveryProfileSymbolsAndPatterns() throws Exception {
        ScreenPlayer.get(() -> {
            var preview = new AccessibilityPanel.Preview();
            Set<Integer> looks = new HashSet<>();
            for (var profile : Accessibility.Profile.values()) {
                Accessibility.setProfile(profile);
                Set<Integer> colours = new HashSet<>();
                for (var team : PlayerColor.values()) colours.add(Theme.player(team).getRGB());
                assertEquals(4, colours.size(), "four teams, four colours in " + profile);
                looks.add(picture(preview));
            }
            assertEquals(Accessibility.Profile.values().length, looks.size(), "every profile looks different");
            Accessibility.reset();
            int plain = picture(preview);
            Accessibility.set(Accessibility.Option.PATTERNS, true);
            int patterns = picture(preview);
            Accessibility.setSymbols(true);
            assertEquals(3, Set.of(plain, patterns, picture(preview)).size());
            return null;
        });
    }

    @Test
    void anOpenSwitchDiffersFromAClosedOneInMoreThanItsColour() throws Exception {
        ScreenPlayer.get(() -> {
            var on = new AccessibilityPanel.SwitchIcon(true);
            var off = new AccessibilityPanel.SwitchIcon(false);
            assertTrue(brightness(on, true) > brightness(on, false), "the knob is at the right when it is on");
            assertTrue(brightness(off, false) > brightness(off, true), "and at the left when it is off");
            return null;
        });
    }

    private static int brightness(Icon icon, boolean right) {
        var image = new BufferedImage(icon.getIconWidth() + 4, icon.getIconHeight() + 4, BufferedImage.TYPE_INT_RGB);
        icon.paintIcon(new JCheckBox(), image.getGraphics(), 2, 2);
        int sum = 0, half = image.getWidth() / 2;
        for (int x = right ? half : 0; x < (right ? image.getWidth() : half); x++)
            for (int y = 0; y < image.getHeight(); y++) if ((image.getRGB(x, y) & 0xffffff) == 0xffffff) sum++;
        return sum;
    }

    private static int picture(Component part) {
        part.setSize(part.getPreferredSize());
        var image = new BufferedImage(part.getWidth(), part.getHeight(), BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        part.paint(graphics);
        graphics.dispose();
        return Arrays.hashCode(((DataBufferInt) image.getRaster().getDataBuffer()).getData());
    }
}
