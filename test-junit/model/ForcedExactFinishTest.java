package model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ForcedExactFinishTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void oversizedMoveLeavesFourthPieceAndRankingUntouched(Difficulty difficulty) {
        var game = game(difficulty);
        var piece = lastUnfinishedPiece(game, 2);
        int origin = piece.pathIndex();
        var events = List.copyOf(game.events());

        var rejected = engine.shiftPiece(game, piece, 3);

        assertEquals(0, rejected.steps());
        assertNull(rejected.squareId());
        assertTrue(rejected.captures().isEmpty());
        assertFalse(rejected.finished());
        assertEquals(origin, piece.pathIndex());
        assertEquals(Piece.State.HOME, piece.state());
        assertEquals(3, game.current().finishedCount());
        assertTrue(game.ranking().isEmpty());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertEquals(events, game.events());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void shorterAndBackwardMovesStillWorkAndExactMoveRanksThePlayer(Difficulty difficulty) {
        var game = game(difficulty);
        var piece = lastUnfinishedPiece(game, 2);
        int origin = piece.pathIndex();

        assertEquals(1, engine.shiftPiece(game, piece, 1).steps());
        assertEquals(origin + 1, piece.pathIndex());
        assertTrue(game.ranking().isEmpty());
        assertEquals(-1, engine.moveBackward(game, piece, 1).steps());
        assertEquals(origin, piece.pathIndex());
        assertEquals(2, engine.shiftPiece(game, piece, 2).steps());
        assertEquals(Piece.State.FINISHED, piece.state());
        assertEquals(List.of(piece.color(), game.players().get(1).color()), game.ranking());
        assertEquals(GameSession.Phase.FINISHED, game.phase());
        assertEquals(0, engine.shiftPiece(game, piece, 1).steps());
        assertEquals(0, engine.moveBackward(game, piece, 1).steps());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void correctAnswerIsRecordedWithoutAnOversizedArrivalOrBonusChange(Difficulty difficulty) {
        var game = game(difficulty);
        var piece = lastUnfinishedPiece(game, 3);
        var path = piece.route(game.board());
        SurpriseFixture.mark(game, path.get(path.size() - 3), "question", "red");
        SurpriseFixture.mark(game, path.get(path.size() - 2), "surprise", "");
        game.pendingExtraRolls(1);
        engine.roll(game, dice(1));
        engine.move(game, piece.id());
        int origin = piece.pathIndex();
        var question = new Question("exact-finish", Difficulty.HARD, "", "Question",
                List.of("A", "B", "C", "D"), 0, "");
        var pending = engine.beginQuestion(game, piece.id(), question);
        game.submitAnswer(pending, 0);

        var answer = engine.applyPendingQuestion(game, piece.id(), pending);

        assertTrue(answer.correct());
        assertSame(question, answer.question());
        assertEquals(origin, piece.pathIndex());
        assertTrue(game.events().stream().anyMatch(event -> event.contains("answered correctly")));
        assertTrue(game.ranking().isEmpty());
        assertEquals(1, game.pendingExtraRolls());
        assertThrows(IllegalStateException.class,
                () -> engine.applySurprise(game, piece.id(), SurpriseOutcome.DIRECT_FINISH, dice(1)));
        engine.completeMove(game);
        assertEquals(piece.color(), game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertEquals(0, game.pendingExtraRolls(), "Existing bonus becomes the next roll");
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void ordinaryAndSpecialDiceStillUseTheRegularDieAtHome(Difficulty difficulty) {
        var game = game(difficulty);
        var piece = lastUnfinishedPiece(game, 2);
        int origin = piece.pathIndex();
        engine.roll(game, dice(3, difficulty.specialSides()));
        assertFalse(game.legalPieceIds().contains(piece.id()));
        assertThrows(IllegalArgumentException.class, () -> engine.move(game, piece.id()));
        assertEquals(origin, piece.pathIndex());

        var exactGame = game(difficulty);
        var exactPiece = lastUnfinishedPiece(exactGame, 2);
        engine.roll(exactGame, dice(2, difficulty.specialSides()));
        assertTrue(engine.move(exactGame, exactPiece.id()).finished());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void doubleBlockStillAllowsStoppingOneSquareBeforeIt(Difficulty difficulty) {
        var game = game(difficulty);
        var board = game.board();
        var piece = game.current().pieces().get(0);
        var opponent = game.players().get(1);
        var path = piece.route(board);
        var opponentPath = board.path(opponent.color());
        String block = path.subList(3, path.size() - 7).stream().filter(opponentPath::contains)
                .findFirst().orElseThrow();
        int index = path.indexOf(block);
        piece.place(board, index - 2);
        opponent.pieces().subList(0, 2).forEach(p -> p.place(board, opponentPath.indexOf(block)));

        assertEquals(1, engine.shiftPiece(game, piece, 3).steps());
        assertEquals(index - 1, piece.pathIndex());
        assertTrue(engine.shiftPiece(game, piece, 1).captures().isEmpty());
        assertEquals(index - 1, piece.pathIndex());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void authorizedDirectFinishStillBypassesDistanceAndDoubleBlock(Difficulty difficulty) {
        var game = game(difficulty);
        var board = game.board();
        var piece = game.current().pieces().get(0);
        var opponent = game.players().get(1);
        var path = piece.route(board);
        var opponentPath = board.path(opponent.color());
        String block = path.subList(5, path.size() - 7).stream().filter(opponentPath::contains)
                .findFirst().orElseThrow();
        int index = path.indexOf(block);
        piece.place(board, index - 2);
        opponent.pieces().subList(0, 2).forEach(p -> p.place(board, opponentPath.indexOf(block)));
        SurpriseFixture.mark(game, path.get(index - 1), "surprise", "");
        engine.roll(game, dice(1));
        engine.move(game, piece.id());

        engine.applySurprise(game, piece.id(), SurpriseOutcome.DIRECT_FINISH, dice(1));

        assertEquals(Piece.State.FINISHED, piece.state());
        assertEquals(2, opponent.pieces().stream().filter(p -> p.squareId(game.board()).equals(block)).count());
    }

    private GameSession game(Difficulty difficulty) {
        return engine.start(difficulty, List.of("Red", "Blue"), 0, List.of(PlayerColor.RED, PlayerColor.BLUE));
    }

    private static Piece lastUnfinishedPiece(GameSession game, int remaining) {
        var path = game.board().path(game.current().color());
        var pieces = game.current().pieces();
        pieces.subList(1, 4).forEach(p -> p.place(game.board(), path.size() - 1));
        var piece = pieces.get(0);
        piece.place(game.board(), path.size() - 1 - remaining);
        return piece;
    }

    private static Random dice(int regular) {
        return dice(regular, 2);
    }

    private static Random dice(int regular, int special) {
        return new Random() {
            private boolean first = true;

            @Override public int nextInt(int bound) {
                if (!first) return special - 1;
                first = false;
                return regular - 1;
            }
        };
    }
}
