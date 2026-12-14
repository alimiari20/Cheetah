package view;

import model.Board;
import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.GameSession;
import model.Piece;
import model.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** Finished heroes stand big and apart inside their HOME triangle: middle, two outer corners, tip. */
class HomeLayoutTest {
    private Preferences settings;

    @BeforeEach
    void freshSettings() {
        settings = Preferences.userRoot().node("/com/cheetahludo/test/" + UUID.randomUUID());
        Accessibility.load(settings);
    }

    @AfterEach
    void removeSettings() throws Exception {
        settings.removeNode();
    }

    // UT-RT-53
    @Test
    void theFourHomeSpotsStayInsideTheTriangleAndApart() throws Exception {
        double[][] spots = (double[][]) staticField("HOME_SPOTS");
        double hero = (double) staticField("HOME_HERO");
        assertEquals(4, spots.length, "one place for each of the four heroes");
        assertTrue(hero >= .4, "bigger than the old .3 squares, easy to see");
        for (double[] spot : spots) {
            double out = spot[0], along = spot[1];
            assertTrue(out - Math.abs(along) >= .2, "inside the triangle of its own colour: " + out + "," + along);
            assertTrue(out + hero / 2 <= 1.5, "does not leave the 3x3 HOME square");
        }
        for (int a = 0; a < spots.length; a++)
            for (int b = a + 1; b < spots.length; b++)
                assertTrue(Math.hypot(spots[a][0] - spots[b][0], spots[a][1] - spots[b][1]) >= hero + .1,
                        "heroes " + a + " and " + b + " do not cover each other");
    }

    // UT-RT-54
    @Test
    void finishedHeroesAreDrawnInHome() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        GameSession game = new GameEngine(new BoardRepository()).start(Difficulty.MEDIUM, List.of("Red", "Green", "Yellow", "Blue"));
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            Messages.apply(false);
            GameFrame frame = new GameFrame();
            try {
                frame.showGame();
                frame.render(game, false);
                Field field = GameFrame.class.getDeclaredField("boardPanel");
                field.setAccessible(true);
                BoardPanel board = (BoardPanel) field.get(frame);
                board.setSize(710, 710);
                BufferedImage before = paint(board);
                Method place = Piece.class.getDeclaredMethod("place", Board.class, int.class);
                place.setAccessible(true);
                Player red = game.players().get(0);
                int last = game.board().path(red.color()).size() - 1;
                for (Piece piece : red.pieces()) place.invoke(piece, game.board(), last);
                assertEquals(4, red.pieces().stream().filter(p -> p.state() == Piece.State.FINISHED).count());
                board.repaint();
                BufferedImage after = paint(board);
                int changed = 0;
                for (int x = 0; x < before.getWidth(); x++)
                    for (int y = 0; y < before.getHeight(); y++)
                        if (before.getRGB(x, y) != after.getRGB(x, y)) changed++;
                assertTrue(changed > 1500, "four big heroes appear in HOME (and leave the castle): " + changed);
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            } finally {
                frame.showMainMenu();
                frame.dispose();
            }
        });
    }

    private static Object staticField(String name) throws ReflectiveOperationException {
        Field field = BoardPanel.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static BufferedImage paint(BoardPanel board) {
        BufferedImage image = new BufferedImage(board.getWidth(), board.getHeight(), BufferedImage.TYPE_INT_RGB);
        board.paint(image.getGraphics());
        return image;
    }
}
