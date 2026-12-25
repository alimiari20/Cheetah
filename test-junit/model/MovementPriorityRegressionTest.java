package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

class MovementPriorityRegressionTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void sixOffersBothCastleExitAndPartialMovementAndEitherPreservesTheBonus(Difficulty difficulty) {
        for (String selection : List.of("red-0", "red-1")) {
            var game = game(difficulty, RED);
            var board = game.board();
            int block = placeMovementBlock(game, 2, true);
            int turn = game.turn();
            assertEquals(6, engine.roll(game, dice(6)).movement());
            var legal = Set.of("red-0", "red-1", "red-2", "red-3");
            assertEquals(legal, game.legalPieceIds());
            assertEquals(1, game.pendingExtraRolls());

            var before = snapshot(game);
            for (var level : List.of(AiLevel.EASY, AiLevel.MEDIUM, AiLevel.HARD)) {
                assertTrue(legal.contains(AiMoveStrategy.forLevel(level).choose(engine, game, new Random(7))));
            }
            var easy = AiMoveStrategy.forLevel(AiLevel.EASY);
            var easyChoices = IntStream.range(0, legal.size())
                    .mapToObj(index -> easy.choose(engine, game, new Random() {
                        @Override public int nextInt(int bound) { return index; }
                    }))
                    .collect(java.util.stream.Collectors.toSet());
            assertEquals(legal, easyChoices);
            assertEquals(before, snapshot(game), "AI selection must be read-only");

            var move = engine.move(game, selection);
            boolean partial = selection.equals("red-0");
            assertEquals(partial ? board.path(RED).get(block - 1) : board.start(RED), move.squareId());
            assertEquals(partial ? 1 : 0, move.steps());
            assertEquals(partial ? block - 1 : block - 2, game.findPiece("red-0").pathIndex());
            assertEquals(partial ? -1 : 0, game.findPiece("red-1").pathIndex());
            assertEquals(board.path(RED).get(block), game.findPiece("blue-0").squareId(board));
            assertEquals(board.path(RED).get(block), game.findPiece("blue-1").squareId(board));
            assertEquals(1, game.pendingExtraRolls());
            engine.completeMove(game);
            assertEquals(RED, game.current().color());
            assertEquals(turn, game.turn());
            assertEquals(GameSession.Phase.ROLL, game.phase());
            assertEquals(0, game.pendingExtraRolls(), "The queued bonus is now the available roll");
        }
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void sixOffersMultipleCastleAndPartialTargets(Difficulty difficulty) {
        var game = game(difficulty, RED);
        int block = placeMovementBlock(game, 2, false);
        game.findPiece("red-1").place(game.board(), block - 3);

        engine.roll(game, dice(6));
        assertEquals(Set.of("red-0", "red-1", "red-2", "red-3"), game.legalPieceIds());
        assertEquals(2, engine.move(game, "red-1").steps());
        assertEquals(block - 1, game.findPiece("red-1").pathIndex());
    }

    /** A surprise UltraBoost roll gives the same choice, with any multiplier that moves the piece. */
    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"MEDIUM", "HARD"})
    void ultraBoostSixWithALargeMultiplierOffersTheSameChoice(Difficulty difficulty) {
        for (String selection : List.of("red-0", "red-1")) {
            var game = game(difficulty, RED);
            int block = placeMovementBlock(game, 2, true);
            game.scheduleUltraBoost();
            var die = engine.roll(game, dice(6, 4));
            assertTrue(die.ultraBoost());
            assertEquals(18, die.movement());
            assertEquals(Set.of("red-0", "red-1", "red-2", "red-3"), game.legalPieceIds());
            engine.move(game, selection);
            assertEquals(selection.equals("red-0") ? block - 1 : block - 2, game.findPiece("red-0").pathIndex());
            assertEquals(selection.equals("red-1") ? 0 : -1, game.findPiece("red-1").pathIndex());
            assertEquals(1, game.pendingExtraRolls());
        }
    }

    /** With a zero multiplier the stuck piece cannot move at all, so only the castle exit is offered. */
    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"MEDIUM", "HARD"})
    void zeroMultiplierSixOffersOnlyTheCastleExit(Difficulty difficulty) {
        var game = game(difficulty, RED);
        placeMovementBlock(game, 2, false);
        assertEquals(0, engine.roll(game, dice(6, 1)).movement());
        assertEquals(Set.of("red-1", "red-2", "red-3"), game.legalPieceIds());
    }

    /** Every six without a legal move earns another roll; the third six in a row ends the turn. */
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void secondSixWithoutALegalMoveEarnsAnotherRollAndTheThirdEndsTheTurn(Difficulty difficulty) {
        for (int thirdRoll : List.of(1, 6)) {
            var game = game(difficulty, RED);
            String start = game.board().start(RED);
            place(game, "blue-0", BLUE, start);
            place(game, "blue-1", BLUE, start);
            int turn = game.turn();
            for (int six = 1; six <= 2; six++) {
                engine.roll(game, dice(6, 1));
                assertTrue(game.legalPieceIds().isEmpty());
                engine.pass(game);
                assertEquals(RED, game.current().color(), "Another roll after six number " + six);
                assertEquals(turn, game.turn());
                assertEquals(GameSession.Phase.ROLL, game.phase());
            }
            engine.roll(game, dice(thirdRoll, 1));
            if (thirdRoll != 6) engine.pass(game);
            assertEquals(BLUE, game.current().color());
            assertEquals(turn + 1, game.turn());
            assertEquals(0, game.pendingExtraRolls());
        }
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void fullOnBoardMoveStillExcludesPartialMovementOnSix(Difficulty difficulty) {
        var game = game(difficulty, RED);
        int block = placeMovementBlock(game, 2, false);
        game.findPiece("red-1").place(game.board(), block + 1);

        engine.roll(game, dice(6));
        assertEquals(Set.of("red-1", "red-2", "red-3"), game.legalPieceIds());
        var before = snapshot(game);
        assertThrows(IllegalArgumentException.class, () -> engine.move(game, "red-0"));
        assertEquals(before, snapshot(game));
        assertEquals(6, engine.move(game, "red-1").steps());
        assertEquals(block + 7, game.findPiece("red-1").pathIndex());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void blockedCastleLeavesOnlyThePositivePartialMove(Difficulty difficulty) {
        var game = game(difficulty, RED);
        int block = placeMovementBlock(game, 2, false);
        place(game, "blue-2", BLUE, game.board().start(RED));
        place(game, "blue-3", BLUE, game.board().start(RED));

        engine.roll(game, dice(6));
        assertEquals(Set.of("red-0"), game.legalPieceIds());
        assertEquals(1, engine.move(game, "red-0").steps());
        assertEquals(block - 1, game.findPiece("red-0").pathIndex());
        assertEquals(1, game.pendingExtraRolls());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void adjacentBlockDoesNotOfferAZeroDistanceMoveOnSix(Difficulty difficulty) {
        var game = game(difficulty, RED);
        int block = placeMovementBlock(game, 1, false);

        engine.roll(game, dice(6));
        assertEquals(Set.of("red-1", "red-2", "red-3"), game.legalPieceIds());
        var before = snapshot(game);
        assertThrows(IllegalArgumentException.class, () -> engine.move(game, "red-0"));
        assertEquals(before, snapshot(game));
        assertEquals(block - 1, game.findPiece("red-0").pathIndex());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void blockedStartRejectsEveryCastleExitButPreservesTheSixBonus(Difficulty difficulty) {
        var game = game(difficulty, RED);
        String start = game.board().start(RED);
        place(game, "blue-0", BLUE, start);
        place(game, "blue-1", BLUE, start);
        int turn = game.turn();
        engine.roll(game, dice(6));
        assertTrue(game.legalPieceIds().isEmpty());
        var before = snapshot(game);
        assertThrows(IllegalArgumentException.class, () -> engine.move(game, "red-0"));
        assertEquals(before, snapshot(game));

        engine.pass(game);
        assertEquals(RED, game.current().color());
        assertEquals(turn, game.turn());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        engine.roll(game, dice(1));
        assertTrue(game.legalPieceIds().isEmpty());
        engine.pass(game);
        assertEquals(BLUE, game.current().color());
        assertEquals(turn + 1, game.turn());
        assertEquals(start, game.findPiece("blue-0").squareId(game.board()));
        assertEquals(start, game.findPiece("blue-1").squareId(game.board()));
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3})
    void startingDoubleBlockForbidsLandingAndPassingWhenOnlyAPartialMoveExists(int roll) {
        var game = startingBlock(RED, false);
        var board = game.board();
        int block = board.path(RED).indexOf(board.start(BLUE));
        engine.roll(game, dice(roll));
        assertEquals(Set.of("red-0"), game.legalPieceIds());
        assertEquals(1, engine.move(game, "red-0").steps());
        assertEquals(block - 1, game.findPiece("red-0").pathIndex());
        assertEquals(board.start(BLUE), game.findPiece("blue-0").squareId(board));
        assertEquals(board.start(BLUE), game.findPiece("blue-1").squareId(board));
    }

    @Test
    void backwardThreeStopsBeforeAnOpponentsStartingDoubleBlock() {
        var game = startingBlock(RED, false);
        var board = game.board();
        var path = board.path(RED);
        int block = path.indexOf(board.start(BLUE));
        game.findPiece("red-0").place(board, block + 1);
        SurpriseFixture.mark(game, path.get(block + 2), "surprise", "");

        engine.roll(game, dice(1));
        engine.move(game, "red-0");
        var effect = engine.applySurprise(game, "red-0", SurpriseOutcome.BACKWARD_THREE, dice(1));

        assertEquals(path.get(block + 1), effect.landingSquare());
        assertEquals(block + 1, game.findPiece("red-0").pathIndex());
        assertEquals(board.start(BLUE), game.findPiece("blue-0").squareId(game.board()));
        assertEquals(board.start(BLUE), game.findPiece("blue-1").squareId(game.board()));
        engine.completeMove(game);
        assertEquals(BLUE, game.current().color());
    }

    @Test
    void blockingOwnerCanLandOnItsBlockAndDepartureBreaksATwoPieceBlock() {
        var landing = startingBlock(RED, true);
        var board = landing.board();
        String start = board.start(BLUE);
        engine.roll(landing, dice(2));
        assertTrue(landing.legalPieceIds().contains("red-0"));
        assertEquals(start, engine.move(landing, "red-0").squareId());
        assertEquals(3, landing.current().pieces().stream().filter(p -> start.equals(p.squareId(board))).count());

        var departure = startingBlock(RED, true);
        engine.roll(departure, dice(1));
        assertTrue(engine.move(departure, "red-1").captures().isEmpty());
        assertFalse(GameEngine.opponentDoubleBlocks(departure, BLUE).contains(start));
        engine.completeMove(departure);
        engine.roll(departure, dice(6));
        assertTrue(departure.legalPieceIds().contains("blue-0"));
        assertTrue(engine.move(departure, "blue-0").captures().isEmpty());
        assertEquals(start, departure.findPiece("blue-0").squareId(departure.board()));
        assertEquals(start, departure.findPiece("red-2").squareId(departure.board()));
    }

    @Test
    void opponentCanLeaveAProtectedStartSharedWithADoubleBlock() {
        var game = startingBlock(BLUE, true);
        var board = game.board();
        String start = board.start(BLUE);
        place(game, "blue-0", BLUE, start);
        assertTrue(GameEngine.opponentDoubleBlocks(game, BLUE).contains(start));

        engine.roll(game, dice(1));
        assertTrue(game.legalPieceIds().contains("blue-0"));
        var departure = engine.move(game, "blue-0");
        assertEquals(board.path(BLUE).get(1), departure.squareId());
        assertTrue(departure.captures().isEmpty());
        assertEquals(start, game.findPiece("red-1").squareId(board));
        assertEquals(start, game.findPiece("red-2").squareId(board));
        assertTrue(GameEngine.opponentDoubleBlocks(game, BLUE).contains(start));
    }

    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"EASY"}, mode = EnumSource.Mode.EXCLUDE)
    void protectedSurpriseLandingCoexistsAndActivatesExactlyOnce(Difficulty difficulty) {
        var game = game(difficulty, RED);
        var board = game.board();
        var path = board.path(RED);
        int target = IntStream.range(3, path.size() - 8)
                .filter(i -> board.path(BLUE).contains(path.get(i)))
                .filter(i -> "surprise".equals(board.cell(path.get(i)).symbol()))
                .findFirst().orElseThrow();
        String square = path.get(target);
        assertTrue(board.isSafe(square));
        place(game, "red-0", RED, path.get(target - 1));
        place(game, "blue-0", BLUE, square);
        engine.roll(game, dice(1));
        assertTrue(engine.move(game, "red-0").captures().isEmpty());
        assertEquals(square, game.findPiece("red-0").squareId(board));
        assertEquals(square, game.findPiece("blue-0").squareId(board));

        engine.applySurprise(game, "red-0", SurpriseOutcome.ULTRABOOST, dice(1));
        assertTrue(game.isUltraNextRoll());
        var before = snapshot(game);
        assertThrows(IllegalStateException.class,
                () -> engine.applySurprise(game, "red-0", SurpriseOutcome.RETURN_TO_CASTLE, dice(1)));
        assertEquals(before, snapshot(game));
        engine.completeMove(game);
        assertEquals(RED, game.current().color());
        assertTrue(engine.roll(game, dice(1)).ultraBoost());
        assertEquals(square, game.findPiece("blue-0").squareId(board));
    }

    private GameSession startingBlock(PlayerColor current, boolean redOwnsBlock) {
        var game = game(Difficulty.EASY, current);
        var board = game.board();
        String start = board.start(BLUE);
        int index = board.path(RED).indexOf(start);
        place(game, "red-0", RED, board.path(RED).get(index - 2));
        if (redOwnsBlock) {
            place(game, "red-1", RED, start);
            place(game, "red-2", RED, start);
        } else {
            place(game, "blue-0", BLUE, start);
            place(game, "blue-1", BLUE, start);
        }
        return game;
    }

    private static int placeMovementBlock(GameSession game, int distance, boolean ordinaryLanding) {
        var board = game.board();
        var route = board.path(RED);
        var opponentRoute = board.path(BLUE);
        int block = IntStream.range(5, route.size() - 8)
                .filter(i -> opponentRoute.contains(route.get(i)))
                .filter(i -> !board.isHome(RED, route.get(i - 1)))
                .filter(i -> !ordinaryLanding
                        || !List.of("question", "surprise").contains(board.cell(route.get(i - 1)).symbol()))
                .findFirst().orElseThrow();
        place(game, "red-0", RED, route.get(block - distance));
        place(game, "blue-0", BLUE, route.get(block));
        place(game, "blue-1", BLUE, route.get(block));
        return block;
    }

    private GameSession game(Difficulty difficulty, PlayerColor current) {
        return engine.start(difficulty, List.of("Red", "Blue"), current == RED ? 0 : 1, List.of(RED, BLUE));
    }

    private static void place(GameSession game, String id, PlayerColor color, String square) {
        int index = game.board().path(color).indexOf(square);
        assertTrue(index >= 0, "Square must be reachable by " + id);
        game.findPiece(id).place(game.board(), index);
    }

    private static Random dice(int face) {
        return dice(face, 2);
    }

    private static Random dice(int face, int special) {
        return new Random() {
            private int draws;
            @Override public int nextInt(int bound) {
                return (draws++ == 0 ? face : special) - 1;
            }
        };
    }

    private static List<?> snapshot(GameSession game) {
        return List.of(game.currentIndex(), game.turn(), game.phase(), game.dice(),
                game.pendingExtraRolls(), game.consecutiveSixes(), game.isUltraNextRoll(),
                Set.copyOf(game.legalPieceIds()), List.copyOf(game.events()), List.copyOf(game.ranking()),
                game.players().stream().flatMap(p -> p.pieces().stream()).map(Piece::pathIndex).toList());
    }
}
