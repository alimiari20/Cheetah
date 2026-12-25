package view;

import controller.GameController;
import model.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** The switch in the setup page, the hearts beside the board and the end screen of the team mode. */
class CheetahModeViewTest {
    private static final Pattern ENGLISH = Pattern.compile("[A-Za-z]{2,}");
    private boolean wasHebrew;

    @BeforeEach void rememberLanguage() { assumeFalse(GraphicsEnvironment.isHeadless()); wasHebrew = Messages.isHebrew(); }
    @AfterEach void restoreLanguage() throws Exception { SwingUtilities.invokeAndWait(() -> Messages.apply(wasHebrew)); }

    @Test
    void theSwitchIsOffUntilAPlayerTurnsItOn() throws Exception {
        onScreen(() -> {
            var started = new ArrayList<SetupDialog.Config>();
            var page = new SetupPage(() -> {}, started::add);
            var engine = new GameEngine(new BoardRepository());
            page.setPreviewProvider((difficulty, colors) -> engine.start(difficulty,
                    List.of("A", "B", "C", "D").subList(0, colors.size()), 0, colors));
            var choice = (CheetahCard.Choice) field(page, "cheetah");
            var preview = (BoardPanel) field(page, "preview");
            assertFalse(choice.chosen());
            assertNull(((GameSession) field(preview, "session")).cheetah());
            invoke(page, "submit");
            choice.toggle.doClick(0);
            assertNotNull(((GameSession) field(preview, "session")).cheetah());
            invoke(page, "submit");
            choice.toggle.doClick(0);
            invoke(page, "submit");
            assertEquals(List.of(false, true, false), started.stream().map(SetupDialog.Config::cheetah).toList());
        });
    }

    @Test
    void theHeartsAreShownOnlyInAMatchAgainstTheCheetah() throws Exception {
        onScreen(() -> {
            var frame = new GameFrame();
            try {
                var engine = new GameEngine(new BoardRepository());
                var status = (CheetahCard.Status) field(frame, "cheetahStatus");
                frame.render(engine.start(Difficulty.EASY, List.of("A", "B"), 0));
                assertFalse(status.isVisible());
                var team = engine.start(Difficulty.EASY, List.of("A", "B"), 0);
                GameEngine.releaseCheetah(team, new Random(1));
                frame.render(team);
                assertTrue(status.isVisible());
                assertTrue(texts(status).contains(Messages.get("Hearts left: " + CheetahHunt.lives(Difficulty.EASY))));
                frame.render(engine.start(Difficulty.EASY, List.of("A", "B"), 0));
                assertFalse(status.isVisible());
            } finally { frame.dispose(); }
        });
    }

    /** The last move of the match goes through the real controller and windows: the team wins, or loses its last heart. */
    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void theMatchEndsWithOneTeamResultAndIsNotStoredInTheHistory(boolean hebrew, boolean lost, @TempDir Path directory) throws Exception {
        onScreen(() -> {
            Theme.install();
            Messages.apply(hebrew);
            var match = new Match(directory, new Random() { @Override public int nextInt(int bound) { return 0; } }, Difficulty.EASY);
            var game = match.game;
            int home = game.board().path(PlayerColor.RED).size() - 1;
            try {
                if (lost) {
                    // red has rolled no 6 in its castle, so its turn ends the round: the cheetah catches the last heart
                    var hunt = game.cheetah();
                    install(hunt, "caught", hunt.lives() - 1);
                    var path = game.board().path(PlayerColor.YELLOW);
                    place(game, "yellow-0", path.indexOf(hunt.square()) + 1);
                    var plan = CheetahHunt.class.getDeclaredMethod("planNextRun", GameSession.class);
                    plan.setAccessible(true);
                    plan.invoke(hunt, game);
                    install(game, "currentPlayer", 1);
                    for (int i = 1; i < 4; i++) place(game, "yellow-" + i, home);
                    place(game, "yellow-0", path.indexOf(hunt.target()) - 1);
                } else for (Player player : game.players()) for (Piece piece : player.pieces())
                    place(game, piece.id(), piece.id().equals("red-3") ? home - 1 : home);
                if (!lost) {
                    var ranking = GameSession.class.getDeclaredMethod("mutableRanking");
                    ranking.setAccessible(true);
                    ((List<PlayerColor>) ranking.invoke(game)).add(PlayerColor.YELLOW);
                }
                match.controller.roll();
                match.controller.selectPiece(lost ? "yellow-0" : "red-3");
            } finally { match.close(); }
            assertEquals(GameSession.Phase.FINISHED, game.phase());
            assertEquals(lost, game.cheetah().hasWon());
            assertEquals(1, match.shown.size(), "one end screen");
            var texts = match.shown.get(0);
            assertTrue(texts.contains(Messages.get(lost ? "THE CHEETAH WON THIS TIME" : "★  YOUR TEAM WON!  ★")), texts.toString());
            assertTrue(texts.contains(Messages.get("Ana's heroes Home: " + (lost ? 0 : 4) + "/4")), texts.toString());
            assertTrue(texts.stream().noneMatch(text -> text.contains("LOSER") || text.contains("WINNER") || text.contains("#1")));
            if (hebrew) for (String text : texts)
                assertFalse(ENGLISH.matcher(text.replace("Ana", "").replace("Ben", "")).find(), text);
            assertTrue(match.history.readEntries().isEmpty());
        });
    }

    /** "Opponent backward" pushes the cheetah: no piece of a teammate has to be chosen, and the turn goes on. */
    @Test
    void theOpponentBackwardSurprisePushesTheCheetah(@TempDir Path directory) throws Exception {
        onScreen(() -> {
            Messages.apply(false);
            var match = new Match(directory, new Random() { @Override public int nextInt(int bound) { return bound == 100 ? 15 : bound == 3 ? 1 : 0; } }, Difficulty.MEDIUM);
            var game = match.game;
            try {
                var path = game.board().path(PlayerColor.RED);
                int gift = 1;
                while (!"surprise".equals(game.board().cell(path.get(gift)).symbol())) gift++;
                place(game, "red-0", gift - 1);
                place(game, "yellow-0", 10);
                match.controller.roll();
                match.controller.selectPiece("red-0");
            } finally { match.close(); }
            assertTrue(match.shown.stream().anyMatch(texts -> texts.toString().contains("The cheetah")), match.shown.toString());
            assertEquals(PlayerColor.YELLOW, game.current().color());
            assertEquals(GameSession.Phase.ROLL, game.phase());
            assertEquals(10, game.findPiece("yellow-0").pathIndex(), "a teammate is not pushed");
        });
    }

    /** The warning belongs to the person whose turn it is; it is marked on the board, written, and heard once in the turn. */
    @Test
    void aHeroInDangerIsMarkedAndTheWarningIsHeardOnceInATurn(@TempDir Path directory) throws Exception {
        onScreen(() -> {
            Messages.apply(false);
            boolean sound = FamilySettings.sound;
            FamilySettings.sound = false;
            var match = new Match(directory, new Random(4), Difficulty.MEDIUM);
            try {
                var game = match.game;
                var hunt = game.cheetah();
                var path = game.board().path(PlayerColor.RED);
                var status = (CheetahCard.Status) field(match.frame, "cheetahStatus");
                var board = field(match.frame, "boardPanel");
                var sounding = (Timer) field(match.frame, "warningSound");
                assertEquals(List.of(), field(board, "dangers"));
                place(game, "red-1", path.indexOf(hunt.square()) + 1);
                match.frame.render(game);
                assertEquals(List.of(new CheetahHunt.Danger("red-1", false)), field(board, "dangers"));
                assertTrue(texts(status).toString().contains("Careful! The cheetah is close to piece 2"));
                assertTrue(sounding.isRunning());
                sounding.stop();
                match.frame.render(game);
                assertFalse(sounding.isRunning(), "once in a turn");
                var plan = CheetahHunt.class.getDeclaredMethod("planNextRun", GameSession.class);
                plan.setAccessible(true);
                plan.invoke(hunt, game);
                match.frame.render(game);
                assertEquals(List.of(new CheetahHunt.Danger("red-1", true)), field(board, "dangers"));
                assertTrue(texts(status).toString().contains("Careful! Piece 2 will be caught"));
                match.frame.render(game, true);
                assertEquals(List.of(), field(board, "dangers"), "not for a computer player");
                install(game, "currentPlayer", 1);
                install(game, "turn", 2);
                match.frame.render(game);
                assertEquals(List.of(), field(board, "dangers"), "not for a teammate's hero");
                assertFalse(sounding.isRunning());
                install(game, "currentPlayer", 0);
                install(game, "turn", 3);
                match.frame.render(game);
                assertTrue(sounding.isRunning(), "again in the next turn");
            } finally { FamilySettings.sound = sound; match.close(); }
        });
    }

    /** A match of two people; every window that opens is read and closed. */
    private static final class Match {
        final GameFrame frame = new GameFrame();
        final HistoryRepository history;
        final GameController controller;
        final GameSession game;
        final List<List<String>> shown = new ArrayList<>();
        final Timer windows;
        Match(Path directory, Random random, Difficulty difficulty) throws Exception {
            history = new HistoryRepository(directory.resolve("history.csv"));
            var engine = new GameEngine(new BoardRepository());
            controller = new GameController(frame, engine, history, random);
            game = engine.startNewGame(difficulty, List.of("Ana", "Ben"), 0,
                    List.of(PlayerColor.RED, PlayerColor.YELLOW), new Random(4));
            GameEngine.releaseCheetah(game, new Random(4));
            ((BoardPanel) field(frame, "boardPanel")).setReducedMotion(true);
            install(controller, "session", game);
            install(controller, "recorder", new ReplayRecorder(game, java.util.Map.of()));
            install(controller, "questions", new QuestionBank(new Random(4)));
            frame.observeSession(game, () -> false);
            frame.setVisible(true);
            frame.showGame();
            frame.render(game);
            windows = new Timer(20, event -> {
                for (Window window : frame.getOwnedWindows())
                    if (window instanceof JDialog dialog && dialog.isShowing()) {
                        shown.add(texts(dialog));
                        dialog.dispose();
                    }
            });
            windows.start();
        }
        void close() { windows.stop(); frame.dispose(); }
    }
    private static void place(GameSession game, String id, int index) throws ReflectiveOperationException {
        var place = Piece.class.getDeclaredMethod("place", Board.class, int.class);
        place.setAccessible(true);
        place.invoke(game.findPiece(id), game.board(), index);
    }

    @Test
    void everyMessageOfTheModeHasHebrew() throws Exception {
        onScreen(() -> {
            Messages.apply(true);
            for (String text : List.of("The cheetah caught Omar's piece 2. Hearts left: 7.", "EVERYONE VS THE CHEETAH",
                    "Surprise: The cheetah stays where it is.", "Surprise: The cheetah goes back one square!",
                    "Surprise: The cheetah goes back 3 squares!", "Omar brought all four heroes Home!",
                    "Game over! The team won.", "Game over! The cheetah won.", "Omar's heroes Home: 3/4",
                    "10 hearts for the whole team", "After this round it runs 4 squares", "After this round it runs one square",
                    "It stays where it is this round", "Hearts left: 3", "Careful!",
                    "Careful! Piece 2 will be caught if it stays there alone", "Careful! The cheetah is close to piece 3",
                    "Careful! The cheetah is close to 2 of your heroes"))
                assertFalse(ENGLISH.matcher(Messages.get(text).replace("Omar", "")).find(), Messages.get(text));
        });
    }

    private interface Task { void run() throws Exception; }
    private static void onScreen(Task task) throws Exception {
        Throwable[] failure = {null};
        SwingUtilities.invokeAndWait(() -> { try { task.run(); } catch (Throwable thrown) { failure[0] = thrown; } });
        if (failure[0] instanceof Error error) throw error;
        if (failure[0] != null) throw new AssertionError(failure[0]);
    }
    private static List<String> texts(Container root) {
        var found = new ArrayList<String>();
        for (Component child : root.getComponents()) {
            if (child instanceof JLabel label && label.getText() != null) found.add(label.getText());
            if (child instanceof javax.swing.text.JTextComponent area) found.add(area.getText());
            if (child instanceof AbstractButton button && button.getText() != null) found.add(button.getText());
            if (child instanceof Container inner) found.addAll(texts(inner));
        }
        // the language box of the header lists the languages by their own names
        found.removeIf(text -> text.equals("English"));
        return found;
    }
    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
    private static void install(Object owner, String name, Object value) throws ReflectiveOperationException {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(owner, value);
    }
    private static void invoke(Object owner, String name) throws ReflectiveOperationException {
        var method = owner.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(owner);
    }
}
