package model;

import controller.GameController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import view.GameFrame;
import view.Messages;
import view.Theme;
import view.SetupDialog;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JSlider;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class FourPlayerDesktopCompletionTest {
    @Test
    void terminalPlayAgainOpensSetupAndStartsWithFreshGameplayState(@TempDir Path directory) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires the Swing Play Again dialog");
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            setLanguage(false);
            var frame = new GameFrame();
            try {
                var engine = new GameEngine(new BoardRepository());
                var history = new HistoryRepository(directory.resolve("history.csv"));
                var controller = new GameController(frame, engine, history, new Random() {
                    int draw;
                    @Override public int nextInt(int bound) { return draw++ % bound; }
                });
                var old = engine.start(Difficulty.EASY, List.of("Old Red", "Old Blue"), 0, List.of(RED, BLUE));
                var winner = old.current().pieces();
                int finish = old.board().path(RED).size() - 1;
                winner.subList(0, 3).forEach(piece -> piece.place(old.board(), finish));
                winner.get(3).place(old.board(), finish - 1);
                install(controller, "session", old);
                install(controller, "recorder", new ReplayRecorder(old, Map.of()));
                frame.observeSession(old, () -> false);
                frame.setVisible(true);
                frame.showGame();
                frame.render(old);
                controller.roll();
                assertTrue(old.legalPieceIds().contains(winner.get(3).id()));
                // Stage leftover rolling state after the final roll to test clean replacement.
                old.pendingExtraRolls(1);
                old.scheduleUltraBoost();
                old.surpriseRollInProgress(true);

                boolean[] clicked = {false};
                long deadline = System.nanoTime() + 30_000_000_000L;
                var dialogs = new Timer(20, event -> {
                    for (var window : frame.getOwnedWindows()) {
                        if (!(window instanceof JDialog dialog) || !dialog.isShowing()) continue;
                        if (System.nanoTime() >= deadline) {
                            dialog.dispose();
                            continue;
                        }
                        for (var button : components(dialog, JButton.class)) {
                            if (!button.isEnabled()) continue;
                            String text = button.getText();
                            if (text == null) continue;
                            if (text.contains("PLAY AGAIN")) {
                                clicked[0] = true;
                                button.doClick(0);
                                break;
                            }
                            if (text.startsWith("START GAME")) {
                                button.doClick(0);
                                break;
                            }
                        }
                        // The first-player dialog has no roll button: a human rolls with Enter (or by clicking the die).
                        var rollDie = dialog.getRootPane().getActionMap().get("rollDie");
                        if (rollDie != null) rollDie.actionPerformed(new java.awt.event.ActionEvent(dialog, 0, "ENTER"));
                    }
                });
                dialogs.start();
                try {
                    controller.selectPiece(winner.get(3).id());
                    assertTrue(clicked[0], "Use the actual terminal Play Again button");
                    assertEquals("SETUP", read(frame, "currentScreen"));
                    assertEquals(GameSession.Phase.FINISHED, old.phase());
                    assertEquals(List.of(RED, BLUE), old.ranking());
                    controller.startConfiguredGame(new SetupDialog.Config(Difficulty.EASY,
                            List.of("New Red", "New Blue"), List.of(RED, BLUE),
                            List.of(AiLevel.HUMAN, AiLevel.HUMAN)));
                } finally {
                    dialogs.stop();
                }
                var fresh = (GameSession) read(controller, "session");
                assertNotNull(fresh);
                assertNotSame(old, fresh);
                assertNotSame(old.board(), fresh.board());
                assertEquals("GAME", read(frame, "currentScreen"));
                assertEquals(GameSession.Phase.ROLL, fresh.phase());
                assertEquals(1, fresh.turn());
                assertEquals(2, fresh.players().size());
                assertEquals("New Red", fresh.findPlayer(RED).name());
                assertEquals("New Blue", fresh.findPlayer(BLUE).name());
                assertTrue(fresh.players().stream().flatMap(player -> player.pieces().stream())
                        .allMatch(piece -> piece.state() == Piece.State.CASTLE && piece.pathIndex() == -1));
                assertTrue(fresh.legalPieceIds().isEmpty());
                assertTrue(fresh.ranking().isEmpty());
                assertTrue(fresh.pendingOpponentBackwardSelection().isEmpty());
                assertEquals(0, fresh.temporaryEffectDepth());
                assertEquals(0, fresh.pendingExtraRolls());
                assertEquals(0, fresh.consecutiveSixes());
                assertFalse(fresh.isUltraNextRoll());
                assertFalse(fresh.isSurpriseRollInProgress());
                assertNull(fresh.dice());
                assertEquals(GameSession.Phase.FINISHED, old.phase());
                assertEquals(1, history.readEntries().size());
                assertTrue(new ReplayRepository(history).load(history.readEntries().get(0)).isPresent());
            } catch (Exception ex) {
                throw new AssertionError(ex);
            } finally {
                frame.dispose();
                setLanguage(false);
            }
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void finishesFourPlayerMatchAndReloadsItsLocalizedRankingAndReplay(boolean hebrew, @TempDir Path directory)
            throws Exception {
        exercise(directory, hebrew, false);
    }

    static void exercise(Path directory, boolean hebrew, boolean requireSummaryMetadata) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires Swing rankings and Replay");
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            setLanguage(hebrew);
            var frame = new GameFrame();
            try {
                var names = List.of("Alpha", "Beta", "Gamma", "Delta");
                var order = List.of(RED, GREEN, YELLOW, BLUE);
                var engine = new GameEngine(new BoardRepository());
                var history = new HistoryRepository(directory.resolve("history.csv"));
                var controller = new GameController(frame, engine, history, new Random() {
                    @Override public int nextInt(int bound) { return 0; }
                });
                var game = engine.start(Difficulty.EASY, names, 0, order);
                // Stage three contenders near home. The actual rolls, exact moves, ranking,
                // dialog, history save and Replay open still go through production entry points.
                for (var color : order.subList(0, 3)) {
                    var pieces = game.findPlayer(color).pieces();
                    int last = game.board().path(color).size() - 1;
                    pieces.subList(0, 3).forEach(p -> p.place(game.board(), last));
                    pieces.get(3).place(game.board(), last - 1);
                }
                install(controller, "session", game);
                install(controller, "recorder", new ReplayRecorder(game, Map.of()));
                frame.observeSession(game, () -> false);
                frame.setVisible(true);
                frame.showGame();
                frame.render(game);

                for (int i = 0; i < 2; i++) {
                    assertEquals(order.get(i), game.current().color());
                    controller.roll();
                    controller.selectPiece(game.current().pieces().get(3).id());
                    assertEquals(order.subList(0, i + 1), game.ranking());
                }
                var titles = new ArrayList<String>();
                var labels = new ArrayList<String>();
                var close = new Timer(15, event -> {
                    for (var window : frame.getOwnedWindows()) {
                        if (window instanceof JDialog dialog && dialog.isShowing()) {
                            titles.add(dialog.getTitle());
                            components(dialog, JLabel.class).forEach(label -> labels.add(label.getText()));
                            dialog.dispose();
                        }
                    }
                });
                close.start();
                try {
                    assertEquals(YELLOW, game.current().color());
                    controller.roll();
                    controller.selectPiece(game.current().pieces().get(3).id());
                } finally {
                    close.stop();
                }
                assertEquals(GameSession.Phase.FINISHED, game.phase());
                assertEquals(order, game.ranking());
                assertEquals(List.of(hebrew ? "צ׳יטה לודו • דירוג סופי" : "CHEETAH LUDO  •  FINAL RANKINGS"), titles);
                assertTrue(labels.contains(hebrew ? "★ המשחק הסתיים! ★" : "★  GAME COMPLETED!  ★"));
                assertTrue(labels.contains(hebrew ? "דירוג סופי" : "FINAL RANKINGS"));
                int previous = -1;
                for (int i = 0; i < names.size(); i++) {
                    String rank = Messages.get("#" + (i + 1) + "     " + names.get(i) + "   •   "
                            + order.get(i).label().toUpperCase(java.util.Locale.ROOT) + (i == 0 ? "   ★ WINNER" : i == names.size() - 1 ? "   ✖ LOSER" : ""));
                    int index = labels.indexOf(rank);
                    assertTrue(index > previous, "Localized rank is missing or out of order: " + rank);
                    previous = index;
                }
                var entries = history.readEntries();
                assertEquals(1, entries.size());
                var saved = entries.get(0);
                assertEquals(4, saved.players());
                assertEquals("EASY", saved.difficulty());
                assertEquals("Alpha", saved.winner());
                assertEquals("Alpha > Beta > Gamma > Delta", saved.ranking());
                assertTrue(saved.seconds() >= 0);
                var replay = new ReplayRepository(history).load(saved).orElseThrow();
                assertEquals(order, replay.project(replay.frames().size() - 1).ranking());
                assertTrue(replay.project(0).ranking().isEmpty());
                assertEquals(3, replay.frames().stream().filter(f -> f.kind() == Replay.Kind.MOVE).count());

                controller.history();
                var watch = components(frame, JButton.class).stream()
                        .filter(b -> b.isShowing() && Messages.get("WATCH REPLAY").equals(b.getText()))
                        .findFirst().orElseThrow();
                assertTrue(watch.isEnabled());
                watch.doClick(0);
                var wait = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
                long deadline = System.nanoTime() + 30_000_000_000L;
                var poll = new Timer(20, event -> {
                    if ("REPLAY".equals(read(frame, "currentScreen")) || System.nanoTime() >= deadline) wait.exit();
                });
                poll.start();
                try { wait.enter(); } finally { poll.stop(); }
                assertEquals("REPLAY", read(frame, "currentScreen"));
                var replayPage = (Container) read(frame, "replayPage");
                var timeline = components(replayPage, JSlider.class).get(0);
                timeline.setValue(timeline.getMaximum());
                assertEquals(order, ((GameSession) read(replayPage, "projection")).ranking());
                assertEquals(entries, history.readEntries());
                if (requireSummaryMetadata) {
                    assertAll(
                            () -> assertTrue(labels.stream().anyMatch(t -> t.contains("Easy") || t.contains("EASY")),
                                    "The final ranking screen must display the match difficulty"),
                            () -> assertTrue(labels.stream().anyMatch(t -> t.matches(".*\\d{2}:\\d{2}:\\d{2}.*")),
                                    "The final ranking screen must display total duration"));
                }
            } catch (Exception ex) {
                throw new AssertionError(ex);
            } finally {
                frame.dispose();
                setLanguage(false);
            }
        });
    }

    private static void setLanguage(boolean hebrew) {
        try {
            var method = Messages.class.getDeclaredMethod("apply", boolean.class);
            method.setAccessible(true);
            method.invoke(null, hebrew);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void install(Object object, String name, Object value) throws ReflectiveOperationException {
        var field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(object, value);
    }

    private static Object read(Object object, String name) {
        try {
            var field = object.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(object);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static <T extends Component> List<T> components(Component node, Class<T> type) {
        var found = new ArrayList<T>();
        if (type.isInstance(node)) found.add(type.cast(node));
        if (node instanceof Container container) {
            for (var child : container.getComponents()) found.addAll(components(child, type));
        }
        return found;
    }
}
