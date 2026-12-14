package view;

import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.GameSession;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Raghad Tarabeh / Iteration 3: the board's still part (squares, castles, HOME) and the standing heroes
 * are painted once into images and copied on the next frames. The copies must look exactly like
 * painting directly, and the board image must be painted again when the board changes.
 */
class RenderCacheTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    // UT-RT-32
    @Test
    void aHeroCopiedFromTheCacheLooksLikeAHeroPaintedDirectly() throws Exception {
        double diameter = 41.37;                       // a size no other test uses: the first paint is not cached yet
        Color outfit = new Color(201, 52, 61);
        BufferedImage direct = canvas(), fromCache = canvas(), again = canvas();
        paintHero(direct, diameter, outfit);           // 1st time: painted directly
        paintHero(fromCache, diameter, outfit);        // 2nd time: the sprite is made and copied
        paintHero(again, diameter, outfit);            // 3rd time: copied from the sprite
        assertTrue(cachedSprite(diameter), "the standing hero was kept as an image");
        assertAlmostSame(direct, fromCache);
        assertAlmostSame(direct, again);
    }

    // UT-RT-33
    @Test
    void theStillBoardIsPaintedOnceAndThenReused() throws Exception {
        onGameScreen(Difficulty.EASY, (frame, board) -> {
            BufferedImage first = paint(board);
            Object image = field(board, "stillImage");
            assertNotNull(image, "the still part of the board was kept as an image");
            BufferedImage second = paint(board);
            assertSame(image, field(board, "stillImage"), "the next frame reuses the image");
            assertAlmostSame(first, second);
        });
    }

    // UT-RT-34
    @Test
    void aNewBoardPaintsTheStillImageAgain() throws Exception {
        onGameScreen(Difficulty.EASY, (frame, board) -> {
            paint(board);
            Object before = field(board, "stillImage");
            frame.render(engine.start(Difficulty.MEDIUM, List.of("Red", "Green")), false);
            board.setSize(710, 710);
            paint(board);
            assertNotSame(before, field(board, "stillImage"), "a 17x17 board must not reuse the 15x15 image");
        });
    }

    // UT-RT-35
    @Test
    void aNewSizePaintsTheStillImageAgain() throws Exception {
        onGameScreen(Difficulty.HARD, (frame, board) -> {
            paint(board);
            BufferedImage before = (BufferedImage) field(board, "stillImage");
            board.setSize(600, 600);
            BufferedImage smaller = new BufferedImage(600, 600, BufferedImage.TYPE_INT_ARGB);
            board.paint(smaller.getGraphics());
            BufferedImage after = (BufferedImage) field(board, "stillImage");
            assertNotSame(before, after);
            assertTrue(after.getWidth() < before.getWidth(), "the image follows the new size");
        });
    }

    private interface Screen { void run(GameFrame frame, BoardPanel board) throws Exception; }

    private void onGameScreen(Difficulty difficulty, Screen checks) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        GameSession game = engine.start(difficulty, List.of("Red", "Green"));
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            Messages.apply(false);
            GameFrame frame = new GameFrame();
            try {
                frame.showGame();
                frame.render(game, false);
                BoardPanel board = (BoardPanel) field(frame, "boardPanel");
                board.setSize(710, 710);
                checks.run(frame, board);
            } catch (Exception failure) {
                throw new AssertionError(failure);
            } finally {
                frame.showMainMenu();
                frame.dispose();
            }
        });
    }

    private static BufferedImage paint(BoardPanel board) {
        BufferedImage image = new BufferedImage(710, 710, BufferedImage.TYPE_INT_ARGB);
        board.paint(image.getGraphics());
        return image;
    }

    private static BufferedImage canvas() {
        BufferedImage image = new BufferedImage(120, 120, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 120, 120);
        g.dispose();
        return image;
    }

    private static void paintHero(BufferedImage image, double diameter, Color outfit) {
        Graphics2D g = image.createGraphics();
        BoardPanel.paintHero(g, 2, outfit, 60.5, 61.25, diameter, false);
        g.dispose();
    }

    /** True when the hero cache holds a real image (not only the "seen once" mark) for this diameter. */
    private static boolean cachedSprite(double diameter) throws ReflectiveOperationException {
        Field sprites = BoardPanel.class.getDeclaredField("HERO_SPRITES");
        sprites.setAccessible(true);
        synchronized (sprites.get(null)) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) sprites.get(null)).entrySet()) {
                Method size = entry.getKey().getClass().getDeclaredMethod("diameter");
                size.setAccessible(true);
                if ((double) size.invoke(entry.getKey()) == diameter
                        && ((BufferedImage) entry.getValue()).getWidth() > 1) return true;
            }
        }
        return false;
    }

    /** Same picture: every channel of every pixel within 2 (rounding when an image is copied). */
    private static void assertAlmostSame(BufferedImage expected, BufferedImage actual) {
        assertEquals(expected.getWidth(), actual.getWidth());
        assertEquals(expected.getHeight(), actual.getHeight());
        int different = 0;
        for (int y = 0; y < expected.getHeight(); y++) for (int x = 0; x < expected.getWidth(); x++) {
            int a = expected.getRGB(x, y), b = actual.getRGB(x, y);
            for (int shift = 0; shift <= 24; shift += 8)
                if (Math.abs((a >> shift & 255) - (b >> shift & 255)) > 2) { different++; break; }
        }
        assertEquals(0, different, "pixels that look different");
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
}
