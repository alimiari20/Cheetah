package model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static model.PlayerColor.BLUE;
import static model.PlayerColor.RED;
import static org.junit.jupiter.api.Assertions.*;

class DiceStateMatrixTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    static Stream<Arguments> ordinaryDice() {
        return Arrays.stream(Difficulty.values()).flatMap(mode -> {
            int faces = switch (mode) {
                case EASY -> 1;
                case MEDIUM -> 3;
                case HARD -> 6;
            };
            return IntStream.rangeClosed(1, 6).boxed().flatMap(regular ->
                    IntStream.rangeClosed(1, faces).mapToObj(extra -> Arguments.of(mode, regular, extra)));
        });
    }

    @ParameterizedTest
    @MethodSource("ordinaryDice")
    void eachOrdinaryOutcomeResolvesCastleTrackGateAndHome(Difficulty mode, int regular, int extra) {
        int multiplier = mode == Difficulty.EASY ? 1 : extra - 1;
        int travel = regular * multiplier;

        var castle = game(mode);
        assertRoll(castle, regular, extra, multiplier);
        assertEquals(regular == 6 ? Set.of("red-0", "red-1", "red-2", "red-3") : Set.of(),
                castle.legalPieceIds());
        if (regular == 6) {
            assertEquals(castle.board().start(RED), engine.move(castle, "red-0").squareId());
            assertEquals(0, castle.findPiece("red-0").pathIndex());
        } else {
            assertPass(castle, regular);
        }

        var mixed = game(mode);
        int end = mixed.board().path(RED).size() - 1;
        mixed.findPiece("red-0").place(mixed.board(), 7);
        mixed.findPiece("red-1").place(mixed.board(), end - 3);
        mixed.findPiece("red-2").place(mixed.board(), end);
        mixed.findPiece("red-3").place(mixed.board(), end);
        assertRoll(mixed, regular, extra, multiplier);
        var expected = new java.util.HashSet<String>();
        if (travel != 0) expected.add("red-0");
        if (regular <= 3) expected.add("red-1");
        assertEquals(expected, mixed.legalPieceIds());
        if (expected.contains("red-1")) {
            var moved = engine.move(mixed, "red-1");
            assertEquals(regular, moved.steps(), "Home uses the standard die");
            assertEquals(end - 3 + regular, mixed.findPiece("red-1").pathIndex());
            assertEquals(regular == 3, moved.finished());
            assertEquals(7, mixed.findPiece("red-0").pathIndex());
        } else if (expected.contains("red-0")) {
            assertEquals(travel, engine.move(mixed, "red-0").steps());
            assertEquals(7 + travel, mixed.findPiece("red-0").pathIndex());
        } else {
            assertPass(mixed, regular);
        }

        var gate = game(mode);
        int homeLength = gate.board().home(RED).size();
        int beforeHome = end - homeLength;
        gate.findPiece("red-0").place(gate.board(), beforeHome);
        for (int i = 1; i < 4; i++) gate.findPiece("red-" + i).place(gate.board(), end);
        assertRoll(gate, regular, extra, multiplier);
        if (travel > 0 && travel <= homeLength) {
            assertEquals(Set.of("red-0"), gate.legalPieceIds());
            var moved = engine.move(gate, "red-0");
            assertEquals(travel, moved.steps(), "Crossing starts on the shared track");
            assertEquals(gate.board().home(RED).get(travel - 1), moved.squareId());
            assertEquals(travel == homeLength, moved.finished());
        } else {
            assertEquals(Set.of(), gate.legalPieceIds());
            assertPass(gate, regular);
            assertEquals(beforeHome, gate.findPiece("red-0").pathIndex());
        }
    }

    private GameSession game(Difficulty mode) {
        return engine.start(mode, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
    }

    private void assertRoll(GameSession game, int regular, int extra, int multiplier) {
        int[] bounds = switch (game.difficulty()) {
            case EASY -> new int[]{6};
            case MEDIUM -> new int[]{6, 3};
            case HARD -> new int[]{6, 6};
        };
        var random = new Random() {
            int draws;
            @Override public int nextInt(int bound) {
                assertTrue(draws < bounds.length, "Unexpected additional RNG draw");
                assertEquals(bounds[draws], bound);
                return (draws++ == 0 ? regular : extra) - 1;
            }
        };
        assertEquals(new DiceRoll(regular, extra, multiplier, regular * multiplier,
                game.difficulty() == Difficulty.HARD), engine.roll(game, random));
        assertEquals(bounds.length, random.draws);
        assertEquals(regular == 6 ? 1 : 0, game.pendingExtraRolls());
        assertEquals(regular == 6 ? 1 : 0, game.consecutiveSixes());
    }

    private void assertPass(GameSession game, int regular) {
        engine.pass(game);
        assertEquals(regular == 6 ? RED : BLUE, game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertEquals(0, game.pendingExtraRolls());
        assertEquals(regular == 6 ? 1 : 0, game.consecutiveSixes());
    }
}
