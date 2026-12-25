package model;

import java.util.List;
import java.util.Map;
import java.util.Random;

/** Test helper: a short match and its recording. Ana rolls a two, captures Ben's first hero and wins. */
public final class RecordedMatch {
    private RecordedMatch() {}

    /** The steps: 0 the setup, 1 the roll, 2 the capture, 3 the next turn, 4 the end. */
    public static Replay withACapture() {
        GameEngine engine = new GameEngine(new BoardRepository());
        GameSession game = engine.start(Difficulty.EASY, List.of("Ana", "Ben"), 0, List.of(PlayerColor.RED, PlayerColor.GREEN));
        Board board = game.board();
        List<String> red = board.path(PlayerColor.RED), green = board.path(PlayerColor.GREEN);
        int at = 1;
        while (board.isSafe(red.get(at + 2)) || !green.contains(red.get(at + 2))) at++;
        game.findPiece("red-0").place(board, at);
        game.findPiece("green-0").place(board, green.indexOf(red.get(at + 2)));
        ReplayRecorder recorder = new ReplayRecorder(game, Map.of());
        recorder.roll(engine.roll(game, new Random() {
            @Override public int nextInt(int bound) { return 1; }
        }));
        CaptureMove.Before before = CaptureMove.observe(game, "red-0");
        engine.move(game, "red-0");
        recorder.record(Replay.Kind.MOVE, before.resolved(), null, null, 0);
        engine.completeMove(game);
        recorder.record(Replay.Kind.TURN);
        for (Piece piece : game.findPlayer(PlayerColor.RED).pieces()) engine.finishPieceDirectly(game, piece);
        return recorder.complete();
    }
}
