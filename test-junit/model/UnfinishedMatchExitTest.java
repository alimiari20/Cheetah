package model;

import controller.GameController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import view.GameFrame;
import view.Messages;
import view.SetupDialog;
import view.Theme;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Predicate;

import static model.PlayerColor.BLUE;
import static model.PlayerColor.RED;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class UnfinishedMatchExitTest {
    @Test
    void leavingAnUnfinishedGameStopsTimersAndPreservesCompletedHistory(@TempDir Path directory) throws Exception {
        exerciseExit(directory, false);
    }

    static void exerciseExit(Path directory, boolean stagedOpponent) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires Swing dialogs");
        var engine = new GameEngine(new BoardRepository());
        var history = new HistoryRepository(directory.resolve("history.csv"));
        var existing = engine.start(Difficulty.EASY, List.of("Previous", "Second"), 0, List.of(RED, BLUE));
        var recorder = new ReplayRecorder(existing, Map.of());
        int finish = existing.board().path(RED).size() - 1;
        var previousPieces = existing.current().pieces();
        previousPieces.subList(0, 3).forEach(piece -> piece.place(existing.board(), finish));
        var last = previousPieces.get(3);
        last.place(existing.board(), finish - 1);
        recorder.roll(engine.roll(existing, new Random() {
            @Override public int nextInt(int bound) { return 0; }
        }));
        assertTrue(engine.move(existing, last.id()).finished());
        recorder.record(Replay.Kind.MOVE);
        var entry = history.save(existing);
        var repository = new ReplayRepository(history);
        var previousReplay = recorder.complete();
        repository.save(entry, previousReplay);
        var files = savedFiles(directory);

        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            var frame = new GameFrame();
            try {
                var controller = new GameController(frame, engine, history, draws(stagedOpponent));
                GameSession unfinished = installFixture(engine, frame, controller, stagedOpponent);
                frame.setVisible(true);
                frame.showGame();
                frame.render(unfinished);
                var turnTimer = (Timer) read(frame, "turnTimer");
                var clock = (Timer) read(frame, "clock");
                var aiDelay = (Timer) read(controller, "aiDelay");
                assertTrue(turnTimer.isRunning());
                assertTrue(clock.isRunning());

                if (stagedOpponent) {
                    controller.roll();
                    dismiss(2, frame, dialog -> dialog.dispose(), () -> controller.selectPiece("red-0"));   // roll, then the result
                    assertEquals(java.util.Set.of("blue-0"),
                            unfinished.pendingOpponentBackwardSelection().orElseThrow().targets());
                } else {
                    controller.roll();
                    assertFalse(unfinished.legalPieceIds().isEmpty(), "Leave during a live piece selection");
                }
                var positions = positions(unfinished);
                JButton exit = button(frame, b -> b.isShowing() && Messages.get("⌂  MENU").equals(b.getText()));   // MENU leaves the game
                assertNotNull(exit);
                dismissOne(frame, dialog -> {
                    JButton leave = button(dialog, b -> Messages.get("LEAVE GAME").equals(b.getText()));
                    assertNotNull(leave);
                    leave.doClick(0);
                }, () -> exit.doClick(0));
                assertEquals("MENU", read(frame, "currentScreen"));
                assertNull(read(controller, "session"));
                assertNull(read(controller, "recorder"));
                assertFalse(turnTimer.isRunning());
                assertFalse(clock.isRunning());
                assertFalse(aiDelay.isRunning());
                assertFalse(frame.isCapturePlaying());
                assertTrue(unfinished.ranking().isEmpty());
                assertNotEquals(GameSession.Phase.FINISHED, unfinished.phase());
                assertEquals(positions, positions(unfinished));
                assertEquals(files, assertDoesNotThrow(() -> savedFiles(directory)));

                JButton newGame = button(frame, b -> b.isShowing() && Messages.get("NEW GAME").equals(b.getText()));
                assertNotNull(newGame);
                newGame.doClick(0);
                assertEquals("SETUP", read(frame, "currentScreen"), "An abandoned match must not block New Game");
                startThroughOpeningRoll(frame, controller);
                var replacement = (GameSession) read(controller, "session");
                assertNotSame(unfinished, replacement);
                assertEquals(1, replacement.turn());
                assertEquals(GameSession.Phase.ROLL, replacement.phase());
                assertTrue(replacement.ranking().isEmpty());
                assertTrue(replacement.legalPieceIds().isEmpty());
                assertTrue(replacement.pendingOpponentBackwardSelection().isEmpty());
                assertEquals(0, replacement.pendingExtraRolls());
                assertFalse(replacement.isUltraNextRoll());
                assertEquals(0, replacement.temporaryEffectDepth());
                assertTrue(positions(replacement).stream().allMatch(index -> index == -1));
                assertTrue(frame.isGameVisible());
                assertTrue(turnTimer.isRunning());
                var loop = java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
                var drain = new Timer(650, event -> loop.exit());
                drain.setRepeats(false);
                drain.start();
                loop.enter();
                assertSame(replacement, read(controller, "session"));
                assertEquals(GameSession.Phase.ROLL, replacement.phase());
                assertEquals(1, replacement.turn());
                assertTrue(positions(replacement).stream().allMatch(index -> index == -1));
                assertEquals(positions, positions(unfinished));
            } finally {
                frame.dispose();
            }
        });
        assertEquals(files, savedFiles(directory));
        assertEquals(List.of(entry), history.readEntries());
        assertEquals(previousReplay.frames(), repository.load(entry).orElseThrow().frames());
    }

    private static GameSession installFixture(GameEngine engine, GameFrame frame, GameController controller,
                                              boolean stagedOpponent) {
        var board = engine.start(stagedOpponent ? Difficulty.MEDIUM : Difficulty.EASY,
                List.of("Red", "Blue"), 0, List.of(RED, BLUE)).board();
        var game = new GameSession(board, List.of(new Player("Red", RED), new Player("Blue", BLUE)));
        game.turn(2);
        if (stagedOpponent) {
            var path = board.path(RED);
            int surprise = java.util.stream.IntStream.range(1, path.size() - 6)
                    .filter(index -> "surprise".equals(board.cell(path.get(index)).symbol()))
                    .findFirst().orElseThrow();
            game.findPiece("red-0").place(board, surprise - 1);
            game.findPiece("blue-0").place(board, 17);
        }
        try {
            var sessionField = GameController.class.getDeclaredField("session");
            sessionField.setAccessible(true);
            sessionField.set(controller, game);
            var recorderField = GameController.class.getDeclaredField("recorder");
            recorderField.setAccessible(true);
            recorderField.set(controller, new ReplayRecorder(game, Map.of()));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        frame.observeSession(game, () -> false);
        return game;
    }

    private static void startThroughOpeningRoll(GameFrame frame, GameController controller) {
        var config = new SetupDialog.Config(Difficulty.EASY, List.of("New Red", "New Blue"),
                List.of(RED, BLUE), List.of(AiLevel.HUMAN, AiLevel.HUMAN));
        long deadline = System.nanoTime() + 6_000_000_000L;
        var timer = new Timer(20, event -> {
            for (var window : frame.getOwnedWindows()) {
                if (!(window instanceof JDialog dialog) || !dialog.isShowing()) continue;
                if (System.nanoTime() >= deadline) {
                    dialog.dispose();
                    continue;
                }
                JButton next = button(dialog, b -> b.isEnabled() && b.getText().startsWith("START GAME"));
                if (next != null) next.doClick(0);
                // The first-player dialog has no roll button: a human rolls with Enter (or by clicking the die).
                var rollDie = dialog.getRootPane().getActionMap().get("rollDie");
                if (rollDie != null && dialog.isShowing()) {
                    rollDie.actionPerformed(new java.awt.event.ActionEvent(dialog, 0, "ENTER"));
                }
            }
        });
        timer.start();
        try {
            controller.startConfiguredGame(config);
        } finally {
            timer.stop();
        }
    }

    private static void dismissOne(GameFrame frame, java.util.function.Consumer<JDialog> finish, Runnable action) {
        dismiss(1, frame, finish, action);
    }

    private static void dismiss(int expected, GameFrame frame, java.util.function.Consumer<JDialog> finish,
                                Runnable action) {
        int[] handled = {0};
        var timer = new Timer(15, event -> {
            for (var window : frame.getOwnedWindows()) {
                if (window instanceof JDialog dialog && dialog.isShowing()) {
                    handled[0]++;
                    finish.accept(dialog);
                }
            }
        });
        timer.start();
        try {
            action.run();
        } finally {
            timer.stop();
        }
        assertEquals(expected, handled[0]);
    }

    private static Random draws(boolean stagedOpponent) {
        var prefix = stagedOpponent ? new int[]{0, 1, 10, 5, 5, 1} : new int[]{5, 5, 1};
        return new Random(14) {
            int next;
            @Override public int nextInt(int bound) {
                return next < prefix.length ? prefix[next++] : super.nextInt(bound);
            }
        };
    }

    private static JButton button(Component component, Predicate<JButton> predicate) {
        if (component instanceof JButton button && predicate.test(button)) return button;
        if (component instanceof Container container) {
            for (var child : container.getComponents()) {
                var found = button(child, predicate);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static Object read(Object instance, String name) {
        try {
            var field = instance.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(instance);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static List<Integer> positions(GameSession game) {
        return game.players().stream().flatMap(player -> player.pieces().stream()).map(Piece::pathIndex).toList();
    }

    private static Map<String, String> savedFiles(Path directory) throws Exception {
        var bytes = new TreeMap<String, String>();
        try (var paths = Files.walk(directory)) {
            for (Path file : paths.filter(Files::isRegularFile).toList()) {
                bytes.put(directory.relativize(file).toString(), Base64.getEncoder().encodeToString(Files.readAllBytes(file)));
            }
        }
        return bytes;
    }
}
