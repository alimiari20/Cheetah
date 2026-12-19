package view;

import model.Board;
import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.GameSession;
import model.Piece;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Raghad Tarabeh / Iteration 3 (bonus): the accessibility sidebar — hero, symbol and text sizes, player symbols
 * and patterns, bold text, readable font, larger buttons, dark mode and reduce motion.
 * Every test works on its own temporary settings, so the settings of this computer are not touched.
 */
class VisualAccessibilityTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());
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
        Accessibility.load(Preferences.userRoot().node("/com/cheetahludo/test/" + UUID.randomUUID()));
    }

    // UT-RT-55
    @Test
    void everySettingWorksNowAndTheNextStartIsOriginal() throws Exception {
        settings.putInt("accessibility.text_size", 175);                // saved by an older version of the game
        settings.putBoolean("accessibility.symbols", true);
        Accessibility.load(settings);
        assertTrue(Accessibility.isDefault(), "an old saved choice does not come back");
        assertEquals(0, java.util.Arrays.stream(settings.keys()).filter(k -> k.startsWith("accessibility.")).count(),
                "and it is removed");
        SwingUtilities.invokeAndWait(() -> {
            Accessibility.setProfile(Accessibility.Profile.DEUTERANOPIA);
            for (Accessibility.Option option : Accessibility.Option.values()) Accessibility.set(option, !option.standard);
            for (Accessibility.Size size : Accessibility.Size.values())
                Accessibility.set(size, size.steps[size.steps.length - 1]);
        });
        assertEquals(Accessibility.Profile.DEUTERANOPIA, Accessibility.profile(), "every choice works while the game is open");
        for (Accessibility.Option option : Accessibility.Option.values())
            assertEquals(!option.standard, Accessibility.on(option), option.name());
        for (Accessibility.Size size : Accessibility.Size.values())
            assertEquals(size.steps[size.steps.length - 1], Accessibility.size(size), size.name());
        Accessibility.load(settings);                                   // the game starts again on this computer
        assertTrue(Accessibility.isDefault(), "the next start has the original look");
    }

    // UT-RT-56
    @Test
    void theSizesHaveTheirStepsAndSnapToThem() throws Exception {
        assertArrayEquals(new int[]{100, 110, 120, 130}, Accessibility.Size.TOKEN_SIZE.steps);
        assertArrayEquals(new int[]{100, 125, 150, 175, 200}, Accessibility.Size.SYMBOL_SIZE.steps);
        assertArrayEquals(new int[]{100, 125, 150, 175}, Accessibility.Size.TEXT_SIZE.steps);
        Accessibility.Size hero = Accessibility.Size.TOKEN_SIZE;
        assertEquals(120, hero.next(110, 1));
        assertEquals(130, hero.next(130, 1), "no step past the biggest");
        assertEquals(100, hero.next(100, -1), "no step under 100 %");
        SwingUtilities.invokeAndWait(() -> {
            Accessibility.set(hero, 118);
            assertEquals(120, Accessibility.size(hero), "a value between steps goes to the nearest step");
        });
    }

    // UT-RT-57
    @Test
    void everyHeroSizeStepMakesTheHeroVisiblyBigger() {
        // the art is drawn in whole pixels; before, 110 % and 125 % looked the same as 100 %
        for (double diameter : new double[]{20, 26, 32, 44}) {
            int last = 0;
            int normal = heroHeight(diameter, 1);
            for (int step : Accessibility.Size.TOKEN_SIZE.steps) {
                double grow = step / 100.0;
                int height = heroHeight(diameter * grow, grow);
                assertTrue(height > last, diameter + " px, " + step + " %: bigger than the step before");
                assertEquals(normal * grow, height, normal * .08 + 1, diameter + " px, " + step + " %: grows by its own ratio");
                last = height;
            }
        }
    }

    // UT-RT-58
    @Test
    void biggerHeroesHaveBiggerClickAreasAndHeroesOnOneSquareStaySeparate() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        GameSession game = rolledThree();
        SwingUtilities.invokeAndWait(() -> withGame(game, (frame, board) -> {
            paint(board);
            double normal = hitOf(board, "red-0")[2];
            Accessibility.set(Accessibility.Size.TOKEN_SIZE, 130);
            paint(board);
            // the hero grows as far as its square allows (AccessibilityFitTest), at most by the chosen 130 %
            double grown = hitOf(board, "red-0")[2] / normal;
            assertTrue(grown > 1.05 && grown <= 1.3 + 1e-9, "the click area grows with the hero: " + grown);

            place(game, "red-1", 0);                                   // two heroes on the same square
            board.setSession(game);
            board.cancelHop();                                         // stand still (no walk animation)
            paint(board);
            double[] a = hitOf(board, "red-0"), b = hitOf(board, "red-1");
            assertTrue(Math.hypot(a[0] - b[0], a[1] - b[1]) > 5, "the two heroes stand apart");
            AtomicReference<String> chosen = new AtomicReference<>();
            board.setOnSelect(chosen::set);
            click(board, a[0], a[1]);
            assertEquals("red-0", chosen.get());
            click(board, b[0], b[1]);
            assertEquals("red-1", chosen.get(), "each hero can still be picked on its own");
        }));
    }

    // UT-RT-59
    @Test
    void symbolSizeAndPatternsChangeTheBoard() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        GameSession game = engine.start(Difficulty.MEDIUM, List.of("Red", "Green", "Yellow", "Blue"));
        SwingUtilities.invokeAndWait(() -> withGame(game, (frame, board) -> {
            Accessibility.setSymbols(true);
            BufferedImage before = paint(board);
            Accessibility.set(Accessibility.Size.SYMBOL_SIZE, 200);
            assertTrue(changed(before, before = paint(board)) > 1500, "bigger symbols and icons");
            Accessibility.set(Accessibility.Option.PATTERNS, true);
            assertTrue(changed(before, before = paint(board)) > 1500, "team patterns");
            Accessibility.reset();
            Accessibility.setSymbols(true);
            assertTrue(changed(before, paint(board)) > 1500, "back to normal symbols without patterns");
        }));
    }

    // UT-RT-60
    @Test
    void textSizeBoldTextReadableFontAndLargerButtonsApplyToTheScreens() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            assertEquals(12, Theme.font(12, Font.PLAIN).getSize());
            JLabel label = new JLabel("x");
            label.setFont(Theme.font(12, Font.PLAIN));
            JButton button = new JButton("ROLL");
            button.setPreferredSize(new Dimension(100, 30));
            JPanel screen = new JPanel();
            screen.add(label);
            screen.add(button);
            JFrame window = new JFrame();                               // an open window: it is updated after each change
            window.add(screen);
            window.pack();
            window.setSize(600, 200);                                   // room for the bigger button
            window.validate();

            Accessibility.set(Accessibility.Size.TEXT_SIZE, 150);
            TextScale.apply(screen);
            assertEquals(18, label.getFont().getSize(), "a font made before the change grows too");
            assertEquals(18, Theme.font(12, Font.PLAIN).getSize(), "new fonts are made at 150 %");
            assertEquals(new Dimension(150, 45), button.getPreferredSize(), "fixed-size buttons grow with the text");

            Accessibility.set(Accessibility.Size.TEXT_SIZE, 175);
            TextScale.apply(screen);
            assertEquals(21, label.getFont().getSize(), "up to 175 %");

            Accessibility.set(Accessibility.Option.BOLD_TEXT, true);
            TextScale.apply(screen);
            assertTrue(label.getFont().isBold());
            assertTrue(Theme.font(12, Font.PLAIN).isBold());

            Accessibility.set(Accessibility.Option.READABLE_FONT, true);
            assertTrue(Set.of("Verdana", "SansSerif").contains(Theme.font(12, Font.PLAIN).getName()));

            Accessibility.reset();
            TextScale.apply(screen);
            assertEquals(12, label.getFont().getSize(), "back to the original size");
            assertFalse(label.getFont().isBold());
            assertEquals(new Dimension(100, 30), button.getPreferredSize());

            Accessibility.set(Accessibility.Option.LARGE_BUTTONS, true);
            TextScale.apply(screen);
            assertEquals(new Dimension(115, 35), button.getPreferredSize(), "Larger buttons: 15 % bigger");
            window.dispose();
        });
    }

    // UT-RT-61
    @Test
    void reduceMotionMovesTheHeroAtOnce() throws Exception {
        GameSession game = rolledThree();
        SwingUtilities.invokeAndWait(() -> {
            try {
                BoardPanel board = new BoardPanel(false);
                board.setSession(game);
                place(game, "red-0", 3);
                board.setSession(game);
                assertEquals("red-0", field(board, "hopPieceId"), "normally the hero walks");
                board.cancelHop();

                Accessibility.set(Accessibility.Option.REDUCE_MOTION, true);
                place(game, "red-0", 6);
                board.setSession(game);
                assertNull(field(board, "hopPieceId"), "with Reduce motion it is drawn at once in its new place");
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        });
    }

    // UT-RT-62
    @Test
    void withBigTextTheGameScreenKeepsTheAccessibilityButtonAndWidensItsColumns() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            GameFrame frame = new GameFrame();
            try {
                frame.showGame();
                Accessibility.set(Accessibility.Size.TEXT_SIZE, 175);         // the top row keeps the ♿ button with any text size
                AbstractButton access = all(frame.getContentPane(), AbstractButton.class).stream()
                        .filter(b -> AccessibilityPanel.BUTTON_TEXT.equals(b.getToolTipText())).findFirst().orElseThrow();
                assertEquals(new Dimension(48, 30), access.getPreferredSize());
                assertTrue(GameFrame.columnWidth() > 236, "the side columns get a little wider for big text");
                Accessibility.reset();

                frame.setSize(1366, 768);                                    // paused: the sidebar can still be opened
                frame.setVisible(true);
                frame.validate();
                frame.setPaused(true);
                assertTrue(frame.isPaused());
                Component overlay = frame.getGlassPane();
                java.awt.Point middle = SwingUtilities.convertPoint(access, access.getWidth() / 2, access.getHeight() / 2, overlay);
                assertTrue(overlay.contains(middle.x, middle.y), "the pause layer covers the ♿ button too: the pause card has its own");
                JButton fromPause = button((Container) overlay, "♿  ACCESSIBILITY");
                fromPause.doClick(0);
                JDialog sidebar = AccessibilityPanel.openPanel(frame);
                assertNotNull(sidebar, "the pause screen opens the accessibility sidebar");
                assertTrue(frame.isPaused(), "the game stays paused");
                AccessibilityPanel.close(sidebar);
                sidebar.dispose();
                frame.setPaused(false);
            } finally {
                frame.showMainMenu();
                frame.dispose();
            }
        });
    }

    // UT-RT-63
    @Test
    void theSidebarHasAControlForEverySettingAndResetShowsAtOnce() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            JFrame owner = new JFrame();
            JDialog panel = AccessibilityPanel.build(owner);
            try {
                Set<String> switches = new HashSet<>();
                for (JCheckBox box : all(panel, JCheckBox.class)) switches.add(box.getAccessibleContext().getAccessibleName());
                for (Accessibility.Option option : Accessibility.Option.values())
                    assertTrue(switches.contains(option.label), "a switch for " + option.label);
                assertTrue(switches.contains("Dark mode"));
                assertEquals(Accessibility.Option.values().length + 1, switches.size(), "no other switches");
                List<JSlider> sliders = all(panel, JSlider.class);
                Set<String> sliderNames = new HashSet<>();
                for (JSlider slider : sliders) sliderNames.add(slider.getAccessibleContext().getAccessibleName());
                assertEquals(Set.of("Hero size", "Symbol and icon size", "Text size"), sliderNames);
                List<String> headings = List.of("HEROES AND SYMBOLS", "COLOURS", "TEXT AND BUTTONS", "COMFORT");
                for (String heading : headings)
                    assertTrue(all(panel, JButton.class).stream().anyMatch(b -> b.getText().endsWith(heading)), heading);
                for (String gone : List.of("QUICK PROFILES", "BOARD AND ZOOM", "VISUAL HELP"))
                    assertTrue(all(panel, JButton.class).stream().noneMatch(b -> b.getText().endsWith(gone)), gone);

                JSlider heroSlider = sliders.stream()
                        .filter(s -> "Hero size".equals(s.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
                JSlider textSlider = sliders.stream()
                        .filter(s -> "Text size".equals(s.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
                assertFalse(shown(heroSlider, panel) || shown(textSlider, panel), "every section starts closed");
                heading(panel, "HEROES AND SYMBOLS").doClick(0);
                assertTrue(shown(heroSlider, panel), "a click opens the section");
                heading(panel, "TEXT AND BUTTONS").doClick(0);
                assertTrue(shown(textSlider, panel));
                assertFalse(shown(heroSlider, panel), "opening one section closes the others");
                heading(panel, "TEXT AND BUTTONS").doClick(0);
                assertFalse(shown(textSlider, panel), "a second click closes it");
                heroSlider.setValue(2);
                assertEquals(120, Accessibility.size(Accessibility.Size.TOKEN_SIZE), "the slider applies at once");
                JCheckBox symbols = all(panel, JCheckBox.class).stream()
                        .filter(b -> Accessibility.Option.SYMBOLS.label.equals(b.getAccessibleContext().getAccessibleName()))
                        .findFirst().orElseThrow();
                symbols.doClick(0);
                assertTrue(Accessibility.symbols());
                button(panel, "RESET ALL SETTINGS").doClick(0);
                assertTrue(Accessibility.isDefault());
                assertEquals(0, heroSlider.getValue());
                assertFalse(symbols.isSelected(), "the switches show the reset too");
            } finally {
                panel.dispose();
                owner.dispose();
            }
        });
    }

    // UT-RT-64
    @Test
    void everyNewTextHasItsOwnHebrewTranslation() throws Exception {
        List<String> texts = new ArrayList<>(List.of("HEROES AND SYMBOLS", "COLOURS", "TEXT AND BUTTONS", "COMFORT",
                "RESET ALL SETTINGS", "Dark mode", "Closed"));
        for (Accessibility.Option option : Accessibility.Option.values()) texts.add(option.label);
        for (Accessibility.Size size : Accessibility.Size.values()) texts.add(size.label);
        SwingUtilities.invokeAndWait(() -> {
            Messages.apply(true);
            Set<String> hebrew = new HashSet<>();
            for (String text : texts) {
                assertNotEquals(text, Messages.get(text), text);
                assertTrue(hebrew.add(Messages.get(text)), "two texts share one translation: " + text);
            }
        });
    }

    // ---- helpers ----

    private interface GameCheck { void run(GameFrame frame, BoardPanel board) throws ReflectiveOperationException; }

    /** Runs a check on the game screen with the board at 700 x 700. */
    private static void withGame(GameSession game, GameCheck check) {
        Theme.install();
        Messages.apply(false);
        GameFrame frame = new GameFrame();
        try {
            frame.showGame();
            frame.render(game, false);
            BoardPanel board = (BoardPanel) field(frame, "boardPanel");
            board.setSize(700, 700);
            check.run(frame, board);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        } finally {
            frame.showMainMenu();
            frame.dispose();
        }
    }

    /** Height in screen pixels of a hero painted with this diameter and hero size. */
    private static int heroHeight(double diameter, double grow) {
        BufferedImage image = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        BoardPanel.paintHero(g, 0, Color.RED, 100, 100, diameter, false, true, grow);
        g.dispose();
        int top = -1, bottom = -1;
        for (int y = 0; y < image.getHeight(); y++)
            for (int x = 0; x < image.getWidth(); x++)
                if ((image.getRGB(x, y) >>> 24) > 200) {                 // solid art, not the soft shadow
                    if (top < 0) top = y;
                    bottom = y;
                }
        return bottom - top + 1;
    }

    /** An Easy game where Red has one hero on its start square, three in the castle, and rolled a 3. */
    private GameSession rolledThree() throws ReflectiveOperationException {
        GameSession game = engine.start(Difficulty.EASY, List.of("Red", "Green"));
        place(game, "red-0", 0);
        engine.roll(game, new Random() {
            @Override public int nextInt(int bound) { return 2; }
        });
        return game;
    }

    private static void place(GameSession game, String id, int index) throws ReflectiveOperationException {
        Method place = Piece.class.getDeclaredMethod("place", Board.class, int.class);
        place.setAccessible(true);
        place.invoke(game.findPiece(id), game.board(), index);
    }

    private static BufferedImage paint(BoardPanel board) {
        BufferedImage image = new BufferedImage(Math.max(1, board.getWidth()), Math.max(1, board.getHeight()), BufferedImage.TYPE_INT_RGB);
        board.paint(image.getGraphics());
        return image;
    }

    private static int changed(BufferedImage a, BufferedImage b) {
        int count = 0;
        for (int x = 0; x < Math.min(a.getWidth(), b.getWidth()); x++)
            for (int y = 0; y < Math.min(a.getHeight(), b.getHeight()); y++) if (a.getRGB(x, y) != b.getRGB(x, y)) count++;
        return count;
    }

    /** {x, y, radius} of a hero's click area, as the board measured it in its last paint. */
    private static double[] hitOf(BoardPanel board, String id) throws ReflectiveOperationException {
        for (Object hit : (List<?>) field(board, "hitTargets")) {
            if (!id.equals(call(hit, "id"))) continue;
            return new double[]{(double) call(hit, "x"), (double) call(hit, "y"), (double) call(hit, "radius")};
        }
        throw new AssertionError("no click area for " + id);
    }

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        Method method = target.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(target);
    }

    private static void click(BoardPanel board, double x, double y) {
        int px = (int) Math.round(x), py = (int) Math.round(y);
        for (var listener : board.getMouseListeners())
            listener.mouseClicked(new MouseEvent(board, MouseEvent.MOUSE_CLICKED, 0, 0, px, py, 1, false));
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        for (Class<?> type = owner.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(owner);
            } catch (NoSuchFieldException next) {
                // look in the parent class
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static JButton button(Container root, String text) {
        for (JButton b : all(root, JButton.class)) if (text.equals(b.getText())) return b;
        throw new AssertionError("no button " + text);
    }

    private static JButton heading(Container root, String title) {
        for (JButton b : all(root, JButton.class)) if (b.getText() != null && b.getText().endsWith(title)) return b;
        throw new AssertionError("no section " + title);
    }

    /** True when the component and every parent up to the window are visible (its section is open). */
    private static boolean shown(Component c, Container root) {
        for (Component at = c; at != null && at != root; at = at.getParent()) if (!at.isVisible()) return false;
        return true;
    }

    private static <T extends Component> List<T> all(Container root, Class<T> type) {
        List<T> found = new ArrayList<>();
        for (Component c : root.getComponents()) {
            if (type.isInstance(c)) found.add(type.cast(c));
            if (c instanceof Container inner) found.addAll(all(inner, type));
        }
        return found;
    }
}
