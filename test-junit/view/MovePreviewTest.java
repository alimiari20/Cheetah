package view;

import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.GameSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** Hovering a hero: only a hero that can move gets a move preview; any other hero gets a short reason. */
class MovePreviewTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @AfterEach
    void backToEnglish() throws Exception {
        SwingUtilities.invokeAndWait(() -> Messages.apply(false));
    }

    // UT-RT-21
    @Test
    void aHeroThatCannotMoveGetsNoPreview() throws Exception {
        GameSession game = rolledThree();
        assertFalse(game.legalPieceIds().contains("red-1"));
        assertNull(GameFrame.previewPiece(game, "red-1"));
    }

    // UT-RT-22
    @Test
    void aHeroThatCanMoveGetsAPreview() throws Exception {
        GameSession game = rolledThree();
        assertEquals("red-0", GameFrame.previewPiece(game, "red-0").id());
    }

    // UT-RT-23
    @Test
    void thereIsNoPreviewBeforeTheRoll() {
        GameSession game = engine.start(Difficulty.EASY, List.of("Red", "Green"));
        assertNull(GameFrame.previewPiece(game, "red-0"));
    }

    // UT-RT-24
    @Test
    void aCastleHeroExplainsThatItNeedsASix() throws Exception {
        GameSession game = rolledThree();
        assertEquals("Roll a 6 to leave the castle.", GameFrame.blockedPieceText(game, "red-1"));
        assertNull(GameFrame.blockedPieceText(game, "red-0"));
        assertNull(GameFrame.blockedPieceText(game, null));
    }

    // UT-RT-25
    @Test
    void everyReasonHasAHebrewTranslation() throws Exception {
        List<String> reasons = List.of("Roll a 6 to leave the castle.",
                "An opponent's double block is on your start square.",
                "This roll gives no movement on the shared track.",
                "You need an exact roll to reach Home.",
                "A double block stops this hero on the next square.",
                "Another hero can make a full move. Pick a glowing hero.",
                "This hero is already Home.");
        SwingUtilities.invokeAndWait(() -> {
            Messages.apply(true);
            for (String reason : reasons) assertNotEquals(reason, Messages.get(reason), reason);
        });
    }

    // UT-RT-26
    @Test
    void theMouseOverACastleHeroKeepsTheTurnHelpTruthful() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        GameSession game = rolledThree();
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            Messages.apply(false);
            GameFrame frame = new GameFrame();
            try {
                frame.showGame();
                frame.render(game, false);
                BoardPanel board = (BoardPanel) field(frame, "boardPanel");
                board.setSize(710, 710);
                BufferedImage canvas = new BufferedImage(710, 710, BufferedImage.TYPE_INT_ARGB);
                board.paint(canvas.getGraphics());              // places the click areas of the heroes

                moveMouseOver(board, "red-1");                  // in the castle: a 3 cannot take it out
                assertNull(field(frame, "previewPieceId"), "no preview for a hero that cannot move");
                assertEquals("Roll a 6 to leave the castle.", text(frame, "instruction"));

                moveMouseOver(board, "red-0");                  // on the track: it can move 3
                assertEquals("red-0", field(frame, "previewPieceId"));
                assertNotEquals("Roll a 6 to leave the castle.", text(frame, "instruction"));
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            } finally {
                frame.showMainMenu();
                frame.dispose();
            }
        });
    }

    /** An Easy game where Red has one hero on its start square, three in the castle, and rolled a 3. */
    private GameSession rolledThree() throws ReflectiveOperationException {
        GameSession game = engine.start(Difficulty.EASY, List.of("Red", "Green"));
        Method place = model.Piece.class.getDeclaredMethod("place", model.Board.class, int.class);
        place.setAccessible(true);
        place.invoke(game.findPiece("red-0"), game.board(), 0);
        engine.roll(game, new Random() {
            @Override public int nextInt(int bound) { return 2; }
        });
        return game;
    }

    private static void moveMouseOver(BoardPanel board, String pieceId) throws ReflectiveOperationException {
        Field targets = BoardPanel.class.getDeclaredField("hitTargets");
        targets.setAccessible(true);
        for (Object hit : (List<?>) targets.get(board)) {
            Class<?> type = hit.getClass();
            Method id = type.getDeclaredMethod("id");
            id.setAccessible(true);
            if (!pieceId.equals(id.invoke(hit))) continue;
            Method x = type.getDeclaredMethod("x"), y = type.getDeclaredMethod("y");
            x.setAccessible(true);
            y.setAccessible(true);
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

    private static String text(GameFrame frame, String name) throws ReflectiveOperationException {
        return ((JLabel) field(frame, name)).getText()
                .replaceAll("<br>", "\n").replaceAll("<[^>]+>", "").replace("&nbsp;", "").strip();
    }
}
