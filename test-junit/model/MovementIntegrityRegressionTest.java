package model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.*;
import java.util.stream.IntStream;

import static model.PlayerColor.*;
import static model.TerminalEffectRegressionTest.*;
import static org.junit.jupiter.api.Assertions.*;

class MovementIntegrityRegressionTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void opposingSelectionCannotSpendRollAndSecondSelectionCannotSplitIt(Difficulty level) {
        var game = match(engine, level, 2, 19);
        engine.roll(game, dice(6, 2));
        assertTrue(game.legalPieceIds().containsAll(List.of("red-0", "red-1")));
        var before = state(game);
        assertThrows(IllegalArgumentException.class, () -> engine.move(game, "green-0"));
        assertEquals(before, state(game));
        engine.move(game, "red-0");
        var after = state(game);
        assertThrows(IllegalArgumentException.class, () -> engine.move(game, "red-1"));
        assertEquals(after, state(game));
        assertEquals(Piece.State.CASTLE, game.findPiece("red-1").state());
        assertEquals(1, game.pendingExtraRolls());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void fourPieceBlockRemainsUntilOnlyOnePieceIsLeft(Difficulty level) {
        var game = match(engine, level, 2, 33);
        var pieces = game.findPlayer(GREEN).pieces();
        var square = game.board().start(GREEN);
        pieces.forEach(p -> p.place(game.board(), 0));
        for (int size = 4; size >= 2; size--) {
            assertTrue(GameEngine.opponentDoubleBlocks(game, RED).contains(square), "size " + size);
            assertFalse(GameEngine.opponentDoubleBlocks(game, GREEN).contains(square));
            pieces.get(size - 1).place(game.board(), size);
        }
        assertFalse(GameEngine.opponentDoubleBlocks(game, RED).contains(square));
    }

    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"MEDIUM", "HARD"})
    void wrongAnswerDoesNotRestoreAlreadyCapturedOpponent(Difficulty level) {
        var game = match(engine, level, 2, 19);
        var board = game.board();
        var path = board.path(RED);
        var other = board.path(GREEN);
        int index = IntStream.range(4, path.size() - 6)
                .filter(i -> "question".equals(board.cell(path.get(i)).symbol()))
                .filter(i -> other.contains(path.get(i))).findFirst().orElseThrow();
        var mover = game.findPiece("red-0");
        var victim = game.findPiece("green-0");
        mover.place(board, index - 1);
        victim.place(board, other.indexOf(path.get(index)));
        engine.roll(game, dice(1, 2));
        engine.move(game, mover.id());
        assertEquals(Piece.State.CASTLE, victim.state());
        assertEquals(-1, victim.pathIndex());
        var question = new Question("math", engine.questionLandingDifficulty(game, mover.id()),
                "addition", "1+1?", List.of("2", "3", "4", "5"), 0, "2");
        var pending = engine.beginQuestion(game, mover.id(), question);
        game.submitAnswer(pending, 1);
        assertFalse(engine.applyPendingQuestion(game, mover.id(), pending).correct());
        assertEquals(index - question.movementReward(), mover.pathIndex());
        assertEquals(Piece.State.CASTLE, victim.state());
        assertEquals(board.castleSlot(GREEN, 0), victim.squareId(board));
    }
}
