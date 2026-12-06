package model;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

class SurpriseActivationTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());
    private final Random random = new Random(1);

    @Test
    void castlePieceCannotFinishFromAnUnrelatedSurpriseCall() {
        var game = engine.start(Difficulty.EASY, List.of("Red", "Blue"));
        var piece = game.current().pieces().get(0);
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertThrows(IllegalStateException.class,
                () -> engine.applySurprise(game, piece.id(), SurpriseOutcome.DIRECT_FINISH, new Random(1)));
        assertEquals(Piece.State.CASTLE, piece.state());
        assertTrue(game.ranking().isEmpty());
    }

    @Test
    void ordinaryMovesAndStationarySurpriseOccupantsCannotActivate() {
        var game = game();
        var piece = game.current().pieces().get(0);
        piece.place(game.board(), 4);
        SurpriseFixture.mark(game, piece.squareId(game.board()), "surprise", "");
        assertRejectedWithoutChanges(game, () -> apply(game, piece, SurpriseOutcome.DIRECT_FINISH));

        SurpriseFixture.mark(game, game.board().path(piece.color()).get(5), "", "");
        rollAndMove(game, piece, 1);
        assertRejectedWithoutChanges(game, () -> apply(game, piece, SurpriseOutcome.DIRECT_FINISH));
        piece.place(game.board(), piece.route(game.board()).size() - 1);
        assertRejectedWithoutChanges(game, () -> apply(game, piece, SurpriseOutcome.DIRECT_FINISH));
    }

    @Test
    void actualArrivalIsPieceSpecificAndSingleUse() {
        var game = game();
        var piece = game.current().pieces().get(0);
        var unrelated = game.current().pieces().get(1);
        piece.place(game.board(), 4);
        unrelated.place(game.board(), 5);
        SurpriseFixture.mark(game, unrelated.squareId(game.board()), "surprise", "");
        rollAndMove(game, piece, 1);

        assertRejectedWithoutChanges(game, () -> apply(game, unrelated, SurpriseOutcome.DIRECT_FINISH));
        assertRejectedWithoutChanges(game, () -> new DirectFinishCommand(engine, game, piece).execute());
        assertRejectedWithoutChanges(game, () -> new BackwardThreeCommand(engine, game, piece).execute());
        assertRejectedWithoutChanges(game, () -> new ReturnToCastleCommand(game, piece).execute());
        assertRejectedWithoutChanges(game, () -> new LoseNextTurnCommand(game, piece.color()).execute());
        assertRejectedWithoutChanges(game, () -> new UltraBoostCommand(game).execute());
        assertRejectedWithoutChanges(game, () -> new OpponentBackwardCommand(engine, game,
                game.players().get(1).pieces().get(0), 6).execute());
        assertRejectedWithoutChanges(game, () -> engine.completeMove(game));

        apply(game, piece, SurpriseOutcome.ULTRABOOST);
        assertTrue(game.isUltraNextRoll());
        assertRejectedWithoutChanges(game, () -> apply(game, piece, SurpriseOutcome.DIRECT_FINISH));
    }

    @Test
    void legalDirectFinishIgnoresDoubleBlockAndCompletesRanking() {
        var game = game();
        var piece = game.current().pieces().get(0);
        var board = game.board();
        var opponent = game.players().get(1);
        var path = board.path(piece.color());
        var opponentPath = board.path(opponent.color());
        String square = path.stream().skip(8).filter(opponentPath::contains).findFirst().orElseThrow();
        for (int i = 0; i < 2; i++) opponent.pieces().get(i).place(board, opponentPath.indexOf(square));
        for (int i = 1; i < 4; i++) game.current().pieces().get(i).place(board, path.size() - 1);
        piece.place(board, path.indexOf(square) - 2);
        SurpriseFixture.mark(game, path.get(piece.pathIndex() + 1), "surprise", "");
        rollAndMove(game, piece, 1);
        apply(game, piece, SurpriseOutcome.DIRECT_FINISH);
        assertEquals(GameSession.Phase.FINISHED, game.phase());
        assertEquals(List.of(piece.color(), opponent.color()), game.ranking());
        assertRejectedWithoutChanges(game, () -> apply(game, piece, SurpriseOutcome.DIRECT_FINISH));
    }

    @Test
    void aQuestionWithoutAnArrivalCannotAuthorizeAChainedSurprise() {
        var game = game();
        var piece = game.current().pieces().get(0);
        piece.place(game.board(), 4);
        SurpriseFixture.mark(game, piece.squareId(game.board()), "question", "green");
        SurpriseFixture.mark(game, piece.route(game.board()).get(5), "surprise", "");
        var question = new Question("fixture", Difficulty.EASY, "", "Question",
                List.of("A", "B", "C", "D"), 0, "");
        assertRejectedWithoutChanges(game, () -> engine.beginQuestion(game, piece.id(), question));
        assertEquals(4, piece.pathIndex());
        engine.shiftPiece(game, piece, 1); // Raw receiver movement is not an authorized arrival.
        assertEquals(5, piece.pathIndex());
        assertRejectedWithoutChanges(game, () -> apply(game, piece, SurpriseOutcome.DIRECT_FINISH));
    }

    @Test
    void opponentSelectionRejectsUnrelatedAndRepeatedTargetsWithoutLosingTheActualChoice() {
        var game = game();
        var trigger = game.current().pieces().get(0);
        var target = game.players().get(1).pieces().get(0);
        trigger.place(game.board(), 4);
        target.place(game.board(), 16);
        SurpriseFixture.mark(game, trigger.route(game.board()).get(5), "surprise", "");
        SurpriseFixture.mark(game, target.route(game.board()).get(13), "surprise", "");
        rollAndMove(game, trigger, 1);
        var selection = engine.beginOpponentBackward(game, trigger.id(), fixed(6));
        assertEquals(java.util.Set.of(target.id()), selection.targets());
        assertRejectedWithoutChanges(game, () -> engine.beginOpponentBackward(game, trigger.id(), fixed(1)));
        assertThrows(IllegalArgumentException.class, () -> engine.applyOpponentBackward(game, trigger.id()));
        assertEquals(16, target.pathIndex());
        assertEquals(-3, engine.applyOpponentBackward(game, target.id()).steps());
        assertRejectedWithoutChanges(game, () -> engine.applyOpponentBackward(game, target.id()));
        assertRejectedWithoutChanges(game, () -> apply(game, target, SurpriseOutcome.ULTRABOOST));
        engine.beginOpponentEffect(game, target.id());
        apply(game, target, SurpriseOutcome.ULTRABOOST);
        assertTrue(game.isUltraNextRoll());
        assertEquals(1, game.temporaryEffectDepth());
    }

    private GameSession game() {
        return engine.start(Difficulty.EASY, List.of("Red", "Blue"), 0,
                List.of(PlayerColor.RED, PlayerColor.BLUE));
    }

    private void rollAndMove(GameSession game, Piece piece, int value) {
        engine.roll(game, fixed(value));
        engine.move(game, piece.id());
    }

    private static Random fixed(int value) {
        return new Random() {
            @Override public int nextInt(int bound) { return value - 1; }
        };
    }

    private void apply(GameSession game, Piece piece, SurpriseOutcome outcome) {
        engine.applySurprise(game, piece.id(), outcome, random);
    }

    private static void assertRejectedWithoutChanges(GameSession game, Runnable invalid) {
        var frames = new java.util.ArrayList<String>();
        game.observeReplay(frames::add);
        var before = snapshot(game);
        assertThrows(IllegalStateException.class, invalid::run);
        assertEquals(before, snapshot(game));
        assertTrue(frames.isEmpty(), "Rejected actions emit no replay messages");
        game.observeReplay(null);
    }

    private static List<?> snapshot(GameSession game) {
        return List.of(game.phase(), game.turn(), game.currentIndex(), game.temporaryEffectDepth(),
                game.consecutiveSixes(), game.pendingExtraRolls(), game.isUltraNextRoll(), game.status(),
                List.copyOf(game.events()), List.copyOf(game.ranking()), java.util.Set.copyOf(game.legalPieceIds()),
                game.players().stream().flatMap(player -> player.pieces().stream()).map(Piece::pathIndex).toList());
    }
}
