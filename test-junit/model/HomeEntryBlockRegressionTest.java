package model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class HomeEntryBlockRegressionTest {
    static Stream<org.junit.jupiter.params.provider.Arguments> boardsAndColors() {
        return Arrays.stream(Difficulty.values()).flatMap(board ->
                Arrays.stream(PlayerColor.values()).map(color -> arguments(board, color)));
    }

    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @MethodSource("boardsAndColors")
    void aBlockBeforeHomeTruncatesOnlyWhenNoCompleteMoveExists(Difficulty difficulty, PlayerColor color) {
        var board = new BoardRepository().load(difficulty);
        var route = board.path(color);
        int gate = route.size() - board.home(color).size() - 1;
        String gateSquare = route.get(gate);
        var opponent = Arrays.stream(PlayerColor.values()).filter(other -> other != color)
                .filter(other -> board.path(other).contains(gateSquare)).findFirst().orElseThrow();
        var game = engine.start(difficulty, List.of("Mover", "Blocker"), 0, List.of(color, opponent));
        var own = game.findPlayer(color).pieces();
        var blocking = game.findPlayer(opponent).pieces();
        var mover = own.get(0);
        int obstacle = board.path(opponent).indexOf(gateSquare);
        blocking.get(0).place(game.board(), obstacle);
        blocking.get(1).place(game.board(), obstacle);
        assertTrue(GameEngine.opponentDoubleBlocks(game, color).contains(gateSquare));

        mover.place(game.board(), gate + 2);
        assertEquals(-1, engine.moveBackward(game, mover, 3).steps());
        assertEquals(board.home(color).get(0), mover.squareId(game.board()));
        assertEquals(0, engine.moveBackward(game, mover, 1).steps(),
                "The immediately adjacent block also stops backward movement");

        mover.place(game.board(), gate - 2);
        engine.roll(game, face(3));
        assertEquals(Set.of(mover.id()), game.legalPieceIds());
        assertEquals(1, engine.move(game, mover.id()).steps());
        assertEquals(route.get(gate - 1), mover.squareId(game.board()));
        assertEquals(gateSquare, blocking.get(0).squareId(game.board()));
        assertEquals(gateSquare, blocking.get(1).squareId(game.board()));

        var fresh = engine.start(difficulty, List.of("Mover", "Blocker"), 0, List.of(color, opponent));
        var contenders = fresh.findPlayer(color).pieces();
        var defenders = fresh.findPlayer(opponent).pieces();
        var exact = contenders.get(1);
        contenders.get(0).place(fresh.board(), gate - 2);
        exact.place(fresh.board(), route.size() - 4);
        contenders.get(2).place(fresh.board(), route.size() - 3);
        defenders.get(0).place(fresh.board(), obstacle);
        defenders.get(1).place(fresh.board(), obstacle);

        engine.roll(fresh, face(3));
        assertEquals(Set.of(exact.id()), fresh.legalPieceIds(),
                "Exact home arrival outranks partial movement and overshoot is ineligible");
        assertTrue(engine.move(fresh, exact.id()).finished());

        // Forced movement is a separate production path. An opponent leaving the
        // stack must make the gate traversable by the piece previously stopped there.
        var opponentRoute = board.path(opponent);
        int departure = obstacle > 0 && !route.get(gate - 1).equals(opponentRoute.get(obstacle - 1)) ? -1 : 1;
        assertEquals(departure, engine.shiftPiece(game, blocking.get(0), departure).steps());
        assertFalse(GameEngine.opponentDoubleBlocks(game, color).contains(gateSquare));
        assertEquals(2, engine.shiftPiece(game, mover, 2).steps());
        assertEquals(board.home(color).get(0), mover.squareId(game.board()));
        assertEquals(Piece.State.HOME, mover.state());
    }

    private static Random face(int regular) {
        return new Random() {
            private int draw;
            @Override public int nextInt(int bound) { return draw++ == 0 ? regular - 1 : 1; }
        };
    }
}
