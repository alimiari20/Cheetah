package view;

import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.GameSession;
import model.PlayerColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.event.KeyEvent;
import java.awt.geom.Area;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Raghad Tarabeh / Iteration 3 (bonus): the accessibility button, its colour profiles and the player symbols.
 * The palettes are checked with the colour-blindness simulation of Machado, Oliveira and Fernandes (2009),
 * severity 1.0, and the CIELAB colour difference (Delta E 1976).
 */
class AccessibilityTest {
    private static final PlayerColor[] TEAMS = PlayerColor.values();
    private static final double[][] PROTAN = {{0.152286, 1.052583, -0.204868}, {0.114503, 0.786281, 0.099216}, {-0.003882, -0.048116, 1.051998}};
    private static final double[][] DEUTAN = {{0.367322, 0.860646, -0.227968}, {0.280085, 0.672501, 0.047413}, {-0.011820, 0.042940, 0.968881}};
    private static final double[][] TRITAN = {{1.255528, -0.076749, -0.178779}, {-0.078411, 0.930809, 0.147602}, {0.004733, 0.691367, 0.303900}};

    private Preferences settings;

    @BeforeEach
    void freshSettings() {
        settings = Preferences.userRoot().node("/com/cheetahludo/test/" + UUID.randomUUID());
        Accessibility.load(settings);
    }

    @AfterEach
    void originalColours() throws Exception {
        SwingUtilities.invokeAndWait(() -> Messages.apply(false));
        Accessibility.reset();
        settings.removeNode();
        Accessibility.load(Preferences.userRoot().node("/com/cheetahludo/test/" + UUID.randomUUID()));
    }

    // UT-RT-40
    @Test
    void eachProfileKeepsTheTeamsApartForItsKindOfColourBlindness() {
        check(Accessibility.Profile.PROTANOPIA, PROTAN);
        check(Accessibility.Profile.DEUTERANOPIA, DEUTAN);
        check(Accessibility.Profile.TRITANOPIA, TRITAN);
    }

    private static void check(Accessibility.Profile profile, double[][] blindness) {
        double chosen = closestPair(profile, blindness), original = closestPair(Accessibility.Profile.DEFAULT, blindness);
        assertTrue(chosen >= 45, profile + ": two teams are only " + chosen + " apart");
        assertTrue(chosen >= original * 1.4, profile + " must clearly beat the original colours (" + original + ")");
    }

    // UT-RT-41
    @Test
    void theGreyscaleTeamsDifferInLightness() {
        double closest = Double.MAX_VALUE;
        for (int i = 0; i < 4; i++) for (int j = i + 1; j < 4; j++) {
            double a = lab(Accessibility.Profile.ACHROMATOPSIA.color(TEAMS[i]), null)[0];
            double b = lab(Accessibility.Profile.ACHROMATOPSIA.color(TEAMS[j]), null)[0];
            closest = Math.min(closest, Math.abs(a - b));
        }
        assertTrue(closest >= 20, "greyscale teams too close in lightness: " + closest);
        for (PlayerColor team : TEAMS) {
            Color c = Accessibility.Profile.ACHROMATOPSIA.color(team);
            assertEquals(c.getRed(), c.getGreen(), team + " is not grey");
            assertEquals(c.getGreen(), c.getBlue(), team + " is not grey");
        }
    }

    // UT-RT-42
    @Test
    void everyProfileStaysClearForNormalVisionAndTheDefaultIsTheOriginal() {
        for (Accessibility.Profile profile : Accessibility.Profile.values())
            assertTrue(closestPair(profile, null) >= 20, profile + " is too close for normal vision");
        assertEquals(new Color(230, 24, 50), Accessibility.Profile.DEFAULT.color(PlayerColor.RED));
        assertEquals(new Color(6, 158, 103), Accessibility.Profile.DEFAULT.color(PlayerColor.GREEN));
        assertEquals(new Color(255, 179, 13), Accessibility.Profile.DEFAULT.color(PlayerColor.YELLOW));
        assertEquals(new Color(27, 111, 236), Accessibility.Profile.DEFAULT.color(PlayerColor.BLUE));
    }

    // UT-RT-43
    @Test
    void theChoiceLastsWhileTheGameIsOpenAndTheNextStartIsOriginal() {
        Accessibility.setProfile(Accessibility.Profile.TRITANOPIA);
        Accessibility.setSymbols(true);
        assertEquals(Accessibility.Profile.TRITANOPIA, Accessibility.profile(), "the choice works while the game is open");
        assertTrue(Accessibility.symbols());
        Accessibility.load(settings);                                  // the game starts again on this computer
        assertEquals(Accessibility.Profile.DEFAULT, Accessibility.profile(), "the next start has the original colours");
        assertFalse(Accessibility.symbols());
    }

    // UT-RT-44
    @Test
    void resetGoesBackToTheOriginalColoursWithoutSymbols() {
        Accessibility.setProfile(Accessibility.Profile.ACHROMATOPSIA);
        Accessibility.setSymbols(true);
        Accessibility.reset();
        assertEquals(Accessibility.Profile.DEFAULT, Accessibility.profile());
        assertFalse(Accessibility.symbols());
        Accessibility.load(settings);
        assertEquals(Accessibility.Profile.DEFAULT, Accessibility.profile(), "the reset is saved too");
    }

    // UT-RT-45
    @Test
    void anUnknownSavedProfileFallsBackToTheOriginalColours() {
        settings.put("accessibility.profile", "PURPLE");
        Accessibility.load(settings);
        assertEquals(Accessibility.Profile.DEFAULT, Accessibility.profile());
    }

    // UT-RT-46
    @Test
    void everyTeamColourOfTheGameFollowsTheProfile() {
        for (Accessibility.Profile profile : Accessibility.Profile.values()) {
            Accessibility.setProfile(profile);
            for (PlayerColor team : TEAMS) assertEquals(profile.color(team), Theme.player(team), profile + " " + team);
        }
    }

    // UT-RT-47
    @Test
    void theFourPlayersHaveFourDifferentSymbols() {
        assertEquals("◆", PlayerSymbols.letter(PlayerColor.RED));
        assertEquals("▲", PlayerSymbols.letter(PlayerColor.GREEN));
        assertEquals("●", PlayerSymbols.letter(PlayerColor.BLUE));
        assertEquals("■", PlayerSymbols.letter(PlayerColor.YELLOW));
        // the shapes themselves differ: no shape covers another one
        for (PlayerColor a : TEAMS) for (PlayerColor b : TEAMS) {
            if (a == b) continue;
            Area difference = new Area(PlayerSymbols.shape(a, 50, 50, 40));
            difference.exclusiveOr(new Area(PlayerSymbols.shape(b, 50, 50, 40)));
            assertTrue(area(difference) > 150, a + " and " + b + " look alike");
        }
    }

    // UT-RT-48
    @Test
    void onlyARealChangeUpdatesTheScreens() {
        AtomicInteger updates = new AtomicInteger();
        JPanel screen = new JPanel();
        Accessibility.whenChanged(screen, panel -> updates.incrementAndGet());
        Accessibility.setProfile(Accessibility.Profile.PROTANOPIA);
        Accessibility.setProfile(Accessibility.Profile.PROTANOPIA);
        Accessibility.setSymbols(true);
        Accessibility.setSymbols(true);
        assertEquals(2, updates.get());
        assertNotNull(screen);
    }

    // UT-RT-49
    @Test
    void thePanelChangesTheSettingsAtOnceAndEscClosesIt() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            JFrame owner = new JFrame();
            JDialog panel = AccessibilityPanel.build(owner);
            try {
                @SuppressWarnings("unchecked")
                JComboBox<Accessibility.Profile> profiles = all(panel, JComboBox.class).get(0);
                assertEquals(Accessibility.Profile.values().length, profiles.getItemCount());
                profiles.setSelectedItem(Accessibility.Profile.DEUTERANOPIA);
                assertEquals(Accessibility.Profile.DEUTERANOPIA, Accessibility.profile(), "applied at once");

                JCheckBox symbols = all(panel, JCheckBox.class).stream()
                        .filter(b -> Accessibility.Option.SYMBOLS.label.equals(b.getAccessibleContext().getAccessibleName()))
                        .findFirst().orElseThrow();
                symbols.doClick(0);
                assertTrue(Accessibility.symbols());

                button(panel, "RESET ALL SETTINGS").doClick(0);
                assertEquals(Accessibility.Profile.DEFAULT, Accessibility.profile());
                assertFalse(symbols.isSelected(), "the switch shows the reset too");
                assertEquals(Accessibility.Profile.DEFAULT, profiles.getSelectedItem());

                JComponent root = (JComponent) panel.getContentPane();
                Object action = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                        .get(javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0));
                assertEquals("close", action);
                root.getActionMap().get("close").actionPerformed(null);
                assertTrue(!panel.isDisplayable() || Boolean.TRUE.equals(panel.getRootPane().getClientProperty("closing")),
                        "Esc closes the panel");
            } finally {
                panel.dispose();
                owner.dispose();
            }
        });
    }

    // UT-RT-50
    @Test
    void theGameScreenHasTheAccessibilityButtonWithAltA() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            Messages.apply(false);
            GameFrame frame = new GameFrame();
            try {
                frame.showGame();
                List<AbstractButton> found = new ArrayList<>();
                for (AbstractButton b : all(frame.getContentPane(), AbstractButton.class))
                    if (AccessibilityPanel.BUTTON_TEXT.equals(b.getToolTipText())) found.add(b);
                assertEquals(1, found.size(), "one accessibility button");
                assertEquals(KeyEvent.VK_A, found.get(0).getMnemonic());
                assertFalse(found.get(0).isFocusable(), "Space and Enter keep rolling the dice");
            } finally {
                frame.showMainMenu();
                frame.dispose();
            }
        });
    }

    // UT-RT-51
    @Test
    void theBoardShowsTheSymbolsAndTheNewColoursAtOnce() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        GameSession game = new GameEngine(new BoardRepository()).start(Difficulty.MEDIUM, List.of("Red", "Green", "Yellow", "Blue"));
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            Messages.apply(false);
            GameFrame frame = new GameFrame();
            try {
                frame.showGame();
                frame.render(game, false);
                BoardPanel board = (BoardPanel) field(frame, "boardPanel");
                board.setSize(710, 710);
                BufferedImage plain = paint(board);
                Accessibility.setSymbols(true);
                BufferedImage withSymbols = paint(board);
                assertTrue(changed(plain, withSymbols) > 2000, "symbols on heroes, castles and paths");
                Accessibility.setProfile(Accessibility.Profile.ACHROMATOPSIA);
                BufferedImage grey = paint(board);
                assertTrue(changed(withSymbols, grey) > 5000, "the board takes the new colours at once");
                assertFalse(hasColour(grey, Accessibility.Profile.DEFAULT.color(PlayerColor.RED)),
                        "no original red is left in greyscale");
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            } finally {
                frame.showMainMenu();
                frame.dispose();
            }
        });
    }

    // UT-RT-52
    @Test
    void everyAccessibilityTextHasAHebrewTranslation() throws Exception {
        List<String> texts = new ArrayList<>(List.of(AccessibilityPanel.BUTTON_TEXT, "ACCESSIBILITY", "Close (Esc)",
                "Colour profile", "New team colours that stay apart for this kind of colour blindness.",
                "Player symbols: Red ◆  Green ▲  Blue ●  Yellow ■",
                "A symbol on every hero, castle, home path, player card and in LAST MOVES.",
                "RESET ALL SETTINGS", "Preview of the four players"));
        for (Accessibility.Profile profile : Accessibility.Profile.values()) texts.add(profile.label);
        SwingUtilities.invokeAndWait(() -> {
            Messages.apply(true);
            Set<String> hebrew = new HashSet<>();
            for (String text : texts) {
                assertNotEquals(text, Messages.get(text), text);
                hebrew.add(Messages.get(text));
            }
            assertEquals(texts.size(), hebrew.size(), "every text has its own translation");
        });
    }

    // --- helpers ---

    private static double closestPair(Accessibility.Profile profile, double[][] blindness) {
        double closest = Double.MAX_VALUE;
        for (int i = 0; i < 4; i++) for (int j = i + 1; j < 4; j++) {
            double[] a = lab(profile.color(TEAMS[i]), blindness), b = lab(profile.color(TEAMS[j]), blindness);
            closest = Math.min(closest, Math.sqrt(Math.pow(a[0] - b[0], 2) + Math.pow(a[1] - b[1], 2) + Math.pow(a[2] - b[2], 2)));
        }
        return closest;
    }

    /** CIELAB of a colour as seen with the given colour blindness (null: normal vision). */
    private static double[] lab(Color color, double[][] blindness) {
        double[] rgb = {linear(color.getRed()), linear(color.getGreen()), linear(color.getBlue())};
        if (blindness != null) {
            double[] seen = new double[3];
            for (int i = 0; i < 3; i++)
                seen[i] = Math.max(0, Math.min(1, blindness[i][0] * rgb[0] + blindness[i][1] * rgb[1] + blindness[i][2] * rgb[2]));
            rgb = seen;
        }
        double x = (0.4124 * rgb[0] + 0.3576 * rgb[1] + 0.1805 * rgb[2]) / 0.95047;
        double y = 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2];
        double z = (0.0193 * rgb[0] + 0.1192 * rgb[1] + 0.9505 * rgb[2]) / 1.08883;
        return new double[]{116 * f(y) - 16, 500 * (f(x) - f(y)), 200 * (f(y) - f(z))};
    }

    private static double linear(int channel) {
        double v = channel / 255.0;
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static double f(double t) { return t > 0.008856 ? Math.cbrt(t) : 7.787 * t + 16 / 116.0; }

    private static double area(Area shape) {
        int inside = 0;
        for (int y = 0; y < 100; y++) for (int x = 0; x < 100; x++) if (shape.contains(x + .5, y + .5)) inside++;
        return inside;
    }

    private static BufferedImage paint(BoardPanel board) {
        BufferedImage image = new BufferedImage(710, 710, BufferedImage.TYPE_INT_ARGB);
        board.paint(image.getGraphics());
        return image;
    }

    private static int changed(BufferedImage a, BufferedImage b) {
        int count = 0;
        for (int y = 0; y < a.getHeight(); y++) for (int x = 0; x < a.getWidth(); x++) if (a.getRGB(x, y) != b.getRGB(x, y)) count++;
        return count;
    }

    private static boolean hasColour(BufferedImage image, Color colour) {
        int rgb = colour.getRGB() | 0xFF000000;
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++)
            if ((image.getRGB(x, y) | 0xFF000000) == rgb && (image.getRGB(x, y) >>> 24) == 255) return true;
        return false;
    }

    private static JButton button(Container root, String text) {
        for (JButton b : all(root, JButton.class)) if (Messages.get(text).equals(b.getText())) return b;
        throw new AssertionError("no button " + text);
    }

    private static <T extends Component> List<T> all(Container root, Class<T> type) {
        List<T> found = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) found.add(type.cast(child));
            if (child instanceof Container inner) found.addAll(all(inner, type));
        }
        return found;
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
}
