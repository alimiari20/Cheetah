package model;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class AliUS8Test {
    private GameEngine engine;

    @BeforeEach
    void createEngine() {
        engine = new GameEngine(new BoardRepository());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6})
    void normalDieProducesEachFace(int face) {
        assertEquals(face, new EasyDiceStrategy().roll(new FixedDice(face - 1)).regular());
    }

    @ParameterizedTest
    @CsvSource({"EASY, EasyDiceStrategy", "MEDIUM, BoostDiceStrategy", "HARD, UltraBoostDiceStrategy"})
    void strategiesMatchDifficulty(Difficulty difficulty, String strategy) {
        assertEquals(strategy, DiceStrategies.forDifficulty(difficulty).getClass().getSimpleName());
    }

    @Test
    void easyUsesOnlyTheNormalDie() {
        DiceRoll roll = new EasyDiceStrategy().roll(new FixedDice(5));

        assertEquals(6, roll.regular());
        assertEquals(1, roll.special());
        assertEquals(6, roll.movement());
        assertFalse(roll.ultraBoost());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void boostFacesProduceExpectedMovement(int n) {
        DiceRoll roll = new BoostDiceStrategy().roll(new FixedDice(3, n - 1));

        assertEquals(4, roll.regular());
        assertEquals(n, roll.special());
        assertEquals(n - 1, roll.multiplier());
        assertEquals(4 * (n - 1), roll.movement());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6})
    void ultraBoostFacesProduceExpectedMovement(int n) {
        DiceRoll roll = new UltraBoostDiceStrategy().roll(new FixedDice(1, n - 1));

        assertEquals(2, roll.regular());
        assertEquals(n, roll.special());
        assertEquals(2 * (n - 1), roll.movement());
    }

    @Test
    void strategiesRequestTheCorrectDieBounds() {
        Counting rng = new Counting();
        new EasyDiceStrategy().roll(rng);
        assertEquals(List.of(6), rng.bounds);

        rng = new Counting();
        new BoostDiceStrategy().roll(rng);

        assertEquals(List.of(6, 3), rng.bounds);

        rng = new Counting();
        new UltraBoostDiceStrategy().roll(rng);

        assertEquals(List.of(6, 6), rng.bounds);
    }

    @Test
    void zeroMultiplierPreventsTrackMovement() {
        GameSession session = game(Difficulty.MEDIUM);
        Piece piece = piece(session, "red-0");
        piece.place(session.board(), 3);
        DiceRoll roll = engine.roll(session, new FixedDice(1, 0));

        assertEquals(0, roll.movement());
        assertTrue(session.legalPieceIds().isEmpty());

        int previous = piece.pathIndex();
        engine.pass(session);
        assertEquals(previous, piece.pathIndex());
    }

    @Test
    void zeroMultiplierAllowsHomeMovement() {
        GameSession session = game(Difficulty.HARD);
        Piece piece = piece(session, "red-0");
        int index = homeStart(session, PlayerColor.RED);
        piece.place(session.board(), index);

        engine.roll(session, new FixedDice(1, 0));

        assertEquals(0, session.dice().movement());
        assertTrue(session.legalPieceIds().contains(piece.id()));
        assertEquals(2, engine.stepsFor(session, piece));
        engine.move(session, piece.id());
        assertEquals(index + 2, piece.pathIndex());
    }

    @Test
    void trackAndHomeUseDifferentMovement() {
        GameSession session = game(Difficulty.HARD);
        Piece track = piece(session, "red-0");
        Piece home = piece(session, "red-1");

        track.place(session.board(), 1);
        home.place(session.board(), homeStart(session, PlayerColor.RED));

        engine.roll(session, new FixedDice(1, 3)); // d6 = 2, ultra N = 4, shared = 6, home = 2
        assertEquals(6, engine.stepsFor(session, track));
        assertEquals(2, engine.stepsFor(session, home));
        assertTrue(session.legalPieceIds().contains(track.id()));
        assertTrue(session.legalPieceIds().contains(home.id()));

        engine.move(session, home.id());
        assertEquals(homeStart(session, PlayerColor.RED) + 2, home.pathIndex());
    }

    @Test
    void exactHomeEntryUsesTheNormalDie() {
        GameSession session = game(Difficulty.HARD);
        Piece piece = piece(session, "red-0");

        piece.place(session.board(), session.board().path(piece.color()).size() - 2);

        engine.roll(session, new FixedDice(0, 5)); // d6 = 1; shared = 5, HOME = 1
        assertTrue(session.legalPieceIds().contains(piece.id()));

        engine.move(session, piece.id());
        assertEquals(Piece.State.FINISHED, piece.state());
    }

    @Test
    void homeOvershootUsesTheNormalDie() {
        GameSession session = game(Difficulty.HARD);
        Piece piece = piece(session, "red-0");

        piece.place(session.board(), session.board().path(piece.color()).size() - 2);

        engine.roll(session, new FixedDice(1, 0)); // normal 2; multiplier 0
        assertFalse(session.legalPieceIds().contains(piece.id()));
    }

    @Test
    void castleExitIgnoresTheMultiplier() {
        GameSession session = game(Difficulty.HARD);

        engine.roll(session, new FixedDice(5, 5)); // regular 6, Ultra 6, 30 shared steps
        engine.move(session, "red-0");
        assertEquals(0, piece(session, "red-0").pathIndex());
    }

    @Test
    void sixWithZeroMovementGrantsABonus() {
        GameSession session = game(Difficulty.MEDIUM);
        engine.roll(session, new FixedDice(5, 0));

        assertTrue(session.legalPieceIds().contains("red-0"));

        engine.move(session, "red-0");
        engine.completeMove(session);

        assertEquals(GameSession.Phase.ROLL, session.phase());
        assertEquals(PlayerColor.RED, session.current().color());
    }

    @Test
    void sixWithNoLegalMoveGrantsABonus() {
        GameSession session = game(Difficulty.EASY);
        int beforeFinish = session.board().path(PlayerColor.RED).size() - 2;
        for (Piece piece : session.current().pieces()) {
            piece.place(session.board(), beforeFinish);
        }

        engine.roll(session, new FixedDice(5));
        assertTrue(session.legalPieceIds().isEmpty());

        engine.pass(session);
        assertEquals(PlayerColor.RED, session.current().color());
        assertEquals(GameSession.Phase.ROLL, session.phase());
    }

    @Test
    void thirdSixCancelsTheMediumRoll() {
        GameSession session = game(Difficulty.MEDIUM);
        for (int i = 0; i < 2; i++) {
            engine.roll(session, new FixedDice(5, 0));
            engine.move(session, "red-" + i);
            engine.completeMove(session);
        }
        engine.roll(session, new FixedDice(5, 2));

        assertEquals(Piece.State.CASTLE, piece(session, "red-2").state());
        assertEquals(PlayerColor.GREEN, session.current().color());
        assertEquals(0, session.consecutiveSixes());
    }

    @Test
    void thirdSixCancelsTheHardRoll() {
        GameSession session = game(Difficulty.HARD);
        for (int i = 0; i < 2; i++) {
            engine.roll(session, new FixedDice(5, 2));
            engine.move(session, "red-" + i);
            engine.completeMove(session);
        }
        engine.roll(session, new FixedDice(5, 0));

        assertEquals(Piece.State.CASTLE, piece(session, "red-2").state());
        assertEquals(PlayerColor.GREEN, session.current().color());
    }

    @Test
    void surpriseUltraBoostPrecedesTheQueuedBonus() {
        GameSession session = game(Difficulty.MEDIUM);

        engine.roll(session, new FixedDice(5, 2));
        engine.move(session, "red-0");

        assertEquals(1, session.pendingExtraRolls());

        SurpriseFixture.apply(engine, session, "red-0", SurpriseOutcome.ULTRABOOST, new FixedDice(0));

        engine.completeMove(session);

        assertEquals(1, session.pendingExtraRolls());
        assertTrue(session.isUltraNextRoll());
        DiceRoll ultra = engine.roll(session, new FixedDice(1, 5));

        assertTrue(ultra.ultraBoost());
        assertEquals(10, ultra.movement());
        assertEquals(1, session.consecutiveSixes()); // the special roll did not reset the earlier six
        engine.move(session, "red-0");
        engine.completeMove(session);

        assertEquals(GameSession.Phase.ROLL, session.phase());
        assertEquals(0, session.pendingExtraRolls());
        assertFalse(session.isUltraNextRoll());
        DiceRoll ordinary = engine.roll(session, new FixedDice(1, 1));

        assertFalse(ordinary.ultraBoost());
        assertEquals(2, ordinary.special());
    }

    @Test
    void surpriseSixAddsABonusWithoutIncreasingTheStreak() {
        GameSession session = game(Difficulty.EASY);

        engine.roll(session, new FixedDice(5));
        engine.move(session, "red-0");

        SurpriseFixture.apply(engine, session, "red-0", SurpriseOutcome.ULTRABOOST, new FixedDice(0));

        engine.completeMove(session);

        engine.roll(session, new FixedDice(5, 0)); // surprise 6, zero multiplier
        assertEquals(1, session.consecutiveSixes()); // original normal six only
        engine.move(session, "red-1");
        engine.completeMove(session);

        assertEquals(1, session.pendingExtraRolls()); // two pending, one consumed
        engine.roll(session, new FixedDice(5)); // second consecutive regular six, NOT third
        assertEquals(PlayerColor.RED, session.current().color());
        assertEquals(2, session.consecutiveSixes());
    }

    @Test
    void surpriseRollDoesNotResetTheStreak() {
        GameSession session = game(Difficulty.MEDIUM);

        engine.roll(session, new FixedDice(5, 2));
        engine.move(session, "red-0");

        SurpriseFixture.apply(engine, session, "red-0", SurpriseOutcome.ULTRABOOST, new FixedDice(0));

        engine.completeMove(session);

        engine.roll(session, new FixedDice(1, 0));
        engine.pass(session);

        assertEquals(1, session.consecutiveSixes());

        engine.roll(session, new FixedDice(5, 1)); // ordinary second 6
        assertEquals(2, session.consecutiveSixes());
    }

    @Test
    void zeroMovementLeavesThePieceInPlace() {
        GameSession session = game(Difficulty.HARD);
        Piece piece = piece(session, "red-0");
        piece.place(session.board(), 3);

        engine.roll(session, new FixedDice(2, 0));

        assertTrue(session.legalPieceIds().isEmpty());

        engine.pass(session);
        assertEquals(3, piece.pathIndex());
    }

    private static int homeStart(GameSession session, PlayerColor color) {
        return session.board().path(color).indexOf(session.board().home(color).get(0));
    }

    private static Piece piece(GameSession session, String id) {
        return session.findPiece(id);
    }

    private GameSession game(Difficulty difficulty) {
        return engine.start(difficulty, List.of("Ali", "Teammate"));
    }

    static final class FixedDice extends Random {
        private final int[] sequence;
        private int index;

        FixedDice(int... sequence) {
            this.sequence = sequence;
        }

        @Override
        public int nextInt(int bound) {
            int value = sequence[index++];
            assertTrue(value >= 0 && value < bound, "Fixture value outside requested die range");
            return value;
        }
    }

    private static final class Counting extends Random {
        private final List<Integer> bounds = new ArrayList<>();

        @Override
        public int nextInt(int bound) {
            bounds.add(bound);
            return 0;
        }
    }
}
