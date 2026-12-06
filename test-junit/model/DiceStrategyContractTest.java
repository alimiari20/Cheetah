package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static model.PlayerColor.BLUE;
import static model.PlayerColor.RED;
import static org.junit.jupiter.api.Assertions.*;

class DiceStrategyContractTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void concreteStrategiesAreStatelessWhenInterleavedAndReused(Difficulty difficulty) {
        DiceStrategy strategy = DiceStrategies.forDifficulty(difficulty);
        var minimum = new DiceRoll(1, 1, difficulty == Difficulty.EASY ? 1 : 0,
                difficulty == Difficulty.EASY ? 1 : 0, difficulty == Difficulty.HARD);
        var maximum = switch (difficulty) {
            case EASY -> new DiceRoll(6, 1, 1, 6, false);
            case MEDIUM -> new DiceRoll(6, 3, 2, 12, false);
            case HARD -> new DiceRoll(6, 6, 5, 30, true);
        };
        assertEquals(minimum, strategy.roll(draws(difficulty, 0, 0)));
        assertEquals(maximum, strategy.roll(draws(difficulty, 5, maximum.special() - 1)));
        assertThrows(NullPointerException.class, () -> strategy.roll(null));
        assertEquals(minimum, strategy.roll(draws(difficulty, 0, 0)));
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void pendingAwardDoesNotLeakIntoDifferentGameOrNextPlayersOrdinaryRoll(Difficulty difficulty) {
        var owner = game(difficulty);
        owner.findPiece("red-0").place(owner.board(), 8);
        SurpriseFixture.apply(engine, owner, "red-0", SurpriseOutcome.ULTRABOOST, draws(difficulty, 0, 0));
        engine.completeMove(owner);
        assertTrue(owner.isUltraNextRoll());

        var otherMode = Difficulty.values()[(difficulty.ordinal() + 1) % Difficulty.values().length];
        var independent = game(otherMode);
        var other = engine.roll(independent, draws(otherMode, 0, 0));
        assertEquals(otherMode == Difficulty.HARD, other.ultraBoost());
        assertFalse(independent.isSurpriseRollInProgress());
        engine.pass(independent);
        assertEquals(BLUE, independent.current().color());
        assertTrue(owner.isUltraNextRoll());
        assertNull(owner.dice());
        assertEquals(RED, owner.current().color());

        assertEquals(new DiceRoll(1, 1, 0, 0, true), engine.roll(owner, draws(Difficulty.HARD, 0, 0)));
        assertTrue(owner.isSurpriseRollInProgress());
        assertFalse(owner.isUltraNextRoll());
        engine.pass(owner);
        assertEquals(BLUE, owner.current().color());
        assertFalse(owner.isSurpriseRollInProgress());
        assertEquals(difficulty == Difficulty.HARD, engine.roll(owner, draws(difficulty, 0, 0)).ultraBoost());
        assertFalse(owner.isSurpriseRollInProgress());
    }

    @Test
    void alternativeImplementationUsesTheSameInterfaceAndSharedPieceRule() {
        var game = game(Difficulty.EASY);
        var track = game.findPiece("red-0");
        var home = game.findPiece("red-1");
        track.place(game.board(), 4);
        home.place(game.board(), game.board().path(RED).size() - 2);
        assertEquals(Piece.State.HOME, home.state());
        DiceStrategy alternative = random -> new DiceRoll(random.nextInt(6) + 1, 4, 3, 6, true);
        var outcome = alternative.roll(draws(Difficulty.EASY, 1, 0));
        assertEquals(2, outcome.regular());
        assertEquals(6, alternative.stepsFor(track, outcome));
        assertEquals(2, alternative.stepsFor(home, outcome));
    }

    @Test
    void nullRandomRejectedBeforeSessionMutationAndRetryRemainsLegal() {
        var game = game(Difficulty.MEDIUM);
        var history = List.copyOf(game.events());
        assertThrows(NullPointerException.class, () -> engine.roll(game, null));
        assertEquals(history, game.events());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertEquals(RED, game.current().color());
        assertEquals(0, game.pendingExtraRolls());
        assertEquals(0, game.consecutiveSixes());
        assertNull(game.dice());
        assertEquals(new DiceRoll(6, 1, 0, 0, false), engine.roll(game, draws(Difficulty.MEDIUM, 5, 0)));
        assertEquals(1, game.pendingExtraRolls());
    }

    private GameSession game(Difficulty mode) {
        return engine.start(mode, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
    }

    private Random draws(Difficulty mode, int regular, int special) {
        int[] bounds = mode == Difficulty.EASY ? new int[]{6} : new int[]{6, mode.specialSides()};
        return new Random() {
            int index;
            @Override public int nextInt(int bound) {
                assertTrue(index < bounds.length, () -> "Unexpected draw: " + Arrays.toString(bounds));
                assertEquals(bounds[index], bound);
                return index++ == 0 ? regular : special;
            }
        };
    }
}
