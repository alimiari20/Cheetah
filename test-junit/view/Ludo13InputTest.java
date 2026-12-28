package view;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import javax.swing.*;
import model.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The mouse and the keyboard in a Ludo 13 match. The mouse is sent to the window, not to a button or a listener, so
 * Swing itself looks for what lies under it. Ludo 13 has a die of its own and no roll of the usual dice: pointing at
 * a hero on the track once failed while the board was painted, and the heroes could not be clicked any more.
 */
class Ludo13InputTest {
    private static final Map<PlayerColor, AiLevel> HUMANS = seats();
    @TempDir Path home;
    private ScreenPlayer player;
    private Thread.UncaughtExceptionHandler before;
    private final Queue<Throwable> failures = new ConcurrentLinkedQueue<>();

    @BeforeEach
    void openTheGame() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, failure) -> failures.add(failure));
        player = new ScreenPlayer(home);
    }

    @AfterEach
    void closeTheGame() throws Exception {
        if (player == null) return;
        player.close();
        Thread.setDefaultUncaughtExceptionHandler(before);
        assertEquals(List.of(), List.copyOf(failures), "nothing may fail in the event thread");
    }

    // ------------------------------------------------------------------------------------------------ the roll

    @ParameterizedTest(name = "Hebrew: {0}")
    @ValueSource(booleans = {false, true})
    void theFirstRollOfANewMatchWorksWithTheMouse(boolean hebrew) throws Exception {
        language(hebrew);
        ScreenPlayer.begin(() -> D13Mode.open(player.frame));
        clickButton("New match");
        clickButton("Start match");
        player.await("the first turn", () -> page() != null && page().roll.isEnabled());
        assertNull(GameDialog.top(player.frame), "nothing lies over the board");
        click(page().roll);
        player.await("the saved roll", () -> saved().getProperty("revision").equals("2"));
        player.await("the controls", () -> !mode().isBusy() && (page().roll.isEnabled() || mode().confirmButton().isEnabled()
                || !game().legal().isEmpty()));
    }

    @ParameterizedTest(name = "Hebrew: {0}")
    @ValueSource(booleans = {false, true})
    void theKeyRRollsOnceInATurn(boolean hebrew) throws Exception {
        language(hebrew);
        play(TeamMatchScreenTest.position(HUMANS, RED, null, Map.of("red-0", 4, "red-1", 9)));
        player.await("the turn", () -> page().roll.isEnabled());
        key(KeyEvent.VK_R);
        key(KeyEvent.VK_R);
        player.await("the saved roll", () -> saved().getProperty("revision").equals("2") && !mode().isBusy());
        assertFalse(saved().getProperty("face").isEmpty());
        if (ScreenPlayer.get(() -> game().session().phase() == GameSession.Phase.SELECT_PIECE)) {
            key(KeyEvent.VK_R);
            assertFalse(ScreenPlayer.get(() -> mode().isBusy()), "the turn already has its roll");
        }
    }

    // ----------------------------------------------------------------------------------------------- the mouse

    @ParameterizedTest
    @EnumSource(D13Game.Face.class)
    void pointingAtEveryLegalHeroOnTheTrackShowsItsRealLandingSquares(D13Game.Face face) throws Exception {
        play(TeamMatchScreenTest.position(HUMANS, RED, face, Map.of("red-0", 4, "red-1", 22, "yellow-0", 9, "green-0", 14)));
        ready();
        assertNull(ScreenPlayer.get(() -> game().session().dice()), "no invented roll of the usual dice");
        for (String hero : ScreenPlayer.get(() -> List.copyOf(game().session().legalPieceIds()))) {
            if (ScreenPlayer.get(() -> game().session().findPiece(hero).state()) != Piece.State.TRACK) continue;
            ScreenPlayer.get(() -> { list().clearSelection(); return null; });
            int targets = ScreenPlayer.get(() -> hits().size());
            pointAt(hero);
            paint();                                              // failed here with "Dice have not been rolled"
            assertEquals(targets, ScreenPlayer.get(() -> hits().size()), "every hero can still be clicked");
            var expected = ScreenPlayer.get(() -> {
                var route = game().session().findPiece(hero).route(game().session().board());
                var squares = new LinkedHashSet<String>();
                for (var move : game().legal())
                    for (var leg : move.legs()) if (leg.piece().equals(hero)) squares.add(route.get(leg.to()));
                return List.copyOf(squares);
            });
            assertFalse(expected.isEmpty(), hero);
            assertEquals(expected, ScreenPlayer.get(() -> mode().landings(hero)), hero);
        }
    }

    @ParameterizedTest(name = "Hebrew: {0}")
    @ValueSource(booleans = {false, true})
    void aHeroIsChosenAndItsMoveConfirmedWithTheMouse(boolean hebrew) throws Exception {
        language(hebrew);
        play(TeamMatchScreenTest.position(HUMANS, RED, D13Game.Face.K, Map.of("red-0", 4)));
        ready();
        var plain = paint();
        pointAt("red-0");
        assertTrue(changed(plain, paint(), square("red-0", 17)), "the landing square is marked");
        clickHero("red-0");
        player.await("the only move of the hero", () -> list().getSelectedValue() != null && mode().confirmButton().isEnabled());
        assertTrue(ScreenPlayer.get(() -> list().getSelectedValue().involves("red-0")));
        click(mode().confirmButton());
        player.await("the saved move", () -> saved().getProperty("red-0").equals("17"));
        player.await("the next player", () -> page().roll.isEnabled());
        assertEquals("GREEN", saved().getProperty("current"));
    }

    @Test
    void aBoardWithoutAMatchScreenAlsoSurvivesTheMouse() throws Exception {
        var match = TeamMatchScreenTest.position(HUMANS, RED, D13Game.Face.K, Map.of("red-0", 4));
        ScreenPlayer.get(() -> {
            var board = new BoardPanel();                        // as in the replay of a saved match
            board.setSession(match.game.session());
            assertNull(board.landingSquare("red-0"));
            return null;
        });
    }

    @Test
    void thePracticeBoardShowsTheLandingSquaresToo() throws Exception {
        ScreenPlayer.get(() -> {
            var practice = new FirstPlayPractice(() -> {});
            for (int lesson = 0; lesson < 2; lesson++) {
                practice.primary.doClick(0);
                practice.choices.setSelectedIndex(0);
                practice.primary.doClick(0);
            }
            practice.primary.doClick(0);
            var board = ScreenPlayer.all(practice, BoardPanel.class).get(0);
            board.setSize(600, 600);
            var plain = paint(board);
            int targets = hits(board).size();
            var at = centre(board, "red-0");
            board.dispatchEvent(new MouseEvent(board, MouseEvent.MOUSE_MOVED, 0, 0, at.x, at.y, 0, false));
            var pointed = paint(board);
            assertEquals(targets, hits(board).size());
            assertFalse(Arrays.equals(pixels(plain), pixels(pointed)), "a landing square is marked");
            return null;
        });
    }

    /** The usual game keeps its own preview: the square that its dice reach. */
    @Test
    void theUsualGameStillMarksTheSquareOfItsOwnDice() throws Exception {
        ScreenPlayer.get(() -> {
            var engine = new GameEngine(new BoardRepository());
            var game = engine.start(Difficulty.EASY, List.of("Red", "Green"));
            engine.roll(game, new Random() { @Override public int nextInt(int bound) { return 5; } });
            var board = new BoardPanel();
            board.setReducedMotion(true);
            board.setSize(710, 710);
            board.setSession(game);
            var plain = paint(board);
            var at = centre(board, "red-0");
            board.dispatchEvent(new MouseEvent(board, MouseEvent.MOUSE_MOVED, 0, 0, at.x, at.y, 0, false));
            String start = game.findPiece("red-0").route(game.board()).get(0);
            assertEquals(start, board.landingSquare("red-0"));
            assertTrue(changed(board, plain, paint(board), start));
            return null;
        });
    }

    @Test
    void aPreviewThatFailsLeavesTheHeroesClickable() throws Exception {
        play(TeamMatchScreenTest.position(HUMANS, RED, D13Game.Face.K, Map.of("red-0", 4)));
        ready();
        ScreenPlayer.get(() -> {
            page().board.setMovePreview(id -> { throw new IllegalStateException("test"); });
            return null;
        });
        pointAt("red-0");
        paint();
        clickHero("red-0");
        player.await("the chosen move", () -> list().getSelectedValue() != null);
    }

    // ------------------------------------------------------------------------------- turns, saves and the lock

    @ParameterizedTest(name = "Hebrew: {0}")
    @ValueSource(booleans = {false, true})
    void aTurnWithoutAMoveEndsWithTheMouse(boolean hebrew) throws Exception {
        language(hebrew);
        play(TeamMatchScreenTest.position(HUMANS, RED, D13Game.Face.TWO, Map.of()));
        player.await("End turn", () -> mode().confirmButton().isEnabled()
                && mode().confirmButton().getText().equals(Messages.get("End turn")));
        click(mode().confirmButton());
        player.await("the saved pass", () -> saved().getProperty("current").equals("GREEN"));
        player.await("the next roll", () -> page().roll.isEnabled());
    }

    @Test
    void everySaveGivesTheControlsBack() throws Exception {
        play(TeamMatchScreenTest.position(HUMANS, RED, null, Map.of()));
        for (int turn = 0; turn < 8; turn++) {
            player.await("a roll", () -> page().roll.isEnabled());
            int revision = Integer.parseInt(saved().getProperty("revision"));
            ScreenPlayer.get(() -> {
                mode().roll();
                assertTrue(mode().isBusy(), "locked while it is saved");
                assertFalse(page().roll.isEnabled());
                return null;
            });
            player.await("the save", () -> !mode().isBusy());
            assertEquals(revision + 1, Integer.parseInt(saved().getProperty("revision")));
            if (ScreenPlayer.get(() -> page().roll.isEnabled())) continue;
            ScreenPlayer.get(() -> {
                if (!game().legal().isEmpty()) list().setSelectedIndex(0);
                assertTrue(mode().confirmButton().isEnabled());
                return null;
            });
            click(mode().confirmButton());
            player.await("the end of the action or a question", () -> page().roll.isEnabled() || questionOpen());
            if (questionOpen()) answerQuestion();                 // the die is random, so a hero may land on a star
            player.await("the end of the action", () -> page().roll.isEnabled());
        }
    }

    /** The match above meets a question only when the die says so; here the hero always lands on a star. */
    @Test
    void aQuestionAfterAMoveGivesTheControlsBack() throws Exception {
        int star = TeamMatchScreenTest.star();
        play(TeamMatchScreenTest.position(HUMANS, RED, D13Game.Face.TWO, Map.of("red-0", star - 2)));
        ready();
        ScreenPlayer.get(() -> { list().setSelectedIndex(0); return null; });
        click(mode().confirmButton());
        player.await("the question", this::questionOpen);
        assertFalse(ScreenPlayer.get(() -> page().roll.isEnabled()), "locked until it is answered");
        answerQuestion();
        player.await("the next turn", () -> page().roll.isEnabled());
        assertEquals("1", saved().getProperty("askedRED"));
    }

    @Test
    void aPageThatCannotBeDrawnCompletelyDoesNotLockTheMatch() throws Exception {
        play(TeamMatchScreenTest.position(HUMANS, RED, null, Map.of("red-0", 4, "red-1", 9)));
        player.await("the turn", () -> page().roll.isEnabled());
        var labels = (JLabel[]) field(page(), "players");
        var label = labels[0];
        labels[0] = null;                                         // every drawing of the page fails from now on
        click(page().roll);
        player.await("the saved roll", () -> saved().getProperty("revision").equals("2") && !mode().isBusy());
        labels[0] = label;
        ScreenPlayer.get(() -> { mode().availabilityChanged(); return null; });
        player.await("a decision", () -> page().roll.isEnabled() || mode().confirmButton().isEnabled() || list().isEnabled());
    }

    @Test
    void aSavedStepUnlocksTheMatchAlsoWhenItsCallbackFails() throws Exception {
        play(TeamMatchScreenTest.position(HUMANS, RED, null, Map.of("red-0", 4)));
        player.await("the turn", () -> page().roll.isEnabled());
        var persist = D13Mode.class.getDeclaredMethod("persist", String.class, Runnable.class, Runnable.class);
        persist.setAccessible(true);
        var called = new boolean[1];
        Runnable fails = () -> { called[0] = true; throw new IllegalStateException("the callback fails"); };
        Runnable nothing = () -> { };
        assertFalse(ScreenPlayer.get(() -> {
            persist.invoke(mode(), "Test", fails, nothing);
            return page().roll.isEnabled();
        }), "locked while the step is being saved");
        player.await("the turn again", () -> called[0] && !mode().isBusy() && page().roll.isEnabled());
    }

    @Test
    void aStepThatCannotBeRecordedReturnsToTheMenuAndTheSavedTurnRemains() throws Exception {
        play(TeamMatchScreenTest.position(HUMANS, RED, null, Map.of("red-0", 4)));
        player.await("the turn", () -> page().roll.isEnabled());
        var questions = D13Mode.class.getDeclaredField("questions");
        questions.setAccessible(true);
        questions.set(mode(), null);                              // the picture of the match cannot be made
        click(page().roll);
        player.awaitText("Could not save. Reopen the last saved turn from Resume.");
        clickButton("OK");
        player.await("the menu", () -> page() == null);
        assertEquals("1", saved().getProperty("revision"));
        var kept = TeamMatch.restore(saved());
        ScreenPlayer.begin(() -> D13Mode.launch(player.frame, kept, true));
        player.await("the saved turn", () -> page() != null && page().roll.isEnabled());
    }

    @Test
    void aCancelledQuestionGivesTheRollBackAfterALanguageChange() throws Exception {
        play(TeamMatchScreenTest.position(HUMANS, RED, null, Map.of("red-0", 4)));
        player.await("the turn", () -> page().roll.isEnabled());
        var mode = mode();
        ScreenPlayer.begin(mode::leave);
        player.awaitText("RETURN TO MAIN MENU?");
        language(true);
        player.await("the page drawn behind the question", () -> !page().roll.isEnabled());
        ScreenPlayer.begin(() -> GameDialog.top(player.frame).goBack());
        player.await("the turn again", () -> GameDialog.top(player.frame) == null && page().roll.isEnabled());
    }

    @ParameterizedTest(name = "Hebrew: {0}")
    @ValueSource(booleans = {false, true})
    void theComputerPlaysUnderTheMouseAndThenAPersonRolls(boolean hebrew) throws Exception {
        language(hebrew);
        play(TeamMatchScreenTest.position(seats(RED), RED, D13Game.Face.K, Map.of("red-0", 4)));
        paint();
        pointAt("red-0");
        paint();
        assertEquals(List.of(), ScreenPlayer.get(() -> game().session().current().color() == RED
                ? mode().landings("red-0") : List.of()), "its move is not the player's choice");
        player.await("the person's turn", () -> page().roll.isEnabled());
        assertEquals("GREEN", saved().getProperty("current"));
        click(page().roll);
        player.await("the person's roll", () -> Integer.parseInt(saved().getProperty("revision")) >= 3 && !mode().isBusy());
    }

    // ---------------------------------------------------------------------------------------------- the screen

    private static Map<PlayerColor, AiLevel> seats(PlayerColor... computers) {
        var seats = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
        for (var color : PlayerColor.values())
            seats.put(color, List.of(computers).contains(color) ? AiLevel.HARD : AiLevel.HUMAN);
        return seats;
    }

    private void language(boolean hebrew) throws Exception {
        ScreenPlayer.get(() -> { Messages.apply(hebrew); return null; });
    }

    private void play(TeamMatch match) throws Exception {
        ScreenPlayer.get(() -> { new D13Mode(player.frame, match, new QuestionBank(new Random(1))).start(false); return null; });
    }

    /** The first save is over and the player may choose a hero; the page has its final size. */
    private void ready() throws Exception {
        player.await("the choice", () -> !mode().isBusy() && list().isEnabled() && page().board.getWidth() > 300);
        paint();
    }

    private TeamBoard page() {
        return ScreenPlayer.all(player.frame.getContentPane(), TeamBoard.class).stream().findFirst().orElse(null);
    }

    private D13Mode mode() throws Exception { return (D13Mode) field(player.frame, "tactical"); }
    private D13Game game() throws Exception { return (D13Game) field(mode(), "game"); }

    @SuppressWarnings("unchecked")
    private JList<D13Game.Action> list() throws Exception { return (JList<D13Game.Action>) field(mode(), "actionList"); }

    private Properties saved() throws Exception { return player.history().teamEntries(false).get(0); }

    private static Object field(Object owner, String name) throws Exception {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private List<?> hits() throws Exception { return hits(page().board); }
    private static List<?> hits(BoardPanel board) throws Exception { return (List<?>) field(board, "hitTargets"); }

    /** The middle of a hero on the painted board. */
    private static Point centre(BoardPanel board, String hero) throws Exception {
        for (Object hit : hits(board))
            if (hero.equals(field(hit, "id")))
                return new Point((int) Math.round((double) field(hit, "x")), (int) Math.round((double) field(hit, "y")));
        throw new AssertionError("No click area for " + hero);
    }

    private BufferedImage paint() throws Exception { return ScreenPlayer.get(() -> paint(page().board)); }

    private static BufferedImage paint(BoardPanel board) {
        var picture = new BufferedImage(board.getWidth(), board.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = picture.createGraphics();
        try { board.paint(graphics); } finally { graphics.dispose(); }
        return picture;
    }

    private static int[] pixels(BufferedImage picture) {
        return picture.getRGB(0, 0, picture.getWidth(), picture.getHeight(), null, 0, picture.getWidth());
    }

    private String square(String hero, int at) throws Exception {
        return ScreenPlayer.get(() -> game().session().findPiece(hero).route(game().session().board()).get(at));
    }

    private boolean changed(BufferedImage before, BufferedImage after, String square) throws Exception {
        return ScreenPlayer.get(() -> changed(page().board, before, after, square));
    }

    /** Whether the middle of this square looks different. */
    private static boolean changed(BoardPanel board, BufferedImage before, BufferedImage after, String square) throws Exception {
        int size = ((GameSession) field(board, "session")).board().size();
        double side = Math.min((board.getWidth() - 22.0) / size, (board.getHeight() - 22.0) / size);
        var at = Board.Position.parse(square);
        int x = (int) ((board.getWidth() - side * size) / 2 + (at.column() - .5) * side);
        int y = (int) ((board.getHeight() - side * size) / 2 + (at.row() - .5) * side);
        if ((boolean) field(board, "inScenery")) {                  // the leaning board of the match
            var place = SunsetBoard.fit(board.getWidth(), board.getHeight()).at(at.column() - .5, at.row() - .5);
            x = (int) place.getX();
            y = (int) place.getY();
        }
        return before.getRGB(x, y) != after.getRGB(x, y);
    }

    // ------------------------------------------------------------------------------- the mouse and the keyboard

    private void pointAt(String hero) throws Exception { mouse(page().board, ScreenPlayer.get(() -> centre(page().board, hero)), false); }
    private void clickHero(String hero) throws Exception { mouse(page().board, ScreenPlayer.get(() -> centre(page().board, hero)), true); }
    private void click(JComponent button) throws Exception { mouse(button, new Point(button.getWidth() / 2, button.getHeight() / 2), true); }

    /** A question of a person starts behind its cover, without its answers. */
    private boolean questionOpen() throws Exception { return player.offers(Messages.get("SHOW QUESTION")); }

    private void answerQuestion() throws Exception {
        player.press(Messages.get("SHOW QUESTION"));
        player.await("the answers", () -> !player.shown(JRadioButton.class).isEmpty());
        ScreenPlayer.get(() -> { ScreenPlayer.all(player.front(), JRadioButton.class).get(0).setSelected(true); return null; });
        player.press("CHECK ANSWER");
        player.press("OK");
    }

    private void clickButton(String text) throws Exception {
        var found = new AbstractButton[1];
        player.await("the button " + text, () -> {
            for (var button : ScreenPlayer.all(player.front(), AbstractButton.class))
                if (button.isShowing() && button.isEnabled() && button.getWidth() > 0
                        && Messages.get(text).equals(button.getText())) found[0] = button;
            return found[0] != null;
        });
        click(found[0]);
    }

    /** Sends the mouse to the window: Swing finds the component under it, with everything that lies over the page. */
    private void mouse(Component target, Point at, boolean click) throws Exception {
        ScreenPlayer.get(() -> {
            var point = SwingUtilities.convertPoint(target, at, player.frame);
            var events = Toolkit.getDefaultToolkit().getSystemEventQueue();
            long now = System.currentTimeMillis();
            events.postEvent(new MouseEvent(player.frame, MouseEvent.MOUSE_MOVED, now, 0, point.x, point.y, 0, false));
            if (click) {
                int held = InputEvent.BUTTON1_DOWN_MASK, button = MouseEvent.BUTTON1;
                events.postEvent(new MouseEvent(player.frame, MouseEvent.MOUSE_PRESSED, now, held, point.x, point.y, 1, false, button));
                events.postEvent(new MouseEvent(player.frame, MouseEvent.MOUSE_RELEASED, now, 0, point.x, point.y, 1, false, button));
                events.postEvent(new MouseEvent(player.frame, MouseEvent.MOUSE_CLICKED, now, 0, point.x, point.y, 1, false, button));
            }
            return null;
        });
        ScreenPlayer.get(() -> null);                             // the events before this one have arrived
    }

    /** The shortcut of the window, also where a Mac keeps the window of a test behind and gives it no keyboard. */
    private void key(int code) throws Exception {
        ScreenPlayer.get(() -> SwingUtilities.processKeyBindings(
                new KeyEvent(page(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, code, (char) code)));
    }
}
