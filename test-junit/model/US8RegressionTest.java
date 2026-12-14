package model;

import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import view.GameFrame;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class US8RegressionTest {
    private static final List<PlayerColor> CLOCKWISE = List.of(RED, GREEN, YELLOW, BLUE);
    private GameEngine engine;

    @BeforeEach
    void createEngine() {
        engine = new GameEngine(new BoardRepository());
    }

    @ParameterizedTest(name = "{0}, starter index {1}")
    @MethodSource("lineups")
    void turnsFollowTheBoardForEverySelectionAndStarter(List<PlayerColor> colors, int starter) {
        List<String> names = colors.stream().map(color -> color.label() + " player").toList();
        GameSession session = engine.startNewGame(Difficulty.MEDIUM, names, starter, colors, new Random(42));
        List<Player> originalPlayers = List.copyOf(session.players());
        List<PlayerColor> participants = CLOCKWISE.stream().filter(colors::contains).toList();
        int first = participants.indexOf(colors.get(starter));

        for (int turn = 0; turn <= colors.size(); turn++) {
            PlayerColor expected = participants.get((first + turn) % participants.size());
            Player original = originalPlayers.stream().filter(p -> p.color() == expected).findFirst().orElseThrow();
            assertSame(original, session.current());
            assertEquals(names.get(colors.indexOf(expected)), session.current().name());
            if (turn < colors.size()) {
                engine.roll(session, new AliUS8Test.FixedDice(0, 0));
                engine.pass(session);
            }
        }
        assertEquals(originalPlayers, session.players());
    }

    private static Stream<Arguments> lineups() {
        return permutations(List.of(), CLOCKWISE).flatMap(colors ->
                IntStream.range(0, colors.size()).mapToObj(starter -> Arguments.of(colors, starter)));
    }

    private static Stream<List<PlayerColor>> permutations(List<PlayerColor> prefix, List<PlayerColor> remaining) {
        Stream<List<PlayerColor>> current = prefix.size() >= 2 ? Stream.of(prefix) : Stream.empty();
        return Stream.concat(current, remaining.stream().flatMap(color -> {
            List<PlayerColor> next = new ArrayList<>(prefix);
            next.add(color);
            return permutations(List.copyOf(next), remaining.stream().filter(other -> other != color).toList());
        }));
    }

    @Test
    void inspectingSurpriseDiceLeavesItPendingUntilTheOwnersRoll() {
        GameSession session = mediumGame();
        assertInstanceOf(BoostDiceStrategy.class, GameEngine.nextDiceStrategy(session));

        prepareSurprise(session);
        for (int inspect = 0; inspect < 2; inspect++) {
            assertInstanceOf(UltraBoostDiceStrategy.class, GameEngine.nextDiceStrategy(session));
            assertTrue(session.isUltraNextRoll());
            assertNull(session.dice());
            assertEquals(RED, session.current().color());
        }

        assertTrue(engine.roll(session, new AliUS8Test.FixedDice(1, 0)).ultraBoost());
        assertFalse(session.isUltraNextRoll());
        engine.pass(session);
        assertEquals(RED, session.current().color());
        assertInstanceOf(BoostDiceStrategy.class, GameEngine.nextDiceStrategy(session));
        engine.roll(session, new AliUS8Test.FixedDice(1, 0));
        engine.pass(session);
        assertEquals(GREEN, session.current().color());
        assertInstanceOf(BoostDiceStrategy.class, GameEngine.nextDiceStrategy(session));
    }

    @Test
    void legalMovementUsesEachPieceAndMatchesTheTruncatedMove() {
        GameSession session = blockedGame();
        List<Piece> pieces = session.current().pieces();

        assertEquals(new DiceRoll(4, 3, 2, 8, false), session.dice());
        assertEquals(8, engine.stepsFor(session, pieces.get(0)));
        assertEquals(3, GameEngine.legalStepsFor(session, pieces.get(0)));
        assertEquals(2, GameEngine.legalStepsFor(session, pieces.get(1)));
        assertEquals(0, GameEngine.legalStepsFor(session, pieces.get(2)));
        engine.move(session, pieces.get(0).id());
        assertEquals(3, pieces.get(0).pathIndex());
    }

    @Test
    void legalMovementPreservesFullMovePriorityAndHomeOvershootRules() {
        GameSession session = mediumGame();
        Board board = session.board();
        List<Piece> pieces = session.current().pieces();
        pieces.get(0).place(board, 0);
        pieces.get(1).place(board, 8);
        pieces.get(2).place(board, board.path(RED).size() - 2);
        placeDoubleBlock(session);
        engine.roll(session, new AliUS8Test.FixedDice(3, 2));

        assertEquals(0, GameEngine.legalStepsFor(session, pieces.get(0)));
        assertEquals(8, GameEngine.legalStepsFor(session, pieces.get(1)));
        assertEquals(0, GameEngine.legalStepsFor(session, pieces.get(2)));
    }

    @Test
    void mediumDiceLabelShowsThePendingSurpriseAndReturnsToBoostAfterTheRoll() throws Exception {
        onDesktop(frame -> {
            GameSession session = mediumGame();
            JLabel label = field(frame, "specialDieLabel", JLabel.class);
            frame.render(session);
            assertTrue(label.isVisible());
            assertEquals("BOOST", label.getText());

            prepareSurprise(session);
            frame.render(session);
            frame.render(session);
            assertEquals("ULTRABOOST", label.getText());
            assertTrue(session.isUltraNextRoll());

            engine.roll(session, new AliUS8Test.FixedDice(1, 0));
            frame.render(session);
            assertEquals("ULTRABOOST  ×0", label.getText());
            assertFalse(session.isUltraNextRoll());

            engine.pass(session);
            frame.render(session);
            assertEquals("BOOST", label.getText());
        });
    }

    @Test
    void gameFrameShowsLegalMovementForTheTargetedPiece() throws Exception {
        onDesktop(frame -> {
            GameSession session = blockedGame();
            JLabel instruction = field(frame, "instruction", JLabel.class);
            JComponent board = field(frame, "boardPanel", JComponent.class);
            frame.render(session);
            assertTrue(instruction.getText().contains("3 track / 2 track"));
            assertFalse(instruction.getText().contains("8 track"));

            paintBoard(board, session.board().size());
            List<Piece> pieces = session.current().pieces();
            pointAt(board, pieces.get(0).squareId(session.board()), MouseEvent.MOUSE_MOVED);
            assertTrue(instruction.getText().contains("3 TRACK"));
            assertFalse(instruction.getText().contains("2 TRACK"));
            pointAt(board, pieces.get(1).squareId(session.board()), MouseEvent.MOUSE_CLICKED);
            assertTrue(instruction.getText().contains("2 TRACK"));
            pointAt(board, pieces.get(2).squareId(session.board()), MouseEvent.MOUSE_MOVED);
            // a hero stopped by the block right in front of it gets no preview, only the reason
            assertTrue(instruction.getText().contains("A double block stops this hero on the next square."));
            assertFalse(instruction.getText().contains("0 TRACK"));
            board.dispatchEvent(new MouseEvent(board, MouseEvent.MOUSE_EXITED, 0, 0, 0, 0, 0, false));
            assertTrue(instruction.getText().contains("3 track / 2 track"));

            GameSession unrestricted = mediumGame();
            unrestricted.current().pieces().get(0).place(unrestricted.board(), 0);
            engine.roll(unrestricted, new AliUS8Test.FixedDice(3, 2));
            frame.render(unrestricted);
            assertTrue(instruction.getText().contains("8 track"));
        });
    }

    private GameSession mediumGame() {
        return engine.start(Difficulty.MEDIUM, List.of("Red", "Green"));
    }

    private void prepareSurprise(GameSession session) {
        engine.roll(session, new AliUS8Test.FixedDice(5, 2));
        engine.move(session, "red-0");
        SurpriseFixture.apply(engine, session, "red-0", SurpriseOutcome.ULTRABOOST, new AliUS8Test.FixedDice(0));
        engine.completeMove(session);
    }

    private GameSession blockedGame() {
        GameSession session = mediumGame();
        List<Piece> pieces = session.current().pieces();
        pieces.get(0).place(session.board(), 0);
        pieces.get(1).place(session.board(), 1);
        pieces.get(2).place(session.board(), 3);
        placeDoubleBlock(session);
        engine.roll(session, new AliUS8Test.FixedDice(3, 2));
        return session;
    }

    private static void placeDoubleBlock(GameSession session) {
        Board board = session.board();
        int blockIndex = board.path(GREEN).indexOf(board.path(RED).get(4));
        List<Piece> green = session.findPlayer(GREEN).pieces();
        green.get(0).place(board, blockIndex);
        green.get(1).place(board, blockIndex);
    }

    private static void onDesktop(java.util.function.Consumer<GameFrame> test) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a desktop for JFrame");
        SwingUtilities.invokeAndWait(() -> {
            GameFrame frame = new GameFrame();
            try {
                test.accept(frame);
            } finally {
                frame.dispose();
            }
        });
    }

    private static <T extends Component> T field(GameFrame frame, String name, Class<T> type) {
        try {
            var field = GameFrame.class.getDeclaredField(name);
            field.setAccessible(true);
            return type.cast(field.get(frame));
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    private static void paintBoard(JComponent board, int size) {
        int pixels = 22 + 40 * size;
        board.setSize(pixels, pixels);
        Graphics2D graphics = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_ARGB).createGraphics();
        try {
            board.paint(graphics);
        } finally {
            graphics.dispose();
        }
    }

    private static void pointAt(JComponent board, String square, int eventType) {
        Board.Position position = Board.Position.parse(square);
        int x = 11 + 40 * (position.column() - 1) + 20;
        int y = 11 + 40 * (position.row() - 1) + 20;
        board.dispatchEvent(new MouseEvent(board, eventType, 0, 0, x, y, 1, false));
    }
}
