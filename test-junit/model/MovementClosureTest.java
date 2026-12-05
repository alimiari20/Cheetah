package model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

import static model.PlayerColor.BLUE;
import static model.PlayerColor.GREEN;
import static model.PlayerColor.RED;
import static org.junit.jupiter.api.Assertions.*;

class MovementClosureTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void onlyAvailableMovesRequireBreakingOwnDoubleBlock(Difficulty difficulty) {
        var game = engine.start(difficulty, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
        var first = game.findPiece("red-0");
        var second = game.findPiece("red-1");
        first.place(game.board(), 0);
        second.place(game.board(), 0);
        var start = game.board().start(RED);
        assertEquals(Set.of(start), GameEngine.opponentDoubleBlocks(game, BLUE));
        engine.roll(game, dice(1));
        assertEquals(Set.of(first.id(), second.id()), game.legalPieceIds());
        assertThrows(IllegalStateException.class, () -> engine.pass(game));
        assertEquals(Set.of(start), GameEngine.opponentDoubleBlocks(game, BLUE));
        assertEquals(1, engine.move(game, first.id()).steps());
        assertEquals(1, first.pathIndex());
        assertEquals(0, second.pathIndex());
        assertTrue(GameEngine.opponentDoubleBlocks(game, BLUE).isEmpty());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void nearestOfTwoIndependentOpponentBlocksTruncatesTheRoll(Difficulty difficulty) {
        var game = engine.start(difficulty, List.of("Red", "Blue", "Green"), 0, List.of(RED, BLUE, GREEN));
        var redPath = game.board().path(RED);
        var bluePath = game.board().path(BLUE);
        var greenPath = game.board().path(GREEN);
        int first = IntStream.range(6, redPath.size() - 14)
                .filter(i -> bluePath.contains(redPath.get(i)) && greenPath.contains(redPath.get(i + 2)))
                .findFirst().orElseThrow();
        var mover = game.findPiece("red-0");
        mover.place(game.board(), first - 2);
        game.current().pieces().subList(1, 4).forEach(p -> p.place(game.board(), redPath.size() - 1));
        var blueBlock = game.findPlayer(BLUE).pieces().subList(0, 2);
        var greenBlock = game.findPlayer(GREEN).pieces().subList(0, 2);
        blueBlock.forEach(p -> p.place(game.board(), bluePath.indexOf(redPath.get(first))));
        greenBlock.forEach(p -> p.place(game.board(), greenPath.indexOf(redPath.get(first + 2))));

        engine.roll(game, dice(6));
        assertEquals(Set.of(mover.id()), game.legalPieceIds());
        assertEquals(1, engine.move(game, mover.id()).steps());
        assertEquals(first - 1, mover.pathIndex());
        assertEquals(Set.of(redPath.get(first), redPath.get(first + 2)), GameEngine.opponentDoubleBlocks(game, RED));
        assertEquals(1, game.pendingExtraRolls());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void captureAndNonterminalFinishDoNotAwardAdditionalRolls(Difficulty difficulty) {
        var capture = engine.start(difficulty, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
        var red = capture.board().path(RED);
        var blue = capture.board().path(BLUE);
        int landing = IntStream.range(4, red.size() - 8)
                .filter(i -> blue.contains(red.get(i)) && !capture.board().isSafe(red.get(i)))
                .findFirst().orElseThrow();
        var victim = capture.findPiece("blue-0");
        capture.findPiece("red-0").place(capture.board(), landing - 1);
        victim.place(capture.board(), blue.indexOf(red.get(landing)));
        engine.roll(capture, dice(1));
        assertEquals(1, engine.move(capture, "red-0").captures().size());
        assertEquals(Piece.State.CASTLE, victim.state());
        assertEquals(0, capture.pendingExtraRolls());

        var finish = engine.start(difficulty, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
        var finisher = finish.findPiece("red-0");
        finisher.place(finish.board(), finish.board().path(RED).size() - 2);
        engine.roll(finish, dice(1));
        assertTrue(engine.move(finish, finisher.id()).finished());
        assertEquals(1, finish.current().finishedCount());
        assertTrue(finish.ranking().isEmpty());
        assertEquals(0, finish.pendingExtraRolls());
        engine.completeMove(finish);
        assertEquals(BLUE, finish.current().color());
    }

    private static Random dice(int face) {
        return new Random() {
            boolean first = true;
            @Override public int nextInt(int bound) {
                int value = first ? face - 1 : 1;
                first = false;
                return value;
            }
        };
    }
}
