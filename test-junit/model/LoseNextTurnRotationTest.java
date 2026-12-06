package model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Random;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

class LoseNextTurnRotationTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @CsvSource({"2,1", "2,2", "2,3", "3,1", "3,2", "3,3", "4,1", "4,2", "4,3"})
    void stagedRepeatedPenaltiesSkipOnlyTheAffectedPlayersNextRegularTurn(int players, int penalties) {
        var roster = List.of(RED, GREEN, YELLOW, BLUE);
        var colors = players == 2 ? List.of(RED, BLUE)
                : players == 3 ? List.of(RED, GREEN, BLUE) : roster;
        var game = game(colors);
        var mover = game.findPiece("red-0");
        mover.place(game.board(), 8);
        for (int i = 0; i < penalties; i++) {
            // Distinct arrivals, with no bonus available. This characterizes the
            // approved coalescing policy without inventing another gameplay path.
            SurpriseFixture.apply(engine, game, mover.id(), SurpriseOutcome.LOSE_NEXT_TURN, face(1));
            assertTrue(game.hasSkippedTurn(RED));
            assertEquals(0, game.pendingExtraRolls());
            assertEquals(0, game.consecutiveSixes());
            colors.stream().filter(color -> color != RED)
                    .forEach(color -> assertFalse(game.hasSkippedTurn(color)));
        }

        engine.completeMove(game);
        for (int cycle = 0; cycle < 2; cycle++) {
            for (var color : colors.subList(1, colors.size())) {
                assertEquals(color, game.current().color());
                passWithoutMove(game);
            }
        }
        assertEquals(RED, game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertFalse(game.hasSkippedTurn(RED));
        assertEquals(1 + 2 * (players - 1) + 1, game.turn());
        assertEquals(1, game.events().stream().filter(e -> e.contains("Red forfeits their turn")).count());
        engine.roll(game, face(6));
        assertTrue(game.legalPieceIds().contains("red-1"));
        assertEquals(1, game.pendingExtraRolls());
        assertEquals(1, game.consecutiveSixes());
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 4})
    void penaltiesForDifferentPlayersAreConsumedIndependently(int players) {
        var colors = players == 3 ? List.of(RED, GREEN, BLUE) : List.of(RED, GREEN, YELLOW, BLUE);
        var game = game(colors);
        for (String target : List.of("green-0", "blue-0")) {
            var piece = game.findPiece(target);
            piece.place(game.board(), 8);
            engine.beginOpponentEffect(game, target);
            SurpriseFixture.apply(engine, game, target, SurpriseOutcome.LOSE_NEXT_TURN, face(1));
            engine.finishOpponentEffect(game);
        }
        assertFalse(game.hasSkippedTurn(RED));
        assertTrue(game.hasSkippedTurn(GREEN));
        assertTrue(game.hasSkippedTurn(BLUE));
        assertFalse(game.hasSkippedTurn(YELLOW));

        passWithoutMove(game);
        if (players == 4) {
            assertEquals(YELLOW, game.current().color());
            assertFalse(game.hasSkippedTurn(GREEN));
            assertTrue(game.hasSkippedTurn(BLUE));
            passWithoutMove(game);
        }
        assertEquals(RED, game.current().color());
        assertFalse(game.hasSkippedTurn(GREEN));
        assertFalse(game.hasSkippedTurn(BLUE));
        passWithoutMove(game);
        assertEquals(GREEN, game.current().color());
        passWithoutMove(game);
        if (players == 4) {
            assertEquals(YELLOW, game.current().color());
            passWithoutMove(game);
        }
        assertEquals(BLUE, game.current().color());
        assertEquals(2, game.events().stream().filter(e -> e.contains("forfeits their turn")).count());
    }

    private GameSession game(List<PlayerColor> colors) {
        return engine.start(Difficulty.MEDIUM, colors.stream().map(PlayerColor::label).toList(), 0, colors);
    }

    private void passWithoutMove(GameSession game) {
        engine.roll(game, face(1));
        assertTrue(game.legalPieceIds().isEmpty());
        engine.pass(game);
    }

    private static Random face(int regular) {
        return new Random() {
            boolean first = true;
            @Override public int nextInt(int bound) {
                assertEquals(first ? 6 : 3, bound);
                if (!first) return 0;
                first = false;
                return regular - 1;
            }
        };
    }
}
