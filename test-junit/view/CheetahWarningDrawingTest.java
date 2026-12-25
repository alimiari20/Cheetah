package view;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import javax.swing.SwingUtilities;
import model.*;
import org.junit.jupiter.api.Test;

/** What the board draws in the match against the cheetah: the marks on heroes in danger. */
class CheetahWarningDrawingTest {
    private static final int SIZE = 760, SHARE = SIZE / 15;
    private static final Color SURE = new Color(200, 24, 40), POSSIBLE = new Color(255, 212, 59);

    @Test
    void aHeroThatWillBeCaughtIsRedAndOneThatOnlyCouldBeIsYellow() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            GameSession game = match();
            int at = game.board().path(RED).indexOf(game.cheetah().square()) - 2;
            Positions.place(game, "red-0", at);
            var board = new BoardPanel();
            board.setSize(SIZE, SIZE);
            board.setSession(game);
            int plainRed = count(board, SURE), plainYellow = count(board, POSSIBLE);
            board.setDangers(List.of(new CheetahHunt.Danger("red-0", true)));
            assertTrue(count(board, SURE) > plainRed + SHARE, "a red mark");
            assertEquals(plainYellow, count(board, POSSIBLE), SHARE);
            board.setDangers(List.of(new CheetahHunt.Danger("red-0", false)));
            assertTrue(count(board, POSSIBLE) > plainYellow + SHARE, "a yellow mark");
            assertEquals(plainRed, count(board, SURE), SHARE);
            board.setDangers(List.of(new CheetahHunt.Danger("red-1", true)));
            assertEquals(plainRed, count(board, SURE), SHARE, "a hero in the castle is safe");
        });
    }

    private static GameSession match() {
        GameSession game = new GameEngine(new BoardRepository()).start(Difficulty.EASY, List.of("Ana", "Ben"), 0, List.of(RED, GREEN));
        GameEngine.releaseCheetah(game, new Random(1));
        return game;
    }

    private static int count(BoardPanel board, Color wanted) {
        var image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        board.paint(graphics);
        graphics.dispose();
        int rgb = wanted.getRGB() & 0xffffff;
        return (int) Arrays.stream(image.getRGB(0, 0, SIZE, SIZE, null, 0, SIZE)).filter(pixel -> (pixel & 0xffffff) == rgb).count();
    }
}
