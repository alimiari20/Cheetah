package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.Arguments;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Stream;

import static model.PlayerColor.BLUE;
import static model.PlayerColor.RED;
import static org.junit.jupiter.api.Assertions.*;

class DicePolicyRefinementTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void distributionPreservesFaceOrderMultiplicitiesAndActualDraws(Difficulty mode) {
        var strategy = DiceStrategies.forDifficulty(mode);
        var profile = strategy.profile();
        int sides = specialSides(mode);
        assertEquals(sides != 1, profile.hasSpecialDie());
        assertEquals(mode == Difficulty.HARD, profile.isUltraBoost());
        assertEquals(6 * sides, profile.outcomes().size());
        int[] counts = new int[31];
        for (int regular = 1; regular <= 6; regular++) {
            for (int special = 1; special <= sides; special++) {
                int multiplier = sides == 1 ? 1 : special - 1;
                int movement = regular * multiplier;
                var expected = new DiceRoll(regular, special, multiplier, movement, mode == Difficulty.HARD);
                var random = new Faces(regular, special, sides);
                assertEquals(expected, strategy.roll(random));
                assertEquals(sides == 1 ? 1 : 2, random.draws);
                assertEquals(expected, profile.outcomes().get((regular - 1) * sides + special - 1));
                counts[movement]++;
            }
        }
        assertEquals(sides == 1 ? 0 : 6, counts[0]);
        assertEquals(1, counts[sides == 1 ? 6 : 6 * (sides - 1)]);
        for (int movement = 0; movement < counts.length; movement++) {
            int distance = movement;
            assertEquals(counts[distance], profile.outcomes().stream().filter(r -> r.movement() == distance).count());
        }
        assertThrows(UnsupportedOperationException.class, () -> profile.outcomes().clear());
    }

    @Test
    void hardForecastOnMediumCountsEquivalentDistancesWithoutConsumingRandomnessOrChangingState() throws Exception {
        var game = engine.start(Difficulty.MEDIUM, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
        game.findPiece("red-0").place(game.board(), 7);
        var opponent = game.findPlayer(BLUE);
        opponent.pieces().get(0).place(game.board(), 10);
        String square = game.board().path(BLUE).get(12);
        engine.roll(game, new Faces(6, 2, 3));
        var events = List.copyOf(game.events());
        var legal = List.copyOf(game.legalPieceIds());
        var dice = game.dice();
        var positions = game.players().stream().flatMap(p -> p.pieces().stream()).map(Piece::pathIndex).toList();

        var threat = AiMoveStrategy.class.getDeclaredMethod(
                "threat", GameSession.class, Player.class, String.class, boolean.class);
        threat.setAccessible(true);
        // Medium reaches distance two with (regular=2, multiplier=1) or (regular=1, multiplier=2).
        assertEquals(2.0 / 18, (double) threat.invoke(null, game, opponent, square, true));
        var choice = AiMoveStrategy.forLevel(AiLevel.HARD).choose(engine, game, new Random() {
            @Override protected int next(int bits) {
                throw new AssertionError("Hard forecasting must not take a random draw");
            }
        });
        assertTrue(legal.contains(choice));
        assertSame(dice, game.dice());
        assertEquals(legal, List.copyOf(game.legalPieceIds()));
        assertEquals(events, game.events());
        assertEquals(positions, game.players().stream().flatMap(p -> p.pieces().stream()).map(Piece::pathIndex).toList());
        assertEquals(RED, game.current().color());
        assertEquals(GameSession.Phase.SELECT_PIECE, game.phase());
        assertEquals(1, game.consecutiveSixes());
        assertEquals(1, game.pendingExtraRolls());
    }

    static Stream<Arguments> sessions() {
        return Arrays.stream(Difficulty.values()).flatMap(first ->
                Arrays.stream(Difficulty.values()).map(second -> Arguments.of(first, second)));
    }

    @ParameterizedTest
    @MethodSource("sessions")
    void replacementSessionDoesNotInheritAwardStreakOrSuspendedRoll(Difficulty first, Difficulty second) {
        var original = engine.start(first, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
        int sides = specialSides(first);
        engine.roll(original, new Faces(6, 1, sides));
        engine.move(original, "red-0");
        SurpriseFixture.apply(engine, original, "red-0", SurpriseOutcome.ULTRABOOST, new Random(1));
        assertEquals(1, original.consecutiveSixes());
        assertEquals(1, original.pendingExtraRolls());
        assertTrue(original.isUltraNextRoll());
        engine.beginOpponentEffect(original, "blue-0");
        assertEquals(1, original.temporaryEffectDepth());
        assertFalse(original.isUltraNextRoll());

        var fresh = engine.start(second, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
        assertEquals(0, fresh.pendingExtraRolls());
        assertEquals(0, fresh.temporaryEffectDepth());
        assertEquals(0, fresh.consecutiveSixes());
        assertEquals(1, fresh.turn());
        assertNull(fresh.dice());
        assertFalse(fresh.isUltraNextRoll());
        assertSame(DiceStrategies.forDifficulty(second).profile(), GameEngine.nextDiceStrategy(fresh).profile());
        var roll = engine.roll(fresh, new Faces(6, 1, specialSides(second)));
        assertEquals(second == Difficulty.HARD, roll.ultraBoost());
        assertFalse(fresh.isSurpriseRollInProgress());
        assertEquals(1, fresh.consecutiveSixes());
        assertEquals(Set.of("red-0", "red-1", "red-2", "red-3"), fresh.legalPieceIds());
        for (AiLevel level : List.of(AiLevel.EASY, AiLevel.MEDIUM, AiLevel.HARD)) {
            assertTrue(fresh.legalPieceIds().contains(AiMoveStrategy.forLevel(level).choose(engine, fresh, new Random(4))));
        }
        engine.finishOpponentEffect(original);
        assertEquals(RED, original.current().color());
        assertTrue(original.isUltraNextRoll());
        assertEquals(1, original.pendingExtraRolls());
        assertEquals(1, original.consecutiveSixes());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void everyRouteOriginUsesCorrectDiceDistancesAndNearestLegalBlock(Difficulty mode) {
        Board board = engine.start(mode, List.of("Red", "Blue"), 0, List.of(RED, BLUE)).board();
        int sides = specialSides(mode);
        for (var color : PlayerColor.values()) {
            var route = board.path(color);
            int finish = route.size() - 1;
            var opponent = Arrays.stream(PlayerColor.values()).filter(c -> c != color).findFirst().orElseThrow();
            var opponentRoute = board.path(opponent);
            int homeEntry = route.size() - board.home(color).size();
            for (int origin = 0; origin < finish; origin++) {
                for (int regular = 1; regular <= 6; regular++) {
                    for (int special = 1; special <= sides; special++) {
                        int steps = origin >= homeEntry || sides == 1 ? regular : regular * (special - 1);
                        String context = mode.name() + "/" + color + "/" + origin + "/" + regular + "/" + special;
                        verifyMove(board, color, opponent, origin, -1, regular, special,
                                steps > 0 && origin + steps <= finish ? steps : 0, context);
                        if (steps <= 0 || origin + steps > finish) continue;
                        for (int offset : steps == 1 ? new int[]{1} : new int[]{1, steps}) {
                            int block = opponentRoute.indexOf(route.get(origin + offset));
                            if (block >= 0 && block < opponentRoute.size() - 1) {
                                verifyMove(board, color, opponent, origin, block, regular, special, offset - 1, context);
                            }
                        }
                    }
                }
            }
        }
    }

    private void verifyMove(Board board, PlayerColor color, PlayerColor opponent, int origin, int block,
                            int regular, int special, int expected, String context) {
        var current = new Player("Current", color);
        var other = new Player("Opponent", opponent);
        var game = new GameSession(board, List.of(current, other));
        var piece = current.pieces().get(0);
        piece.place(board, origin);
        for (Piece finished : current.pieces().subList(1, 4)) {
            finished.place(board, board.path(color).size() - 1);
        }
        if (block >= 0) {
            other.pieces().get(0).place(board, block);
            other.pieces().get(1).place(board, block);
        }
        engine.roll(game, new Faces(regular, special, specialSides(board.difficulty())));
        assertEquals(expected > 0 ? Set.of(piece.id()) : Set.of(), game.legalPieceIds(), context);
        if (expected > 0) {
            assertEquals(expected, engine.move(game, piece.id()).steps(), context);
            assertEquals(origin + expected, piece.pathIndex(), context);
        } else {
            assertEquals(origin, piece.pathIndex(), context);
        }
    }

    private static int specialSides(Difficulty mode) {
        return switch (mode) {
            case EASY -> 1;
            case MEDIUM -> 3;
            case HARD -> 6;
        };
    }

    private static final class Faces extends Random {
        private final int regular;
        private final int special;
        private final int sides;
        private int draws;

        Faces(int regular, int special, int sides) {
            this.regular = regular;
            this.special = special;
            this.sides = sides;
        }

        @Override public int nextInt(int bound) {
            if (draws++ == 0) {
                assertEquals(6, bound);
                return regular - 1;
            }
            assertEquals(2, draws);
            assertTrue(sides > 1);
            assertEquals(sides, bound);
            return special - 1;
        }
    }
}
