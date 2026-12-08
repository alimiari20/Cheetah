package model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class AiSelectionTest {
    private GameEngine engine;
    private GameSession game;
    private final Random one = new Random() {
        @Override public int nextInt(int bound) { return 0; }
    };

    @BeforeEach
    void prepareMixedGame() {
        engine = new GameEngine(new BoardRepository());
        game = engine.start(Difficulty.EASY, List.of("Computer", "Human"));
    }

    @ParameterizedTest
    @EnumSource(value = AiLevel.class, names = {"EASY", "MEDIUM", "HARD"})
    void noLegalMoveReturnsNoSelection(AiLevel level) {
        engine.roll(game, one);
        assertNull(AiMoveStrategy.forLevel(level).choose(engine, game, new Random(1)));
    }

    @ParameterizedTest
    @EnumSource(value = AiLevel.class, names = {"EASY", "MEDIUM", "HARD"})
    void choosesOnlyMovableOwnedPieceEvenWithAnOpponentOnTheTrack(AiLevel level) {
        var player = game.current();
        var board = game.board();
        player.pieces().get(0).place(board, board.path(player.color()).size() - 1);
        Piece movable = player.pieces().get(1);
        movable.place(board, 1);
        game.players().get(1).pieces().get(0).place(board, 5);
        engine.roll(game, one);
        assertEquals(movable.id(), AiMoveStrategy.forLevel(level).choose(engine, game, new Random(1)));
    }
}
