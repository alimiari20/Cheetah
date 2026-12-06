package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.Random;
import java.util.Set;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

class OpponentBackwardPriorityTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void fullTargetsAcrossOpponentsExcludePartialAndImmobilePieces(Difficulty difficulty) {
        var game = game(difficulty);
        place(game, "blue-0", 2);
        place(game, "blue-1", 0);
        place(game, "blue-2", 12);
        place(game, "green-0", 18);
        place(game, "red-0", 15);

        var events = List.copyOf(game.events());
        var eligible = engine.eligibleOpponentBackwardTargets(game, 6);
        assertEquals(Set.of("blue-2", "green-0"), eligible);
        assertEquals(2, game.findPiece("blue-0").pathIndex(), "Preview does not move a piece");
        assertEquals(18, game.findPiece("green-0").pathIndex());
        assertEquals(events, game.events(), "Preview does not record an action");
        for (var level : List.of(AiLevel.EASY, AiLevel.MEDIUM, AiLevel.HARD)) {
            assertTrue(eligible.contains(AiMoveStrategy.opponent(level, game, eligible, new Random(0))));
        }
        for (String id : List.of("red-0", "blue-0", "blue-1", "blue-3")) {
            assertThrows(IllegalArgumentException.class, () -> command(game, id, 6).execute());
        }
    }

    @Test
    void everyPositivePartialTargetIsOfferedWhenNoFullTargetExists() {
        var game = game(Difficulty.EASY);
        place(game, "blue-0", 1);
        place(game, "green-0", 2);
        assertEquals(Set.of("blue-0", "green-0"), engine.eligibleOpponentBackwardTargets(game, 6));
        var choice = command(game, "green-0", 6);
        choice.execute();
        assertEquals(-2, choice.getResult().steps());
        assertEquals(0, game.findPiece("green-0").pathIndex());
        assertEquals(Piece.State.TRACK, game.findPiece("green-0").state());
    }

    @Test
    void adjacentBlockEliminatesTargetAndAnotherOpponentCanMove() {
        var game = game(Difficulty.EASY);
        var board = game.board();
        var blue = board.path(BLUE);
        var red = board.path(RED);
        String block = blue.stream().skip(4).limit(20).filter(red::contains).findFirst().orElseThrow();
        int index = blue.indexOf(block);
        place(game, "red-0", red.indexOf(block));
        place(game, "red-1", red.indexOf(block));
        place(game, "blue-0", index + 1);
        place(game, "green-0", 0);
        assertTrue(engine.eligibleOpponentBackwardTargets(game, 6).isEmpty());

        place(game, "green-0", 12);
        assertEquals(Set.of("green-0"), engine.eligibleOpponentBackwardTargets(game, 6));
        assertThrows(IllegalArgumentException.class, () -> command(game, "blue-0", 6).execute());

        place(game, "blue-0", index + 2);
        assertEquals(Set.of("green-0"), engine.eligibleOpponentBackwardTargets(game, 6));
        place(game, "green-0", 0);
        assertEquals(Set.of("blue-0"), engine.eligibleOpponentBackwardTargets(game, 6));
        var choice = command(game, "blue-0", 6);
        choice.execute();
        assertEquals(-1, choice.getResult().steps());
        assertEquals(index + 1, game.findPiece("blue-0").pathIndex());
    }

    @ParameterizedTest
    @CsvSource({"1,1", "2,1", "3,2", "4,2", "5,3", "6,3"})
    void eachDieFaceMovesByHalfRoundedUp(int die, int distance) {
        var game = game(Difficulty.HARD);
        place(game, "blue-0", 12);
        var choice = command(game, "blue-0", die);
        choice.execute();
        assertEquals(-distance, choice.getResult().steps());
        assertEquals(12 - distance, game.findPiece("blue-0").pathIndex());
    }

    private GameSession game(Difficulty difficulty) {
        return engine.start(difficulty, List.of("Red", "Blue", "Green"), 0, List.of(RED, BLUE, GREEN));
    }

    private static void place(GameSession game, String id, int index) {
        game.findPiece(id).place(game.board(), index);
    }

    private SurpriseFixture.OpponentChoice command(GameSession game, String id, int die) {
        return SurpriseFixture.opponent(engine, game, game.findPiece(id), die);
    }
}
