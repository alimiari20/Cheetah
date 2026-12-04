package view;

import model.Board;
import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.Piece;
import model.PlayerColor;
import model.ThunderEffects;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.ComponentOrientation;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TrapIndicatorTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void distinguishesPendingActiveRearmedAndClearedFreeze(boolean hebrew) throws Exception {
        var engine = new GameEngine(new BoardRepository());
        var random = new Random(42);
        var game = engine.startNewGame(Difficulty.THUNDER, List.of("Red", "Green"), 0,
                List.of(PlayerColor.RED, PlayerColor.GREEN), random);
        var piece = game.current().pieces().get(0);
        // Position the fixture on a real trap without playing through a match.
        var place = Piece.class.getDeclaredMethod("place", Board.class, int.class);
        place.setAccessible(true);
        place.invoke(piece, game.board(), piece.route(game.board()).indexOf("R2-C2"));
        String pendingText = hebrew ? "יקפא בתור הבא" : "Frozen next turn";
        String activeText = hebrew ? "קפוא בתור הנוכחי" : "Frozen this turn";

        SwingUtilities.invokeAndWait(() -> {
            boolean previousLanguage = Messages.isHebrew();
            var board = new BoardPanel();
            var frame = GraphicsEnvironment.isHeadless() ? null : new JFrame("Trap indicator verification");
            try {
                Messages.apply(hebrew);
                board.applyComponentOrientation(hebrew
                        ? ComponentOrientation.RIGHT_TO_LEFT : ComponentOrientation.LEFT_TO_RIGHT);
                if (frame != null) {
                    frame.add(board);
                    frame.pack();
                    frame.setVisible(true);
                }
                board.setSize(710, 710);
                board.setSession(game);

                ThunderEffects.land(engine, game, piece.id(), random);
                assertFalse(piece.frozenDuring(game.turn()));
                BufferedImage pending = render(board);
                Point target = findTooltipTarget(board);
                assertEquals(pendingText, tooltip(board, target));

                engine.timeOut(game);
                engine.timeOut(game);
                assertTrue(piece.frozenDuring(game.turn()));
                BufferedImage active = render(board);
                assertEquals(activeText, tooltip(board, target));
                int[] pendingBadge = badge(pending, target);
                int[] activeBadge = badge(active, target);
                assertTrue(hasBadgeFill(pendingBadge), "The pending badge is painted on the board");
                assertTrue(hasBadgeFill(activeBadge), "The active badge is painted on the board");
                assertFalse(Arrays.equals(pendingBadge, activeBadge), "The two badge marks render differently");

                ThunderEffects.land(engine, game, piece.id(), random);
                assertEquals(activeText, tooltip(board, target));
                engine.timeOut(game);
                assertEquals(pendingText, tooltip(board, target));
                engine.timeOut(game);
                assertEquals(activeText, tooltip(board, target));
                engine.timeOut(game);
                assertNull(tooltip(board, target));
                assertFalse(hasBadgeFill(badge(render(board), target)), "Expiry removes the badge");
            } finally {
                board.setSession(null);
                if (frame != null) frame.dispose();
                Messages.apply(previousLanguage);
            }
        });
    }

    private static BufferedImage render(BoardPanel board) {
        var image = new BufferedImage(board.getWidth(), board.getHeight(), BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            board.paint(graphics);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static Point findTooltipTarget(BoardPanel board) {
        int left = board.getWidth(), top = board.getHeight(), right = -1, bottom = -1;
        // A single frozen token owns the only tooltip hit region on this board.
        for (int y = 0; y < board.getHeight(); y += 2) {
            for (int x = 0; x < board.getWidth(); x += 2) {
                if (tooltip(board, new Point(x, y)) == null) continue;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
            }
        }
        assertTrue(right >= left && bottom >= top, "The frozen token has a tooltip hit region");
        return new Point((left + right) / 2, (top + bottom) / 2);
    }

    private static String tooltip(BoardPanel board, Point point) {
        return board.getToolTipText(new MouseEvent(board, MouseEvent.MOUSE_MOVED,
                0, 0, point.x, point.y, 0, false));
    }

    private static int[] badge(BufferedImage image, Point target) {
        return image.getRGB(target.x + 3, target.y - 13, 11, 11, null, 0, 11);
    }

    private static boolean hasBadgeFill(int[] pixels) {
        return Arrays.stream(pixels).anyMatch(pixel -> pixel == 0xff2b1746);
    }
}
