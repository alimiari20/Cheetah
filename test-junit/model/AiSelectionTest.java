package model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import java.util.Arrays;
import java.util.stream.Stream;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class AiSelectionTest {
    private GameEngine engine;
    static Stream<Arguments> configurations() {
        return Stream.of(AiLevel.EASY, AiLevel.MEDIUM, AiLevel.HARD)
                .flatMap(level -> Arrays.stream(Difficulty.values()).map(board -> Arguments.of(level, board)));
    }
    private final Random twos = new Random() {
        @Override public int nextInt(int bound) { return bound == 3 || bound == 6 ? 1 : 0; }
    };

    @BeforeEach
    void prepareMixedGame() {
        engine = new GameEngine(new BoardRepository());
    }

    @ParameterizedTest
    @MethodSource("configurations")
    void noLegalMoveReturnsNoSelection(AiLevel level, Difficulty difficulty) {
        var game = engine.start(difficulty, List.of("Computer", "Human"));
        engine.roll(game, twos);
        assertNull(AiMoveStrategy.forLevel(level).choose(engine, game, new Random(1)));
    }

    @ParameterizedTest
    @MethodSource("configurations")
    void choosesOnlyMovableOwnedPieceEvenWithAnOpponentOnTheTrack(AiLevel level, Difficulty difficulty) {
        var game = engine.start(difficulty, List.of("Computer", "Human"));
        var player = game.current();
        var board = game.board();
        player.pieces().get(0).place(board, board.path(player.color()).size() - 1);
        Piece movable = player.pieces().get(1);
        movable.place(board, 1);
        game.players().get(1).pieces().get(0).place(board, 5);
        engine.roll(game, twos);
        assertEquals(movable.id(), AiMoveStrategy.forLevel(level).choose(engine, game, new Random(1)));
    }
}
