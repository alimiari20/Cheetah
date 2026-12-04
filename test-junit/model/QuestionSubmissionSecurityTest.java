package model;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class QuestionSubmissionSecurityTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @Test
    void rejectsUnknownStaleAndOutOfRangeSubmissionsWithoutPublishing() {
        var game = game();
        var piece = placeOnQuestion(game, game.current().pieces().get(0));
        var seen = new ArrayList<GameEvent>();
        game.addObserver(seen::add);
        assertThrows(IllegalStateException.class, () -> game.submitAnswer((GameSession.PendingQuestion) null, 0));
        var pending = engine.beginQuestion(game, piece.id(), question(Difficulty.EASY));
        assertThrows(IllegalStateException.class, () -> game().submitAnswer(pending, 0));
        assertThrows(IllegalArgumentException.class, () -> game.submitAnswer(pending, -1));
        assertThrows(IllegalArgumentException.class, () -> game.submitAnswer(pending, 4));
        assertThrows(IllegalStateException.class, () -> engine.applyPendingQuestion(game, piece.id(), pending, options -> 0));
        game.turn(game.turn() + 1);
        assertThrows(IllegalStateException.class, () -> game.submitAnswer(pending, 0));
        assertTrue(seen.isEmpty());
    }

    @Test
    void rejectsResubmissionAndAppliesOnlyTheAuthoritativeAnswerOnce() {
        var game = game();
        var piece = placeOnQuestion(game, game.current().pieces().get(0));
        var other = game.current().pieces().get(1);
        other.place(game.board(), piece.pathIndex());
        int from = piece.pathIndex();
        var events = new ArrayList<GameEvent>();
        game.addObserver(events::add);
        var pending = engine.beginQuestion(game, piece.id(), question(Difficulty.EASY));
        assertThrows(IllegalStateException.class, () -> engine.beginQuestion(game, piece.id(), question(Difficulty.EASY)));
        game.submitAnswer(pending, 1);
        assertThrows(IllegalStateException.class, () -> game.submitAnswer(pending, 0));
        assertThrows(IllegalArgumentException.class, () -> engine.applyPendingQuestion(game, other.id(), pending, options -> 0));
        assertEquals(from, other.pathIndex());
        var answer = engine.applyPendingQuestion(game, piece.id(), pending, options -> 0);
        assertFalse(answer.correct());
        assertEquals(1, answer.selected());
        assertEquals(from - 1, piece.pathIndex());
        assertThrows(IllegalStateException.class, () -> engine.applyPendingQuestion(game, piece.id(), pending, options -> 0));
        assertEquals(from - 1, piece.pathIndex());
        assertEquals(List.of(answer), events);
    }

    @Test
    void difficultyComesFromTheLandingSquareAndOpponentEffectsRequireAuthorization() {
        var game = game();
        var piece = placeOnQuestion(game, game.current().pieces().get(0));
        var opponent = placeOnQuestion(game, game.players().get(1).pieces().get(0));
        assertEquals(Difficulty.EASY, engine.questionLandingDifficulty(game, piece.id()));
        assertThrows(IllegalArgumentException.class, () -> engine.beginQuestion(game, piece.id(), question(Difficulty.HARD)));
        assertThrows(IllegalArgumentException.class, () -> engine.beginQuestion(game, opponent.id(), question(Difficulty.EASY)));
        game.beginTemporaryEffect(1);
        assertThrows(IllegalArgumentException.class, () -> engine.beginQuestion(game, piece.id(), question(Difficulty.EASY)));
        var pending = engine.beginQuestion(game, opponent.id(), question(Difficulty.EASY));
        int from = opponent.pathIndex();
        game.submitAnswer(pending, 0);
        assertTrue(engine.applyPendingQuestion(game, opponent.id(), pending, options -> 0).correct());
        assertEquals(from + 1, opponent.pathIndex());
    }

    @Test
    void cancelledOrMovedAwayChallengeDoesNotAuthorizeMovement() {
        var game = game();
        var piece = placeOnQuestion(game, game.current().pieces().get(0));
        var cancelled = engine.beginQuestion(game, piece.id(), question(Difficulty.EASY));
        game.submitAnswer(cancelled, 0);
        game.cancelQuestion(cancelled);
        assertThrows(IllegalStateException.class, () -> engine.applyPendingQuestion(game, piece.id(), cancelled, options -> 0));
        var stale = engine.beginQuestion(game, piece.id(), question(Difficulty.EASY));
        piece.place(game.board(), piece.pathIndex() + 1);
        assertThrows(IllegalStateException.class, () -> game.submitAnswer(stale, 0));
    }

    private GameSession game() {
        var original = engine.startNewGame(Difficulty.EASY, List.of("Red", "Green"), 0,
                List.of(PlayerColor.RED, PlayerColor.GREEN), new Random(42));
        var board = original.board();
        var cells = new java.util.HashMap<String, Board.Cell>();
        for (var cell : board.cells()) cells.put(cell.id(), cell);
        for (var player : original.players()) {
            var path = board.path(player.color());
            for (int index = 9; index <= 11; index++) {
                var cell = board.cell(path.get(index));
                cells.put(cell.id(), new Board.Cell(cell.row(), cell.column(), cell.type(), cell.color(),
                        index == 10 ? "question" : "-", cell.arrow(), index == 10 ? "green" : "-"));
            }
        }
        return new GameSession(board.withCells(cells), original.players());
    }

    private static Piece placeOnQuestion(GameSession game, Piece piece) {
        piece.place(game.board(), 10);
        return piece;
    }

    private static Question question(Difficulty level) {
        return new Question("security-fixture", level, "Fixture", "Which answer is correct?",
                List.of("A", "B", "C", "D"), 0, "A is correct.");
    }
}
