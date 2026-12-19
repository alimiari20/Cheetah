package view;

import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.PlayerColor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.util.List;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Game screen polish: two players sit in opposite corners, every player card stands beside its castle,
 * the hero walks square by square, and the game screen shows the day/night switch and the language box itself.
 * Raghad Tarabeh, Iteration 3.
 */
class GameScreenLayoutTest {
    /** Default accessibility settings in a temporary place: the text size saved on this computer does not change the layout. */
    private java.util.prefs.Preferences settings;

    @org.junit.jupiter.api.BeforeEach
    void freshSettings() {
        settings = java.util.prefs.Preferences.userRoot().node("/com/cheetahludo/test/" + java.util.UUID.randomUUID());
        Accessibility.load(settings);
    }

    @org.junit.jupiter.api.AfterEach
    void forgetSettings() throws Exception {
        settings.removeNode();
        Accessibility.load(java.util.prefs.Preferences.userRoot().node("/com/cheetahludo/test/" + java.util.UUID.randomUUID()));
    }

    // GL-01
    @Test
    void oppositeColoursArePairedBothWays() {
        assertEquals(YELLOW, SetupPage.opposite(RED));
        assertEquals(RED, SetupPage.opposite(YELLOW));
        assertEquals(BLUE, SetupPage.opposite(GREEN));
        assertEquals(GREEN, SetupPage.opposite(BLUE));
    }

    // GL-02
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void oppositeColoursHaveTheirCastlesInOppositeCorners(Difficulty difficulty) {
        var board = new GameEngine(new BoardRepository())
                .start(difficulty, List.of("A", "B", "C", "D")).board();
        double middle = board.size() / 2.0;
        for (PlayerColor color : PlayerColor.values()) {
            double[] a = BoardPanel.castleArea(board, color, 0, 0, 1);              // the castle as it is drawn
            double[] b = BoardPanel.castleArea(board, SetupPage.opposite(color), 0, 0, 1);
            assertNotEquals(a[1] < middle, b[1] < middle, color + ": other half (top/bottom)");
            assertNotEquals(a[0] < middle, b[0] < middle, color + ": other half (left/right)");
        }
    }

    // GL-05: two players start in opposite corners, and any two colours can still be chosen afterwards
    @Test
    void twoPlayersStartOppositeButCanChooseAnyColours() throws Exception {
        var setup = new SetupPage(() -> { }, config -> { });
        call(setup, "chooseCount", new Class<?>[]{int.class}, 2);
        assertEquals(SetupPage.opposite(colours(setup)[0]), colours(setup)[1], "right after choosing 2 players");

        call(setup, "chooseColor", new Class<?>[]{int.class, PlayerColor.class}, 0, GREEN);
        call(setup, "chooseColor", new Class<?>[]{int.class, PlayerColor.class}, 1, YELLOW);
        assertEquals(GREEN, colours(setup)[0], "green is kept");
        assertEquals(YELLOW, colours(setup)[1], "yellow is kept next to green: the choice is free");
        assertEquals(4, java.util.Set.of(colours(setup)).size(), "all four rows still have different colours");
    }

    // GL-06: every player card stands beside its castle, at the top or the foot of the castle's side
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void everyPlayerCardStandsBesideItsCastle(Difficulty difficulty) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless(), "Requires the game window");
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            var frame = new GameFrame();
            try {
                var game = new GameEngine(new BoardRepository())
                        .start(difficulty, List.of("Red", "Green", "Yellow", "Blue"), 0, List.of(RED, GREEN, YELLOW, BLUE));
                frame.observeSession(game, () -> false);
                frame.showGame();
                frame.render(game);
                double middle = game.board().size() / 2.0;
                for (PlayerColor color : PlayerColor.values()) {
                    double[] castle = BoardPanel.castleArea(game.board(), color, 0, 0, 1);
                    boolean top = castle[1] + castle[3] / 2 < middle, left = castle[0] + castle[2] / 2 < middle;
                    String slot = (left ? "left" : "right") + (top ? "Players" : "BottomPlayers");
                    var panel = (java.awt.Container) field(frame, slot).get(frame);
                    assertTrue(java.util.Arrays.stream(panel.getComponents())
                                    .anyMatch(c -> c.getClass().getSimpleName().equals("PlayerCard")
                                            && color == cardColour(c)),
                            difficulty + ": the " + color + " card should be in " + slot);
                }
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            } finally {
                frame.dispose();
            }
        });
    }

    // GL-07: in a low window the dice can scroll, but the button for rolling them never leaves the screen
    @ParameterizedTest
    @ValueSource(ints = {670, 560, 450})
    void theRollButtonIsCompletelyVisibleInALowWindow(int height) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless(), "Requires the game window");
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            var frame = new GameFrame();
            try {
                showHardGame(frame);
                frame.pack();
                shrinkLikeWindows(frame, height);
                frame.validate();
                var roll = (javax.swing.JButton) field(frame, "rollButton").get(frame);
                assertTrue(roll.getHeight() > 0, "the button has a place on the screen");
                assertEquals(new java.awt.Rectangle(roll.getSize()), roll.getVisibleRect());
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            } finally {
                frame.dispose();
            }
        });
    }

    // GL-09: at the smallest size the whole turn card fits, so no scroll bar is needed (fonts differ on other systems)
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void atTheSmallestSizeTheDiceFitWithoutAScrollBar() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless(), "Requires the game window");
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            var frame = new GameFrame();
            try {
                showHardGame(frame);
                frame.pack();
                frame.setMinimumSize(null);
                frame.setSize(890, 670);
                frame.validate();
                var dice = (java.awt.Component) field(frame, "regularFace").get(frame);
                var scroll = (javax.swing.JScrollPane) javax.swing.SwingUtilities
                        .getAncestorOfClass(javax.swing.JScrollPane.class, dice);
                assertFalse(scroll.getVerticalScrollBar().isVisible());
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            } finally {
                frame.dispose();
            }
        });
    }

    // GL-08: Windows ignores the screen scale for the smallest size, so the window restores it itself
    @Test
    void aWindowThatBecameTooSmallReturnsToTheSmallestSize() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeFalse(java.awt.GraphicsEnvironment.isHeadless(), "Requires the game window");
        var frame = new GameFrame[1];
        var smallest = new java.awt.Dimension[1];
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            frame[0] = new GameFrame();
            smallest[0] = frame[0].getMinimumSize();
            shrinkLikeWindows(frame[0], 450);
        });
        try {
            assertTimeoutPreemptively(java.time.Duration.ofSeconds(5), () -> {
                while (!smallest[0].equals(frame[0].getSize())) Thread.sleep(20);
            }, "the window should grow back to its smallest size");
        } finally {
            javax.swing.SwingUtilities.invokeAndWait(frame[0]::dispose);
        }
    }

    private static void showHardGame(GameFrame frame) {
        var game = new GameEngine(new BoardRepository())
                .start(Difficulty.HARD, List.of("Red", "Green", "Yellow", "Blue"), 0, List.of(RED, GREEN, YELLOW, BLUE));
        frame.observeSession(game, () -> false);
        frame.showGame();
        frame.render(game);
    }

    /** Makes the window smaller than its smallest size, as Windows allows on a screen with a scale of 150%. */
    private static void shrinkLikeWindows(GameFrame frame, int height) {
        frame.setMinimumSize(null);
        frame.setSize(600, height);
    }

    private static PlayerColor cardColour(java.awt.Component card) {
        try {
            var player = field(card, "player").get(card);
            return ((model.Player) player).color();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static PlayerColor[] colours(SetupPage setup) throws ReflectiveOperationException {
        return (PlayerColor[]) field(setup, "selectedColors").get(setup);
    }

    private static void call(Object target, String name, Class<?>[] types, Object... args) throws Exception {
        var method = target.getClass().getDeclaredMethod(name, types);
        method.setAccessible(true);
        method.invoke(target, args);
    }

    // GL-04: the window is busy for a moment after a move; the walk must still start on the first square
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void aBusyMomentAfterTheMoveDoesNotSkipTheFirstSquares(Difficulty difficulty) throws Exception {
        var engine = new GameEngine(new BoardRepository());
        var game = engine.start(difficulty, List.of("Red", "Green"));
        var board = new BoardPanel();
        try {
            board.setSize(700, 700);
            var piece = game.findPiece("red-0");
            engine.roll(game, new java.util.Random() {          // a six: out of the castle, onto the start square
                @Override public int nextInt(int bound) { return bound == 6 ? 5 : 0; }
            });
            engine.move(game, piece.id());
            board.setSession(game);                             // the board notes where every piece stands
            engine.shiftPiece(game, piece, 8);                 // an eight-square walk starts now
            board.setSession(game);
            assertEquals("red-0", field(board, "hopPieceId").get(board));

            var started = field(board, "hopStartedAt");
            started.setLong(board, started.getLong(board) - 300);   // 300 ms of work before the first frame
            paint(board);
            assertTrue(progress(board) < 1.5, "the first frame shows the hero near its first square (it used to skip about 4)");

            field(board, "hopLastFrame").setLong(board, System.currentTimeMillis() - 300); // busy again mid-walk
            double before = progress(board);
            paint(board);
            assertTrue(progress(board) - before < 2, "a busy moment holds the walk instead of skipping squares");
        } finally {
            board.cancelHop();
        }
    }

    private static java.lang.reflect.Field field(Object target, String name) throws ReflectiveOperationException {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static double progress(BoardPanel board) throws ReflectiveOperationException {
        var method = BoardPanel.class.getDeclaredMethod("hopProgress");
        method.setAccessible(true);
        return (double) method.invoke(board);
    }

    private static void paint(BoardPanel board) {
        var image = new java.awt.image.BufferedImage(700, 700, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        board.paint(graphics);
        graphics.dispose();
    }

    // GL-03
    @Test
    void theGameScreenBorrowsTheThemeAndLanguageControlsAndGivesThemBack() {
        var header = new GlobalHeader();
        var slot = new JPanel(new BorderLayout());
        assertSame(header, header.controls().getParent());

        header.lendControls(slot);
        assertSame(slot, header.controls().getParent(), "shown at the top of the game screen's right column");
        assertFalse(header.isVisible(), "no header row on the game screen");

        header.lendControls(null);
        assertSame(header, header.controls().getParent(), "back in the header row on the other screens");
        assertTrue(header.isVisible());
        assertEquals(0, slot.getComponentCount());
    }
}
