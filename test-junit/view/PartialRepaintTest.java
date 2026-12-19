package view;

import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.GameSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.JComponent;
import javax.swing.RepaintManager;
import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Lower CPU use: the pulsing glow and the floating menu heroes ask Swing to repaint only the area that changes.
 * Each check paints the picture at two moments of the animation: every pixel that changed must lie inside the
 * repainted areas, so no trail of the glow, the arrow or a hero can stay on the screen.
 */
class PartialRepaintTest {
    private static final int SIZE = 710;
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
    }

    // UT-RT-169
    @Test
    void theGlowAsksForSmallAreasOnly() throws Exception {
        onBoard(rolledThree(), board -> {
            paint(board);                                       // places the click areas of the heroes
            List<Rectangle> areas = recordRepaints(board, board::repaintGlow);
            assertFalse(areas.isEmpty(), "the glowing hero is repainted");
            long total = 0;
            for (Rectangle area : areas) total += (long) area.width * area.height;
            assertTrue(total < SIZE * SIZE / 4, "much less than the whole board: " + areas);
        });
    }

    // UT-RT-170
    @Test
    void everyGlowChangeLiesInsideTheRepaintedAreas() throws Exception {
        onBoard(rolledThree(), this::changesStayInside);
    }

    // UT-RT-171 (largest heroes from the accessibility panel: the glow grows with the hero)
    @Test
    void everyGlowChangeOfALargeHeroLiesInsideTheRepaintedAreas() throws Exception {
        SwingUtilities.invokeAndWait(() -> Accessibility.set(Accessibility.Size.TOKEN_SIZE, 130));
        onBoard(rolledThree(), this::changesStayInside);
    }

    // UT-RT-176 (two large heroes on one square: each is drawn larger than its click area)
    @Test
    void theGlowOfHeroesSharingASquareIsCovered() throws Exception {
        SwingUtilities.invokeAndWait(() -> Accessibility.set(Accessibility.Size.TOKEN_SIZE, 130));
        GameSession game = rolledThree("red-2");             // red-0 and red-2 share the start square; both can move
        assertTrue(game.legalPieceIds().containsAll(Set.of("red-0", "red-2")));
        onBoard(game, this::changesStayInside);
    }

    // UT-RT-172
    @Test
    void hoveringAMovableHeroRepaintsTheWholeBoard() throws Exception {
        onBoard(rolledThree(), board -> {
            paint(board);
            moveMouseOver(board, "red-0");                      // its landing square pulses too
            assertEquals(List.of(new Rectangle(0, 0, SIZE, SIZE)), recordRepaints(board, board::repaintGlow));
        });
    }

    // UT-RT-173
    @Test
    void theOpponentSelectionGlowIsCovered() throws Exception {
        GameSession game = rolledThree();
        place(game, "green-0", 5);
        onBoard(game, board -> {
            board.setOpponentSelectionIds(Set.of("green-0"));   // the red glow of "Opponent Backward"
            changesStayInside(board);
        });
    }

    // UT-RT-174
    @Test
    void beforeTheFirstPaintTheWholeBoardIsRepainted() throws Exception {
        onBoard(rolledThree(), board ->
                assertEquals(List.of(new Rectangle(0, 0, SIZE, SIZE)), recordRepaints(board, board::repaintGlow)));
    }

    // UT-RT-175
    @Test
    void theFloatingHeroesStayInsideTheirRepaintArea() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        SwingUtilities.invokeAndWait(() -> {
            try {
                Theme.install();
                Class<?> type = Class.forName("view.PlayerMenuPage$HeroArtwork");
                Constructor<?> make = type.getDeclaredConstructor();
                make.setAccessible(true);
                JComponent art = (JComponent) make.newInstance();
                art.setSize(649, 365);
                Method repaintHeroes = type.getDeclaredMethod("repaintHeroes");
                repaintHeroes.setAccessible(true);
                List<Rectangle> areas = recordRepaints(art, () -> {
                    try {
                        repaintHeroes.invoke(art);
                    } catch (ReflectiveOperationException failure) {
                        throw new AssertionError(failure);
                    }
                });
                assertEquals(1, areas.size(), "one area for the four heroes");
                Rectangle heroes = areas.get(0);
                assertTrue((long) heroes.width * heroes.height < 649L * 365 * 6 / 10, "not the whole artwork: " + heroes);
                Field start = type.getDeclaredField("start");
                start.setAccessible(true);
                for (double scale : new double[] {1.0, 1.5}) {      // 1.5: Windows set to 150 %
                    long now = System.nanoTime();
                    int changed = 0, moved = 0;
                    for (long shift = 0; shift < 2_000_000_000L; shift += 250_000_000L) {
                        start.setLong(art, now);
                        BufferedImage before = paint(art, scale);
                        start.setLong(art, now - shift - 250_000_000L);
                        BufferedImage after = paint(art, scale);
                        changed += outside(before, after, List.of(heroes), scale);
                        moved += outside(before, after, List.of(), scale);
                    }
                    assertTrue(moved > 0, "the heroes really floated at scale " + scale);
                    assertEquals(0, changed, "pixels changed outside " + heroes + " at scale " + scale);
                }
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        });
    }

    /** Paints the board at two moments of the glow and the arrow; nothing may change outside the asked areas. */
    private void changesStayInside(BoardPanel board) throws Exception {
        set(board, "lifeTick", nextQuietTick(board, (int) field(board, "lifeTick")));
        BufferedImage before = paint(board);
        List<Rectangle> areas = recordRepaints(board, board::repaintGlow);
        assertFalse(areas.isEmpty());
        assertNotEquals(List.of(new Rectangle(0, 0, SIZE, SIZE)), areas, "only parts of the board");
        int changedInside = 0;
        for (int step = 1; step <= 8; step++) {                 // the pulse and the arrow at several moments
            set(board, "glowPhase", (float) field(board, "glowPhase") + 0.8f);
            set(board, "lifeTick", nextQuietTick(board, (int) field(board, "lifeTick") + 1));
            BufferedImage after = paint(board);
            assertEquals(0, outside(before, after, areas, 1), "a pixel changed outside " + areas + " in " + changedBox(before, after, areas));
            changedInside += outside(before, after, List.of(), 1);
        }
        assertTrue(changedInside > 0, "the glow really changed between the two pictures");
    }

    /**
     * The first moment from {@code tick} on when no hero blinks. Blinking has its own small repaints
     * ({@code tickLife}), so these checks move the glow and the arrow only. Same rule as {@code drawHero}.
     */
    private static int nextQuietTick(BoardPanel board, int tick) throws ReflectiveOperationException {
        GameSession game = (GameSession) field(board, "session");
        for (;; tick++) {
            boolean blinks = false;
            for (model.Player player : game.players())
                for (model.Piece piece : player.pieces())
                    blinks |= (tick + Math.floorMod(piece.id().hashCode(), 40)) % 30 == 0;
            if (!blinks) return tick;
        }
    }

    /** The areas that {@code action} asks Swing to repaint on {@code target}. */
    static List<Rectangle> recordRepaints(JComponent target, Runnable action) {
        List<Rectangle> areas = new ArrayList<>();
        RepaintManager previous = RepaintManager.currentManager(target);
        RepaintManager.setCurrentManager(new RepaintManager() {
            @Override public void addDirtyRegion(JComponent c, int x, int y, int w, int h) {
                if (c == target) areas.add(new Rectangle(x, y, w, h));
            }
        });
        try {
            action.run();
        } finally {
            RepaintManager.setCurrentManager(previous);
        }
        return areas;
    }

    /** Pixels that differ between the pictures and lie outside every area (in component units). */
    private static int outside(BufferedImage a, BufferedImage b, List<Rectangle> areas, double scale) {
        int count = 0;
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (a.getRGB(x, y) == b.getRGB(x, y)) continue;
                boolean inside = false;
                for (Rectangle area : areas) {
                    if (area.contains(x / scale, y / scale) && area.contains((x + 1) / scale - 1e-9, (y + 1) / scale - 1e-9)) {
                        inside = true;
                        break;
                    }
                }
                if (!inside) count++;
            }
        }
        return count;
    }

    /** The smallest rectangle around the changed pixels that lie outside every area. */
    private static Rectangle changedBox(BufferedImage a, BufferedImage b, List<Rectangle> areas) {
        Rectangle box = null;
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (a.getRGB(x, y) == b.getRGB(x, y)) continue;
                boolean inside = false;
                for (Rectangle area : areas) inside |= area.contains(x, y);
                if (inside) continue;
                if (box == null) box = new Rectangle(x, y, 1, 1);
                else box.add(new Rectangle(x, y, 1, 1));
            }
        }
        return box;
    }

    private static BufferedImage paint(JComponent component) {
        return paint(component, 1);
    }

    private static BufferedImage paint(JComponent component, double scale) {
        BufferedImage image = new BufferedImage((int) Math.ceil(component.getWidth() * scale),
                (int) Math.ceil(component.getHeight() * scale), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.scale(scale, scale);
        component.paint(g);
        g.dispose();
        return image;
    }

    private interface BoardCheck { void run(BoardPanel board) throws Exception; }

    private static void onBoard(GameSession game, BoardCheck check) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            Messages.apply(false);
            BoardPanel board = new BoardPanel();
            board.setSize(SIZE, SIZE);
            board.setSession(game);
            try {
                check.run(board);
            } catch (Exception failure) {
                throw new AssertionError(failure);
            }
        });
    }

    /** An Easy game where Red has one hero on its start square and rolled a 3: that hero can move. */
    private GameSession rolledThree(String... alsoOnTheStartSquare) throws ReflectiveOperationException {
        GameSession game = engine.start(Difficulty.EASY, List.of("Red", "Green"));
        place(game, "red-0", 0);
        for (String pieceId : alsoOnTheStartSquare) place(game, pieceId, 0);
        engine.roll(game, new Random() {
            @Override public int nextInt(int bound) { return 2; }
        });
        return game;
    }

    private static void place(GameSession game, String pieceId, int pathIndex) throws ReflectiveOperationException {
        Method place = model.Piece.class.getDeclaredMethod("place", model.Board.class, int.class);
        place.setAccessible(true);
        place.invoke(game.findPiece(pieceId), game.board(), pathIndex);
    }

    private static void moveMouseOver(BoardPanel board, String pieceId) throws ReflectiveOperationException {
        for (Object hit : (List<?>) field(board, "hitTargets")) {
            Method id = hit.getClass().getDeclaredMethod("id");
            Method x = hit.getClass().getDeclaredMethod("x");
            Method y = hit.getClass().getDeclaredMethod("y");
            id.setAccessible(true);
            x.setAccessible(true);
            y.setAccessible(true);
            if (!pieceId.equals(id.invoke(hit))) continue;
            int px = (int) Math.round((double) x.invoke(hit)), py = (int) Math.round((double) y.invoke(hit));
            for (var listener : board.getMouseMotionListeners()) {
                listener.mouseMoved(new MouseEvent(board, MouseEvent.MOUSE_MOVED, 0, 0, px, py, 0, false));
            }
            return;
        }
        fail("No click area for " + pieceId);
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static void set(Object owner, String name, Object value) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(owner, value);
    }
}
