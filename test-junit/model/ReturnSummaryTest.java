package model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Player replacement bonus: the summary counts what really happened, read from real recorded moves. */
class ReturnSummaryTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());
    private final GameSession game = engine.start(Difficulty.EASY, List.of("Red", "Green"));
    private final PlayerColor me = game.players().get(0).color(), other = game.players().get(1).color();
    private final ReplayRecorder recorder = new ReplayRecorder(game, Map.of());

    @Test
    void nothingHappenedMeansNothingToTell() {
        var summary = summary(1);
        assertFalse(summary.hasNews());
        assertEquals(0, summary.place());
        assertEquals(4, summary.castleNow());
    }

    @Test
    void countsTurnsAndMovesAndOnlyTheOnesAfterLeaving() {
        roll(6);
        move(me, 0);                               // before leaving: not counted
        int from = recorder.frames().size();
        roll(3);                                   // the bonus roll belongs to the same turn
        move(me, 0);
        assertEquals(other, game.current().color());
        roll(1);
        pass();
        roll(2);
        move(me, 0);
        var summary = summary(from);
        assertEquals(2, summary.turns());
        assertEquals(2, summary.moves());
        assertEquals(3, summary.castleNow());
        assertEquals(0, summary.reachedHome());
        assertTrue(summary.hasNews());
        assertEquals(1, ReturnSummary.of(game, other, AiLevel.EASY, recorder.frames(), from).turns());
        assertEquals(0, ReturnSummary.of(game, other, AiLevel.EASY, recorder.frames(), from).moves());
    }

    @Test
    void aTurnWithoutALegalMoveIsATurnWithoutAMove() {
        roll(2);
        pass();
        var summary = summary(1);
        assertEquals(1, summary.turns());
        assertEquals(0, summary.moves());
    }

    @Test
    void aThirdSixThatEndsTheTurnIsNotCountedForTheNextPlayer() {
        for (int six = 0; six < 2; six++) {
            roll(6);
            move(me, 0);
        }
        roll(6);
        assertEquals(other, game.current().color(), "three sixes pass the turn");
        assertEquals(1, summary(1).turns());
        assertEquals(2, summary(1).moves());
        assertEquals(0, ReturnSummary.of(game, other, AiLevel.EASY, recorder.frames(), 1).turns());
    }

    @Test
    void aCaptureIsLostForOneAndWonForTheOther() {
        var board = game.board();
        var mine = piece(me, 0);
        var theirs = piece(other, 0);
        mine.place(board, 7);
        String target = board.path(me).get(10);
        theirs.place(board, board.path(other).indexOf(target));
        assertFalse(board.cell(target).symbol().contains("star"));
        int from = recorder.frames().size();
        roll(3);
        move(me, 0);
        assertEquals(Piece.State.CASTLE, theirs.state(), "fixture: the move captures");
        assertEquals(1, summary(from).piecesCaptured());
        assertEquals(0, summary(from).piecesLost());
        var victim = ReturnSummary.of(game, other, AiLevel.HARD, recorder.frames(), from);
        assertEquals(1, victim.piecesLost());
        assertEquals(0, victim.piecesCaptured());
        assertEquals(0, victim.turns());
        assertTrue(victim.hasNews(), "losing a piece is news also without a turn");
    }

    @Test
    void countsPiecesThatReachedHomeWhileAwayAndThePlaceAtTheEnd() {
        int last = game.board().path(me).size() - 1;
        for (int i = 0; i < 2; i++) piece(me, i).place(game.board(), last);
        piece(me, 2).place(game.board(), last - 2);
        recorder.record(Replay.Kind.TURN);          // the state in which the player leaves
        int from = recorder.frames().size();
        roll(2);
        move(me, 2);
        var summary = summary(from);
        assertEquals(1, summary.reachedHome(), "the two earlier pieces are not news");
        assertEquals(3, summary.homeNow());
        assertEquals(0, summary.place());
    }

    @Test
    void theSummaryKeepsItsOwnReadOnlySurprises() {
        var summary = new ReturnSummary("A", me, AiLevel.EASY, 0, 0, 0, 0,
                Map.of(SurpriseOutcome.ULTRABOOST, 2), 0, 0, 0, 0, 0, 0, 4, 0);
        assertTrue(summary.hasNews());
        assertThrows(UnsupportedOperationException.class, () -> summary.surprises().clear());
        assertFalse(new ReturnSummary("A", me, AiLevel.EASY, 0, 0, 0, 0, Map.of(), 0, 0, 0, 0, 0, 0, 4, 0).hasNews());
    }

    private ReturnSummary summary(int from) {
        return ReturnSummary.of(game, me, AiLevel.MEDIUM, recorder.frames(), from);
    }

    private Piece piece(PlayerColor color, int number) { return game.findPlayer(color).pieces().get(number); }

    private void roll(int face) {
        recorder.roll(engine.roll(game, new Random() {
            @Override public int nextInt(int bound) { return face - 1; }
        }));
    }

    private void pass() {
        engine.pass(game);
        recorder.record(Replay.Kind.PASS);
    }

    private void move(PlayerColor color, int number) {
        String id = piece(color, number).id();
        var before = CaptureMove.observe(game, id);
        engine.move(game, id);
        recorder.record(Replay.Kind.MOVE, before.resolved(), null, null, 0);
        engine.completeMove(game);
    }
}
