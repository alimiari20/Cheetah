package model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.HashMap;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static model.PlayerColor.BLUE;
import static model.PlayerColor.RED;
import static org.junit.jupiter.api.Assertions.*;

class QuestionDoubleBlockRegressionTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());
    private static final Question HARD = new Question("forced", Difficulty.HARD, "", "Hard question?",
            List.of("A", "B", "C", "D"), 0, "");
    private static final Question EASY = new Question("follow-up", Difficulty.EASY, "", "Follow-up?",
            List.of("A", "B", "C", "D"), 0, "");

    enum Collision {
        OPPOSING_ADJACENT(1, 0), OPPOSING_PASSED(2, 1), OPPOSING_LANDING(3, 2),
        PARTIAL_CAPTURE(2, 1), PARTIAL_PROTECTED(2, 1),
        FRIENDLY_PASSED(2, 3), FRIENDLY_LANDING(3, 3),
        PARTIAL_TO_QUESTION(2, 1), PARTIAL_TO_SURPRISE(2, 1);

        final int blockAt;
        final int displacement;
        Collision(int blockAt, int displacement) {
            this.blockAt = blockAt;
            this.displacement = displacement;
        }
    }

    static Stream<org.junit.jupiter.params.provider.Arguments> cases() {
        return Stream.of(Difficulty.values()).flatMap(board ->
                IntStream.of(1, -1).boxed().flatMap(direction ->
                        Stream.of(Collision.values()).map(collision ->
                                org.junit.jupiter.params.provider.Arguments.of(board, direction, collision))));
    }

    @ParameterizedTest(name = "{0} direction={1} {2}")
    @MethodSource("cases")
    void questionMovementRespectsBlocksAndPreservesTheEarnedRoll(
            Difficulty difficulty, int direction, Collision collision) {
        var board = new BoardRepository().load(difficulty);
        var route = board.path(RED);
        var opposingRoute = board.path(BLUE);
        boolean friendly = collision == Collision.FRIENDLY_PASSED || collision == Collision.FRIENDLY_LANDING;
        boolean victimPresent = collision == Collision.PARTIAL_CAPTURE || collision == Collision.PARTIAL_PROTECTED;
        int origin = IntStream.range(9, route.size() - 12)
                .filter(i -> friendly || opposingRoute.contains(route.get(i + direction * collision.blockAt)))
                .filter(i -> !victimPresent || (opposingRoute.contains(route.get(i + direction))
                        && !board.isSafe(route.get(i + direction))))
                .findFirst().orElseThrow();
        int expected = origin + direction * collision.displacement;
        var cells = new HashMap<String, Board.Cell>();
        for (var cell : board.cells()) {
            cells.put(cell.id(), switch (cell.symbol()) {
                case "question", "surprise" -> symbol(cell, "-", "-");
                default -> cell;
            });
        }
        cells.put(route.get(origin), symbol(cells.get(route.get(origin)), "question", "red"));
        switch (collision) {
            case PARTIAL_PROTECTED -> cells.put(route.get(expected), symbol(cells.get(route.get(expected)), "star", "-"));
            case PARTIAL_TO_QUESTION -> cells.put(route.get(expected), symbol(cells.get(route.get(expected)), "question", "green"));
            case PARTIAL_TO_SURPRISE -> cells.put(route.get(expected), symbol(cells.get(route.get(expected)), "surprise", "-"));
            default -> { }
        }

        var game = new GameSession(board.withCells(cells), List.of(new Player("Red", RED), new Player("Blue", BLUE)));
        var mover = game.findPiece("red-0");
        mover.place(game.board(), origin - 6);
        // Stage the block after the genuine arrival. On a backward reward the same
        // path segment would otherwise prevent the initial six from reaching the question.
        engine.roll(game, dice(6));
        assertEquals(route.get(origin), engine.move(game, mover.id()).squareId());
        var owner = friendly ? RED : BLUE;
        String blockedSquare = route.get(origin + direction * collision.blockAt);
        int blockIndex = game.board().path(owner).indexOf(blockedSquare);
        var stack = game.findPlayer(owner).pieces().subList(1, 3);
        stack.forEach(piece -> piece.place(game.board(), blockIndex));
        var victim = game.findPiece("blue-0");
        if (victimPresent) victim.place(game.board(), opposingRoute.indexOf(route.get(expected)));

        var before = CaptureMove.observe(game, mover.id());
        var token = engine.beginQuestion(game, mover.id(), HARD);
        game.submitAnswer(token, direction == 1 ? 0 : 1);
        assertEquals(direction == 1, engine.applyPendingQuestion(game, mover.id(), token).correct());
        assertEquals(expected, mover.pathIndex());
        assertEquals(route.get(expected), mover.squareId(game.board()));
        assertEquals(1, game.pendingExtraRolls());
        assertEquals(1, game.consecutiveSixes());
        assertEquals(RED, game.current().color());
        for (var blocker : stack) assertEquals(blockedSquare, blocker.squareId(game.board()));

        if (collision == Collision.PARTIAL_CAPTURE) {
            assertEquals(List.of(victim), before.resolved().victims());
            assertEquals(Piece.State.CASTLE, victim.state());
            assertEquals(game.board().castleSlot(BLUE, 0), victim.squareId(game.board()));
        } else {
            assertNull(before.resolved());
            if (victimPresent) assertEquals(route.get(expected), victim.squareId(game.board()));
        }

        if (collision == Collision.PARTIAL_TO_QUESTION) {
            assertThrows(IllegalArgumentException.class, () -> engine.applyPendingQuestion(game, mover.id(), token),
                    "The old Hard token cannot apply on the new Easy square");
        } else {
            assertThrows(IllegalStateException.class, () -> engine.applyPendingQuestion(game, mover.id(), token));
        }
        if (collision == Collision.PARTIAL_TO_QUESTION) {
            assertThrows(IllegalStateException.class, () -> engine.completeMove(game));
            var followUp = engine.beginQuestion(game, mover.id(), EASY);
            game.submitAnswer(followUp, direction == 1 ? 0 : 1);
            engine.applyPendingQuestion(game, mover.id(), followUp);
            assertEquals(expected, mover.pathIndex(), "The adjacent block prevents a second displacement");
        } else if (collision == Collision.PARTIAL_TO_SURPRISE) {
            assertThrows(IllegalStateException.class, () -> engine.completeMove(game));
            engine.applySurprise(game, mover.id(), SurpriseOutcome.RETURN_TO_CASTLE, dice(1));
            assertEquals(Piece.State.CASTLE, mover.state());
        }
        if (collision.displacement == 0) {
            assertThrows(IllegalStateException.class,
                    () -> engine.applySurprise(game, mover.id(), SurpriseOutcome.ULTRABOOST, dice(1)));
            var events = List.copyOf(game.events());
            assertThrows(IllegalStateException.class, () -> engine.beginQuestion(game, mover.id(), HARD));
            assertEquals(events, game.events());
            assertEquals(expected, mover.pathIndex());
        }
        assertEquals(1, game.pendingExtraRolls());
        engine.completeMove(game);
        assertEquals(RED, game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertEquals(0, game.pendingExtraRolls(), "The original bonus becomes the available roll");
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void incorrectHardAnswerNearStartStopsOnProtectedStart(Difficulty difficulty) {
        var board = new BoardRepository().load(difficulty);
        var route = board.path(RED);
        var cells = new HashMap<String, Board.Cell>();
        board.cells().forEach(cell -> cells.put(cell.id(), cell));
        cells.put(route.get(1), symbol(cells.get(route.get(1)), "question", "red"));
        var game = new GameSession(board.withCells(cells), List.of(new Player("Red", RED), new Player("Blue", BLUE)));
        var mover = game.findPiece("red-0");
        mover.place(game.board(), 0);
        engine.roll(game, dice(1));
        engine.move(game, mover.id());
        var pending = engine.beginQuestion(game, mover.id(), HARD);
        game.submitAnswer(pending, 1);
        assertFalse(engine.applyPendingQuestion(game, mover.id(), pending).correct());
        assertEquals(0, mover.pathIndex());
        assertEquals(Piece.State.TRACK, mover.state());
        assertEquals(board.start(RED), mover.squareId(game.board()));
        assertTrue(game.board().isSafe(mover.squareId(game.board())));
        engine.completeMove(game);
        assertEquals(BLUE, game.current().color());
    }

    private static Board.Cell symbol(Board.Cell cell, String mark, String color) {
        return new Board.Cell(cell.row(), cell.column(), cell.type(), cell.color(), mark, cell.arrow(), color);
    }

    private static Random dice(int face) {
        return new Random() {
            boolean standard = true;
            @Override public int nextInt(int bound) {
                int value = standard ? face - 1 : 1;
                standard = false;
                return value;
            }
        };
    }
}
