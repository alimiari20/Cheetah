package view;

import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.GameSession;
import model.PlayerColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Raghad Tarabeh / Iteration 3 (bonus): accessibility sizes that must still fit - the day/night switch next to the
 * clock, bigger heroes on their squares - and the short tumble of the dice. Each test uses its own temporary
 * settings, so the settings of this computer are not touched.
 */
class AccessibilityFitTest {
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

    // UT-RT-188
    @ParameterizedTest
    @CsvSource({"true,100,false", "true,150,false", "true,175,false", "false,175,false", "true,175,true"})
    void theDayNightSwitchNeverCoversTheClock(boolean largerButtons, int textSize, boolean hebrew) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            Messages.apply(hebrew);
            GameFrame frame = new GameFrame();
            try {
                frame.setSize(1366, 768);
                frame.setVisible(true);
                frame.showGame();
                Accessibility.set(Accessibility.Option.LARGE_BUTTONS, largerButtons);
                Accessibility.set(Accessibility.Size.TEXT_SIZE, textSize);
                frame.validate();
                JComponent toggle = all(frame.getContentPane(), JComponent.class).stream()
                        .filter(c -> c.getClass().getSimpleName().equals("ThemeSwitch") && c.isShowing())
                        .findFirst().orElseThrow();
                JLabel clock = all(frame.getContentPane(), JLabel.class).stream()
                        .filter(l -> l.isShowing() && l.getText() != null && l.getText().contains("00:00"))
                        .findFirst().orElseThrow();
                Container row = toggle.getParent().getParent();
                assertSame(row, clock.getParent(), "the clock and the switch share the top row");
                Rectangle switchBox = SwingUtilities.convertRectangle(toggle.getParent(), toggle.getBounds(), row);
                assertFalse(switchBox.intersects(clock.getBounds()), "the switch covers the clock");
                assertTrue(switchBox.height <= row.getHeight(), "the switch is taller than its row");
                int text = clock.getFontMetrics(clock.getFont()).stringWidth(clock.getText());
                assertTrue(text <= clock.getWidth(), "the clock is cut off: " + clock.getText());
                if (largerButtons) assertTrue(toggle.getWidth() > 68, "the switch still grows with Larger buttons");
            } finally {
                frame.showMainMenu();
                frame.dispose();
            }
        });
    }

    // UT-RT-189
    @ParameterizedTest
    @CsvSource({"MEDIUM,700", "MEDIUM,1000", "MEDIUM,1400", "HARD,600", "HARD,1000", "HARD,1400", "EASY,700"})
    void aBiggerHeroIsNotBiggerThanItsSquare(Difficulty level, int pixels) throws Exception {
        GameEngine engine = new GameEngine(new BoardRepository());
        SwingUtilities.invokeAndWait(() -> {
            int[] normal = null;
            double square = 0;
            for (int size : new int[]{100, 110, 120, 130}) {
                Accessibility.set(Accessibility.Size.TOKEN_SIZE, size);
                GameSession game = engine.start(level, List.of("Red", "Blue"), 0, List.of(PlayerColor.RED, PlayerColor.BLUE));
                BufferedImage empty = paint(game, pixels);
                place(game, "red-0", 20);
                BoardPanel board = new BoardPanel(false);
                board.setSize(pixels, pixels);
                board.setSession(game);
                BufferedImage withHero = paint(board, pixels);
                if (size == 100) square = squareOf(board, "red-0");
                double[] hero = heroBox(empty, withHero, board, "red-0", square);
                if (size == 100) normal = new int[]{(int) hero[2], (int) hero[3]};
                String at = level.name() + " " + pixels + "px, hero size " + size + "%";
                assertTrue(hero[2] >= normal[0] && hero[3] >= normal[1], at + ": never smaller than the normal hero");
                if (hero[2] > normal[0] || hero[3] > normal[1]) {
                    assertTrue(hero[2] <= square && hero[3] <= square,
                            at + ": " + (int) hero[2] + "x" + (int) hero[3] + " is bigger than the square " + square);
                }
            }
        });
    }

    // UT-RT-191
    @Test
    void onA1280x720ScreenTheDiceCardShowsEverythingAndTheBottomPlayersLineUp() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        GameEngine engine = new GameEngine(new BoardRepository());
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            GameFrame frame = new GameFrame();
            try {
                frame.setSize(1280, 672);                               // a maximized window on a 1280 x 720 screen
                frame.setVisible(true);
                frame.showGame();
                GameSession game = engine.start(Difficulty.MEDIUM, List.of("Player 1", "Player 2", "Player 3", "Player 4"));
                engine.roll(game, new java.util.Random() {                // a six: the card shows the most lines
                    private boolean first = true;
                    @Override public int nextInt(int bound) { int face = first ? 5 : 0; first = false; return face; }
                });
                frame.render(game, false);
                frame.validate();
                Container root = frame.getContentPane();
                javax.swing.JScrollPane dice = all(root, javax.swing.JScrollPane.class).stream()
                        .filter(Component::isShowing)
                        .min(java.util.Comparator.comparingInt(pane -> SwingUtilities.convertPoint(pane, 0, 0, root).x))
                        .orElseThrow();
                assertTrue(dice.getViewport().getView().getPreferredSize().height <= dice.getViewport().getHeight(),
                        "the dice card needs no scrolling");
                List<Rectangle> players = all(root, JComponent.class).stream()
                        .filter(c -> c.isShowing() && c.getClass().getSimpleName().equals("PlayerCard"))
                        .map(c -> SwingUtilities.convertRectangle(c.getParent(), c.getBounds(), root)).toList();
                int bottom = players.stream().mapToInt(r -> r.y).max().orElseThrow();
                List<Rectangle> low = players.stream().filter(r -> r.y == bottom).toList();
                assertEquals(2, low.size(), "Player 4 and Player 3 stand on the same line");
                Component card = dice.getParent();
                while (!card.getClass().getSimpleName().equals("GlassCard")) card = card.getParent();
                Rectangle diceCard = SwingUtilities.convertRectangle(card.getParent(), card.getBounds(), root);
                assertTrue(bottom - (diceCard.y + diceCard.height) >= 8, "a gap stays between the dice card and Player 4");
            } finally {
                frame.showMainMenu();
                frame.dispose();
            }
        });
    }

    // UT-RT-192
    @Test
    void pausingDarkensTheWholeWindowTheTopRowToo() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            GameFrame frame = new GameFrame();
            try {
                frame.setSize(1280, 672);
                frame.setVisible(true);
                frame.showGame();
                frame.validate();
                frame.setPaused(true);
                Component overlay = frame.getGlassPane();
                List<Component> top = new ArrayList<>(all(frame.getContentPane(), javax.swing.AbstractButton.class).stream()
                        .filter(b -> b.isShowing() && SwingUtilities.convertPoint(b, 0, 0, overlay).y < 60).toList());
                top.addAll(all(frame.getContentPane(), javax.swing.JComboBox.class).stream().filter(Component::isShowing).toList());
                assertTrue(top.size() >= 5, "MENU, pause, ♿, the day/night switch and the language box");
                for (Component control : top) {
                    java.awt.Point middle = SwingUtilities.convertPoint(control, control.getWidth() / 2, control.getHeight() / 2, overlay);
                    assertTrue(overlay.contains(middle.x, middle.y), "the pause layer covers " + control.getClass().getSimpleName());
                }
                BufferedImage dark = new BufferedImage(overlay.getWidth(), overlay.getHeight(), BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = dark.createGraphics();
                overlay.paint(g);
                g.dispose();
                assertTrue((dark.getRGB(overlay.getWidth() - 5, 5) >>> 24) > 0, "the top corner is darkened too");
                frame.setPaused(false);
            } finally {
                frame.showMainMenu();
                frame.dispose();
            }
        });
    }

    // UT-RT-193
    @Test
    void aNewStartClearsOnlyTheAccessibilityChoices() throws Exception {
        settings.putBoolean("darkMode", false);                          // the day/night switch, saved beside them
        settings.put("language", "he");                                  // the language box
        settings.putInt("accessibility.text_size", 150);                 // a choice saved by an older version
        settings.put("accessibility.profile", "TRITANOPIA");
        Accessibility.load(settings);                                    // the game starts again
        assertTrue(Accessibility.isDefault(), "the accessibility choices are back to the original");
        assertEquals(List.of(), Arrays.stream(settings.keys()).filter(k -> k.startsWith("accessibility.")).toList());
        assertFalse(settings.getBoolean("darkMode", true), "day/night is kept");
        assertEquals("he", settings.get("language", "en"), "the language is kept");
    }

    // UT-RT-190
    @Test
    @Timeout(20)
    void theDieTumblesBrieflyInsideItsBoxAndSettlesOnTheRoll() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        GameFrame.DieFace[] die = new GameFrame.DieFace[1];
        JFrame[] window = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            window[0] = new JFrame();
            die[0] = new GameFrame.DieFace();
            window[0].add(die[0]);
            window[0].pack();
            window[0].setVisible(true);
            die[0].roll(4);
            assertTrue(die[0].isTumbling(), "a new roll makes the die tumble");
        });
        try {
            long start = System.nanoTime();
            int outside = 0;
            while (onSwing(() -> die[0].isTumbling())) {
                assertTrue(System.nanoTime() - start < 10_000_000_000L, "the tumble ends after a short moment");
                outside += pixelsOutsideTheBox(die[0]);
                Thread.sleep(15);
            }
            assertEquals(0, outside, "the tumbling die stays inside its box");
            BufferedImage settled = onSwing(() -> picture(die[0]));
            SwingUtilities.invokeAndWait(() -> die[0].setValue(4));
            assertArrayEquals(pixels(onSwing(() -> picture(die[0]))), pixels(settled), "it settles on the rolled face");

            SwingUtilities.invokeAndWait(() -> {
                Accessibility.set(Accessibility.Option.REDUCE_MOTION, true);
                die[0].roll(6);
                assertFalse(die[0].isTumbling(), "with Reduce motion the result is shown at once");
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> window[0].dispose());
        }
    }

    private static void place(GameSession game, String id, int index) {
        try {
            var place = model.Piece.class.getDeclaredMethod("place", model.Board.class, int.class);
            place.setAccessible(true);
            place.invoke(game.findPiece(id), game.board(), index);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static BufferedImage paint(GameSession game, int pixels) {
        BoardPanel board = new BoardPanel(false);
        board.setSize(pixels, pixels);
        board.setSession(game);
        return paint(board, pixels);
    }

    private static BufferedImage paint(BoardPanel board, int pixels) {
        BufferedImage image = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        board.paint(g);
        g.dispose();
        return image;
    }

    /** {x, y, width, height, square side} of the hero's drawn pixels, found around its click area. */
    /** The side of the square under hero {@code id}, from its click area at the normal hero size. */
    private static double squareOf(BoardPanel board, String id) {
        return (double) hitValue(board, id, "size") / .69;
    }

    private static Object hitValue(BoardPanel board, String id, String name) {
        try {
            var field = BoardPanel.class.getDeclaredField("hitTargets");
            field.setAccessible(true);
            for (Object hit : (List<?>) field.get(board)) if (id.equals(value(hit, "id"))) return value(hit, name);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
        throw new AssertionError("no click area for " + id);
    }

    private static double[] heroBox(BufferedImage empty, BufferedImage withHero, BoardPanel board, String id, double square) {
        try {
            var field = BoardPanel.class.getDeclaredField("hitTargets");
            field.setAccessible(true);
            for (Object hit : (List<?>) field.get(board)) {
                if (!id.equals(value(hit, "id"))) continue;
                double x = (double) value(hit, "x"), y = (double) value(hit, "y");
                // only the square of the hero and its neighbours: the castle the hero left changes too
                int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = -1, maxY = -1;
                int reach = (int) Math.ceil(square * 1.2);
                for (int py = (int) y - reach; py <= y + reach; py++) for (int px = (int) x - reach; px <= x + reach; px++) {
                    if (px < 0 || py < 0 || px >= empty.getWidth() || py >= empty.getHeight()) continue;
                    if (empty.getRGB(px, py) == withHero.getRGB(px, py)) continue;
                    minX = Math.min(minX, px); maxX = Math.max(maxX, px);
                    minY = Math.min(minY, py); maxY = Math.max(maxY, py);
                }
                return new double[]{minX, minY, maxX - minX + 1, maxY - minY + 1, square};
            }
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
        throw new AssertionError("no click area for " + id);
    }

    private static Object value(Object record, String name) throws ReflectiveOperationException {
        var method = record.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(record);
    }

    /** Pixels the die would draw outside its own box (they would be cut off on the screen). */
    private static int pixelsOutsideTheBox(GameFrame.DieFace die) throws Exception {
        return onSwing(() -> {
            BufferedImage big = new BufferedImage(die.getWidth() + 40, die.getHeight() + 40, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = big.createGraphics();
            g.translate(20, 20);
            die.paint(g);
            g.dispose();
            int outside = 0;
            for (int y = 0; y < big.getHeight(); y++) for (int x = 0; x < big.getWidth(); x++) {
                boolean inside = x >= 20 && y >= 20 && x < 20 + die.getWidth() && y < 20 + die.getHeight();
                if (!inside && (big.getRGB(x, y) >>> 24) != 0) outside++;
            }
            return outside;
        });
    }

    private static BufferedImage picture(JComponent component) {
        BufferedImage image = new BufferedImage(component.getWidth(), component.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        component.paint(g);
        g.dispose();
        return image;
    }

    private static int[] pixels(BufferedImage image) {
        return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
    }

    private interface OnSwing<T> { T get() throws Exception; }

    private static <T> T onSwing(OnSwing<T> step) throws Exception {
        List<T> result = new ArrayList<>();
        List<Throwable> failure = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.add(step.get());
            } catch (Throwable problem) {
                failure.add(problem);
            }
        });
        if (!failure.isEmpty()) throw new AssertionError(failure.get(0));
        return result.get(0);
    }

    private static <T extends Component> List<T> all(Container root, Class<T> type) {
        List<T> found = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) found.add(type.cast(child));
            if (child instanceof Container container) found.addAll(all(container, type));
        }
        return found;
    }
}
