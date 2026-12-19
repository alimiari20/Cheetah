package model;

import controller.GameController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import view.*;

import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.event.MouseEvent;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

import static model.TerminalEffectRegressionTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class CompletionDialogRegressionTest {
    @TempDir Path directory;
    private final GameEngine engine = new GameEngine(new BoardRepository());

    private interface Exercise { void run(GameFrame frame) throws Exception; }

    private static Object field(Object target, String name, Object... value) throws Exception {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        if (value.length > 0) field.set(target, value[0]);
        return field.get(target);
    }

    private static void invoke(GameController controller, String method) throws Exception {
        var action = GameController.class.getDeclaredMethod(method);
        action.setAccessible(true);
        action.invoke(controller);
    }

    private static void desktop(boolean hebrew, Exercise exercise) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires Swing desktop");
        SwingUtilities.invokeAndWait(() -> {
            try {
                Theme.install();
                var current = Messages.class.getDeclaredMethod("isHebrew");
                var apply = Messages.class.getDeclaredMethod("apply", boolean.class);
                current.setAccessible(true);
                apply.setAccessible(true);
                var old = current.invoke(null);
                try {
                    apply.invoke(null, hebrew);
                    var frame = new GameFrame();
                    try {
                        frame.showGame();
                        frame.setVisible(true);
                        exercise.run(frame);
                    } finally {
                        frame.stopObservingSession();
                        frame.dispose();
                    }
                } finally {
                    apply.invoke(null, old);
                }
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    private static <T> List<T> components(Component root, Class<T> type) {
        var result = new ArrayList<T>();
        if (type.isInstance(root)) result.add(type.cast(root));
        if (root instanceof Container c) {
            for (var child : c.getComponents()) result.addAll(components(child, type));
        }
        return result;
    }

    enum Save { SUCCESS, RETRY, NO, CLOSE }

    // Swing's modal event loop dispatches the timer while postMatchCheck is still executing.
    private static class DialogsSeen implements AutoCloseable {
        final List<List<String>> results = new ArrayList<>();
        final javax.swing.Timer timer;
        int retryPrompts;
        Throwable failure;
        boolean reentered;

        DialogsSeen(GameFrame frame, GameController controller, Save mode) {
            timer = new javax.swing.Timer(40, event -> {
                for (var window : frame.getOwnedWindows()) {
                    if (!(window instanceof JDialog dialog) || !dialog.isShowing()) continue;
                    try {
                        var labels = components(dialog, JLabel.class).stream()
                                .map(JLabel::getText).filter(Objects::nonNull).toList();
                        boolean retry = dialog.getTitle().contains("Retry saving history");
                        if (retry) retryPrompts++;
                        else results.add(labels);
                        if (!reentered) {
                            reentered = true;
                            invoke(controller, "postMatchCheck");
                        }
                        if (retry && retryPrompts == 1 && (mode == Save.RETRY || mode == Save.NO)) {
                            String choice = mode == Save.RETRY ? "Yes" : "No";
                            components(dialog, JButton.class).stream()
                                    .filter(b -> choice.equalsIgnoreCase(b.getText()))
                                    .findFirst().orElseThrow().doClick(0);
                        }
                    } catch (Throwable problem) {
                        failure = problem;
                    } finally {
                        dialog.dispose();
                    }
                }
            });
            // A broken guard must result in a failed test, not a blocked nested dialog.
            timer.setCoalesce(false);
            timer.start();
        }

        @Override public void close() {
            timer.stop();
            if (failure != null) throw new AssertionError(failure);
        }
    }

    static Stream<Arguments> combinations() {
        return Arrays.stream(Difficulty.values()).flatMap(d ->
                Stream.of(2, 3, 4).flatMap(n -> Stream.of(false, true).map(he -> Arguments.of(d, n, he))));
    }

    @ParameterizedTest
    @MethodSource("combinations")
    void savedResultsAgreeAcrossLayers(Difficulty d, int count, boolean hebrew) throws Exception {
        desktop(hebrew, frame -> complete(frame, d, count, Save.SUCCESS));
    }

    @Test void failedSaveIsNotRecorded() throws Exception {
        desktop(false, frame -> complete(frame, Difficulty.EASY, 2, Save.CLOSE));
    }

    @ParameterizedTest
    @EnumSource(value = Save.class, names = {"NO", "RETRY"})
    void retryDecisionIsHonored(Save choice) throws Exception {
        desktop(false, frame -> complete(frame, Difficulty.EASY, 2, choice));
    }

    private void complete(GameFrame frame, Difficulty level, int count, Save mode) throws Exception {
        var file = directory.resolve("history.csv");
        int[] attempts = {0};
        var history = new HistoryRepository(file, (from, to) -> {
            if (++attempts[0] == 1 && mode != Save.SUCCESS) throw new java.io.IOException("injected failure");
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        });
        var controller = new GameController(frame, engine, history, new Random(1));
        var game = match(engine, level, count, 111);
        field(controller, "session", game);
        for (var player : game.players()) stage(game, player, 1);
        var recorder = new ReplayRecorder(game, Map.of());
        field(controller, "recorder", recorder);
        frame.render(game, false);
        var start = game.started();
        game.pauseClock(start.plusSeconds(10));
        game.resumeClock(start.plusSeconds(35));
        for (int i = 1; i < count; i++) {
            var piece = game.current().pieces().get(3);
            engine.roll(game, dice(1, 2));
            recorder.record(Replay.Kind.ROLL);
            engine.move(game, piece.id());
            recorder.record(Replay.Kind.MOVE);
            engine.completeMove(game);
        }
        // Pin the wall time relative to the frozen end, independent of machine speed.
        field(game, "started", game.finished().minusSeconds(3750));
        var order = List.of(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE)
                .subList(0, count);
        assertEquals(order, game.ranking());
        var before = state(game);
        try (var seen = new DialogsSeen(frame, controller, mode)) {
            invoke(controller, "postMatchCheck");
            invoke(controller, "postMatchCheck");
            assertTrue(seen.reentered);
            assertEquals(mode == Save.SUCCESS ? 0 : 1, seen.retryPrompts);
            assertEquals(1, seen.results.size());
            var labels = seen.results.get(0);
            assertTrue(labels.contains(Messages.get("Difficulty: " + level.label() + "   •   Game time: 1:02:05")), labels::toString);
            int previous = -1;
            for (int i = 0; i < count; i++) {
                var color = order.get(i);
                String rank = Messages.get("#" + (i + 1) + "     " + color.label() + "   •   "
                        + color.label().toUpperCase(Locale.ROOT) + (i == 0 ? "   ★ WINNER" : i == count - 1 ? "   ✖ LOSER" : ""));
                int index = labels.indexOf(rank);
                assertTrue(index > previous, rank);
                previous = index;
            }
        }
        assertEquals(before, state(game));
        assertEquals(mode == Save.RETRY ? 2 : 1, attempts[0]);
        boolean saved = mode == Save.SUCCESS || mode == Save.RETRY;
        assertEquals(saved, field(controller, "matchSaved"));
        if (!saved) {
            assertFalse(Files.exists(file));
            assertFalse(Files.exists(history.replayDirectory()));
            return;
        }
        var rows = Files.readAllLines(file);
        assertEquals(2, rows.size());
        assertEquals(HistoryRepository.HEADER, rows.get(0));
        var entry = history.readEntries().get(0);
        assertEquals(3725, entry.seconds());
        assertEquals(count, entry.players());
        assertEquals(level.name(), entry.difficulty());
        assertEquals(String.join(" > ", order.stream().map(PlayerColor::label).toList()), entry.ranking());
        try (var paths = Files.list(history.replayDirectory())) {
            assertEquals(1, paths.filter(p -> p.toString().endsWith(".replay.gz")).count());
        }
        var replay = new ReplayRepository(history).load(entry).orElseThrow();
        var last = replay.project(replay.frames().size() - 1);
        assertEquals(order, last.ranking());
        assertEquals(level, last.difficulty());
        assertEquals(GameSession.Phase.FINISHED, last.phase());
        for (var player : game.players()) for (var piece : player.pieces()) {
            assertEquals(piece.pathIndex(), last.findPiece(piece.id()).pathIndex());
        }
    }

    @Test void sameControllerDisplaysBothMatches() throws Exception {
        desktop(false, frame -> {
            var history = new HistoryRepository(directory.resolve("history.csv"));
            var controller = new GameController(frame, engine, history, new Random(18));
            var start = GameController.class.getDeclaredMethod("startSession", SetupDialog.Config.class,
                    int.class, List.class);
            start.setAccessible(true);
            try (var seen = new DialogsSeen(frame, controller, Save.SUCCESS)) {
                for (int round = 0; round < 2; round++) {
                    var level = round == 0 ? Difficulty.EASY : Difficulty.HARD;
                    var name = round == 0 ? "Alpha" : "Beta";
                    var config = new SetupDialog.Config(level, List.of(name, "Last"),
                            List.of(PlayerColor.RED, PlayerColor.GREEN));
                    start.invoke(controller, config, 0, List.of());
                    var game = (GameSession) field(controller, "session");
                    assertTrue(game.ranking().isEmpty());
                    assertFalse((boolean) field(controller, "matchSaved"));
                    var piece = stage(game, game.current(), 1);
                    engine.roll(game, dice(1, 2));
                    frame.showGame();
                    frame.render(game, false);
                    controller.selectPiece(piece.id());
                    invoke(controller, "postMatchCheck");
                    assertEquals(round + 1, seen.results.size());
                    assertTrue(seen.results.get(round).stream().anyMatch(l -> l.contains(name)));
                    assertEquals(round + 1, history.readEntries().size());
                }
            }
            for (var entry : history.readEntries()) assertTrue(new ReplayRepository(history).load(entry).isPresent());
        });
    }

    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"MEDIUM", "HARD"})
    @SuppressWarnings("unchecked")
    void callbacksCannotReopenNestedFinish(Difficulty d) throws Exception {
        desktop(false, frame -> {
            var controller = new GameController(frame, engine,
                    new HistoryRepository(directory.resolve("history.csv")), new Random(0));
            var game = nestedFinish(engine, d, 2, true, true);
            field(controller, "session", game);
            frame.render(game, false);
            var before = state(game);
            controller.timeOut();
            var roles = (Map<PlayerColor,AiLevel>) field(controller, "playerControls");
            roles.put(game.current().color(), AiLevel.HARD);
            invoke(controller, "runAiTurn");
            assertEquals(before, state(game));
        });
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void overshootClickDoesNotConsumeLegalSelection(Difficulty level) throws Exception {
        desktop(false, frame -> {
            var controller = new GameController(frame, engine,
                    new HistoryRepository(directory.resolve("history.csv")), new Random(0));
            var game = match(engine, level, 2, 19);
            var legal = stage(game, game.current(), 3);
            int end = game.board().path(PlayerColor.RED).size() - 1;
            game.findPiece("red-2").place(game.board(), end - 1);
            engine.roll(game, dice(2, 2));
            field(controller, "session", game);
            field(controller, "recorder", new ReplayRecorder(game, Map.of()));
            frame.render(game, false);
            frame.validate();
            var board = (BoardPanel) field(frame, "boardPanel");
            board.paintImmediately(0, 0, board.getWidth(), board.getHeight());
            var hits = (List<?>) field(board, "hitTargets");
            for (var hit : hits) assertNotEquals("red-0", field(hit, "id"));
            assertEquals(Set.of("red-3"), Set.copyOf(game.legalPieceIds()));
            assertEquals(GameSession.Phase.SELECT_PIECE, game.phase());
            var movement = (JLabel) field(frame, "movementValue");
            var roll = (JButton) field(frame, "rollButton");
            assertTrue(frame.isGameVisible());
            assertEquals("2 HOME", movement.getText());
            assertFalse(roll.isEnabled());
            var before = state(game);
            click(board, hits, "red-2");
            assertEquals(before, state(game));
            assertEquals("2 HOME", movement.getText());
            assertFalse(roll.isEnabled());
            click(board, hits, legal.id());
            assertEquals(end - 1, legal.pathIndex());
            assertEquals(Piece.State.HOME, legal.state());
            assertEquals(end - 1, game.findPiece("red-2").pathIndex());
            assertEquals(end, game.findPiece("red-0").pathIndex());
            assertEquals(end, game.findPiece("red-1").pathIndex());
            assertEquals(4, game.findPlayer(PlayerColor.GREEN).castleCount());
            assertNextHumanTurn(frame, game);
        });
    }

    private static void assertNextHumanTurn(GameFrame frame, GameSession game) throws Exception {
        assertEquals(PlayerColor.GREEN, game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertTrue(game.legalPieceIds().isEmpty());
        assertEquals(0, game.pendingExtraRolls());
        assertFalse(game.isUltraNextRoll());
        assertFalse(game.hasSkippedTurn(PlayerColor.RED));
        assertFalse(game.hasSkippedTurn(PlayerColor.GREEN));
        assertNull(game.finished());
        assertTrue(game.ranking().isEmpty());
        assertTrue(frame.isGameVisible());
        assertTrue(((JButton) field(frame, "rollButton")).isEnabled());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void displayedPartialMoveStopsBeforeOpponentStack(Difficulty level) throws Exception {
        desktop(false, frame -> {
            var controller = new GameController(frame, engine,
                    new HistoryRepository(directory.resolve("block.csv")), new Random(0));
            var game = match(engine, level, 2, 0);
            var b = game.board();
            var red = b.path(PlayerColor.RED);
            var green = b.path(PlayerColor.GREEN);
            int at = 4;
            while (!green.contains(red.get(at)) ||
                    Set.of("question", "surprise").contains(b.cell(red.get(at - 1)).symbol())) at++;
            var mover = game.findPiece("red-0");
            mover.place(b, at - 2);
            int block = green.indexOf(red.get(at));
            for (int i = 0; i < 2 + level.ordinal(); i++) game.findPiece("green-" + i).place(b, block);
            engine.roll(game, level == Difficulty.EASY ? dice(4) : dice(2, 3));
            field(controller, "session", game);
            field(controller, "recorder", new ReplayRecorder(game, Map.of()));
            frame.render(game, false);
            frame.validate();
            var board = (BoardPanel) field(frame, "boardPanel");
            board.paintImmediately(0, 0, board.getWidth(), board.getHeight());
            var hits = (List<?>) field(board, "hitTargets");
            assertEquals(Set.of("red-0"), Set.copyOf(game.legalPieceIds()));
            assertEquals("1 TRACK", ((JLabel) field(frame, "movementValue")).getText());
            click(board, hits, "red-0");
            assertEquals(at - 1, mover.pathIndex());
            for (int i = 0; i < 2 + level.ordinal(); i++) {
                assertEquals(block, game.findPiece("green-" + i).pathIndex());
            }
            assertNextHumanTurn(frame, game);
        });
    }

    // Phase 2.9 (Raghad Kabiya): hover, cursor, landing square, blocked-piece explanation and
    // click result for own-color and opponent blocks of two and three pieces, with and without
    // an alternative piece that has a full move (full-movement priority).
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void hoverAndClickAgreeWithBlockRulesForOwnAndOpponentStacks(Difficulty level) throws Exception {
        for (int count : List.of(2, 3)) {
            for (var kind : List.of("own", "opponent-with-full-alternative", "opponent-only-partial")) {
                desktop(false, frame -> {
                    var controller = new GameController(frame, engine,
                            new HistoryRepository(directory.resolve("hover.csv")), new Random(0));
                    var game = match(engine, level, 2, 0);
                    var b = game.board();
                    var red = b.path(PlayerColor.RED);
                    var green = b.path(PlayerColor.GREEN);
                    boolean own = kind.equals("own");
                    boolean alternative = kind.equals("opponent-with-full-alternative");
                    int at = 8;
                    while (!green.contains(red.get(at))
                            || Set.of("question", "surprise").contains(b.cell(red.get(at + 2)).symbol())
                            || Set.of("question", "surprise").contains(b.cell(red.get(at - 1)).symbol())) at++;
                    var mover = game.findPiece("red-0");
                    mover.place(b, at - 2);
                    for (int i = 0; i < count; i++) {
                        game.findPiece(own ? "red-" + (i + 1) : "green-" + i)
                                .place(b, own ? at : green.indexOf(red.get(at)));
                    }
                    if (alternative) game.findPiece("red-1").place(b, at + 1);
                    engine.roll(game, level == Difficulty.EASY ? dice(4) : dice(4, 2));
                    field(controller, "session", game);
                    field(controller, "recorder", new ReplayRecorder(game, Map.of()));
                    frame.render(game, false);
                    frame.validate();
                    var board = (BoardPanel) field(frame, "boardPanel");
                    board.paintImmediately(0, 0, board.getWidth(), board.getHeight());
                    var hits = (List<?>) field(board, "hitTargets");
                    String context = level + " " + kind + " stack=" + count;

                    boolean legal = !alternative;
                    var expectedLegal = new HashSet<String>();
                    if (own) for (int i = 0; i <= count; i++) expectedLegal.add("red-" + i);
                    else expectedLegal.add(alternative ? "red-1" : "red-0");
                    assertEquals(expectedLegal, Set.copyOf(game.legalPieceIds()), context);
                    assertEquals(own || alternative ? "4 TRACK" : "1 TRACK",
                            ((JLabel) field(frame, "movementValue")).getText(), context);

                    var before = state(game);
                    hover(board, hits, "red-0");
                    assertEquals(legal ? "red-0" : null, field(board, "hoverPieceId"), context);
                    assertEquals(legal ? java.awt.Cursor.HAND_CURSOR : java.awt.Cursor.DEFAULT_CURSOR,
                            board.getCursor().getType(), context);
                    var landing = BoardPanel.class.getDeclaredMethod("landingSquare", String.class);
                    landing.setAccessible(true);
                    if (legal) assertEquals(red.get(own ? at + 2 : at - 1), landing.invoke(board, "red-0"), context);
                    else assertEquals("red-0", field(frame, "blockedPieceId"), context);
                    assertEquals(before, state(game), context + ": hovering must not change the match");

                    board.dispatchEvent(new MouseEvent(board, MouseEvent.MOUSE_EXITED, 2, 0, -1, -1, 0, false));
                    assertNull(field(board, "hoverPieceId"), context);

                    click(board, hits, "red-0");
                    if (legal) assertEquals(own ? at + 2 : at - 1, mover.pathIndex(), context);
                    else assertEquals(before, state(game), context + ": a blocked piece must not move");
                });
            }
        }
    }

    // Phase 2.9 (Raghad Kabiya): Opponent Backward selection on the displayed board, backward
    // movement through an own-color stack and stopping before an opponent stack. The Easy board
    // has no surprise squares, so the effect cannot occur there.
    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"MEDIUM", "HARD"})
    void opponentBackwardSelectionHonoursBlocksOnTheDisplayedBoard(Difficulty level) throws Exception {
        for (int count : List.of(2, 3)) {
            for (boolean own : List.of(true, false)) {
                desktop(false, frame -> {
                    var controller = new GameController(frame, engine,
                            new HistoryRepository(directory.resolve("backward.csv")), new Random(0));
                    var game = match(engine, level, 2, 0);
                    var b = game.board();
                    var red = b.path(PlayerColor.RED);
                    var green = b.path(PlayerColor.GREEN);
                    int at = 9;
                    while (!red.contains(green.get(at))
                            || Set.of("question", "surprise").contains(b.cell(green.get(at - 1)).symbol())
                            || Set.of("question", "surprise").contains(b.cell(green.get(at + 1)).symbol())) at++;
                    int surprise = java.util.stream.IntStream.range(2, red.size())
                            .filter(j -> "surprise".equals(b.cell(red.get(j)).symbol())).findFirst().orElseThrow();
                    game.findPiece("red-0").place(b, surprise - 1);
                    engine.roll(game, dice(1, 2));
                    engine.move(game, "red-0");
                    var victim = game.findPiece("green-0");
                    victim.place(b, at + 2);
                    for (int i = 1; i <= count; i++) {
                        game.findPiece((own ? "green-" : "red-") + i)
                                .place(b, own ? at : red.indexOf(green.get(at)));
                    }
                    var targets = engine.beginOpponentBackward(game, "red-0", dice(6)).targets();
                    field(controller, "session", game);
                    field(controller, "recorder", new ReplayRecorder(game, Map.of()));
                    frame.render(game, false);
                    frame.setOpponentSelectionIds(targets);
                    frame.validate();
                    var board = (BoardPanel) field(frame, "boardPanel");
                    board.paintImmediately(0, 0, board.getWidth(), board.getHeight());
                    var hits = (List<?>) field(board, "hitTargets");
                    String context = level + (own ? " own" : " opponent") + " stack=" + count;

                    var expected = new HashSet<String>();
                    expected.add("green-0");
                    if (own) for (int i = 1; i <= count; i++) expected.add("green-" + i);
                    assertEquals(expected, Set.copyOf(targets), context);

                    var before = state(game);
                    click(board, hits, "red-0");
                    assertEquals(before, state(game), context + ": own piece is not a legal target");

                    hover(board, hits, "green-0");
                    assertEquals(java.awt.Cursor.HAND_CURSOR, board.getCursor().getType(), context);
                    assertNull(field(board, "hoverPieceId"), context);

                    int[] shown = {0};
                    var closer = new javax.swing.Timer(80, x -> {
                        for (var w : java.awt.Window.getWindows()) {
                            if (w instanceof JDialog d && d.isShowing()) { shown[0]++; d.dispose(); }
                        }
                    });
                    closer.start();
                    try { click(board, hits, "green-0"); } finally { closer.stop(); }
                    assertEquals(1, shown[0], context + ": exactly one confirmation dialog");
                    assertEquals(own ? at - 1 : at + 1, victim.pathIndex(), context);
                    assertTrue(game.pendingOpponentBackwardSelection().isEmpty(), context);
                });
            }
        }
    }

    private static void hover(BoardPanel board, List<?> hits, String id) throws Exception {
        for (var hit : hits) {
            if (!id.equals(field(hit, "id"))) continue;
            board.dispatchEvent(new MouseEvent(board, MouseEvent.MOUSE_MOVED, 1, 0,
                    ((Double) field(hit, "x")).intValue(), ((Double) field(hit, "y")).intValue(), 0, false));
            return;
        }
        fail("Missing hit target " + id);
    }

    private static void click(BoardPanel board, List<?> hits, String id) throws Exception {
        for (var hit : hits) {
            if (!id.equals(field(hit, "id"))) continue;
            board.dispatchEvent(new MouseEvent(board, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(),
                    0, ((Double)field(hit, "x")).intValue(), ((Double)field(hit, "y")).intValue(), 1, false));
            return;
        }
        fail("Missing hit target " + id);
    }
}
