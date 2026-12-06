package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static model.PlayerColor.*;
import static model.SurpriseOutcome.*;
import static org.junit.jupiter.api.Assertions.*;

class SurpriseIntegrationRegressionTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"MEDIUM", "HARD"})
    void surpriseRollCannotBePassedWhileALegalMoveExists(Difficulty difficulty) {
        GameSession game = game(difficulty, 2);
        Piece red = game.findPiece("red-0");
        red.place(game.board(), 8);
        SurpriseFixture.apply(engine, game, red.id(), ULTRABOOST, dice());
        engine.completeMove(game);
        DiceRoll roll = engine.roll(game, dice(6, 1, 6, 1));
        assertTrue(roll.ultraBoost());
        assertEquals(java.util.Set.of(red.id()), game.legalPieceIds());
        int turn = game.turn();
        assertThrows(IllegalStateException.class, () -> engine.pass(game));
        assertEquals(GameSession.Phase.SELECT_PIECE, game.phase());
        assertEquals(RED, game.current().color());
        assertEquals(turn, game.turn());
        assertSame(roll, game.dice());
        assertEquals(8, red.pathIndex());
        assertEquals(2, engine.move(game, red.id()).steps());
        assertEquals(10, red.pathIndex());
    }

    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"MEDIUM", "HARD"})
    void backwardThreeFollowsTheRouteFromHomeLaneBackToTrack(Difficulty difficulty) {
        GameSession game = game(difficulty, 2);
        var board = game.board();
        var path = board.path(RED);
        int homeEntry = path.indexOf(board.home(RED).get(0));
        Piece red = game.findPiece("red-0");
        red.place(board, homeEntry + 1);
        assertEquals(Piece.State.HOME, red.state());
        var feedback = SurpriseFixture.apply(engine, game, red.id(), BACKWARD_THREE, dice());
        assertEquals(homeEntry - 2, red.pathIndex());
        assertEquals(path.get(homeEntry - 2), feedback.landingSquare());
        assertEquals(Piece.State.TRACK, red.state());
    }

    @Test
    void surpriseDrawMapsEveryInputAndRequestsBoundOneHundred() {
        List<SurpriseOutcome> expected = Stream.of(
                java.util.Collections.nCopies(10, DIRECT_FINISH),
                java.util.Collections.nCopies(10, OPPONENT_BACKWARD),
                java.util.Collections.nCopies(10, RETURN_TO_CASTLE),
                java.util.Collections.nCopies(30, BACKWARD_THREE),
                java.util.Collections.nCopies(30, LOSE_NEXT_TURN),
                java.util.Collections.nCopies(10, ULTRABOOST))
                .flatMap(List::stream).toList();
        IntStream.range(0, expected.size()).forEach(input ->
                assertEquals(expected.get(input), SurpriseOutcome.draw(dice(100, input)), "input " + input));
    }

    @ParameterizedTest
    @CsvSource({"MEDIUM,2", "MEDIUM,3", "MEDIUM,4", "HARD,2", "HARD,3", "HARD,4"})
    void loseNextTurnCancelsEarnedRollAndPreservesClockwiseTurns(Difficulty difficulty, int count) {
        GameSession game = game(difficulty, count);
        engine.roll(game, dice(6, 5, difficulty.specialSides(), 0));
        engine.move(game, "red-0");
        SurpriseFixture.apply(engine, game, "red-0", LOSE_NEXT_TURN, dice());
        assertEquals(0, game.pendingExtraRolls());
        assertFalse(game.hasSkippedTurn(RED));

        engine.completeMove(game);
        for (PlayerColor color : List.of(GREEN, YELLOW, BLUE)) {
            if (game.findPlayer(color) == null) continue;
            assertEquals(color, game.current().color());
            passWithZeroMovement(game);
        }
        assertEquals(RED, game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
    }

    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"MEDIUM", "HARD"})
    void thirdRegularSixCancelsMoveWithoutConsumingPendingSkip(Difficulty difficulty) {
        GameSession game = game(difficulty, 4);
        SurpriseFixture.apply(engine, game, "red-3", LOSE_NEXT_TURN, dice());
        for (int i = 0; i < 2; i++) {
            engine.roll(game, dice(6, 5, difficulty.specialSides(), 0));
            engine.move(game, "red-" + i);
            engine.completeMove(game);
            assertEquals(RED, game.current().color());
        }
        assertEquals(2, game.consecutiveSixes());
        engine.roll(game, dice(6, 5, difficulty.specialSides(), 0));
        assertEquals(Piece.State.CASTLE, game.findPiece("red-2").state());
        assertEquals(0, game.consecutiveSixes());
        assertEquals(0, game.pendingExtraRolls());
        playOtherPlayersUntilRedResumes(game);
    }

    @Test
    void repeatedLoseNextTurnCoalescesUnderCurrentBehavior() {
        GameSession game = game(Difficulty.MEDIUM, 2);
        Piece red = game.findPiece("red-0");
        red.place(game.board(), 4);
        SurpriseFixture.apply(engine, game, red.id(), LOSE_NEXT_TURN, dice());
        SurpriseFixture.apply(engine, game, red.id(), LOSE_NEXT_TURN, dice());
        passWithZeroMovement(game);
        playOtherPlayersUntilRedResumes(game);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void nonSixSurpriseUltraBoostUsesTheAvailableOpportunity(boolean hasBonus) {
        GameSession game = game(Difficulty.MEDIUM, 2);
        game.findPiece("red-0").place(game.board(), 4);
        engine.roll(game, dice(6, hasBonus ? 5 : 4, 3, 1));
        engine.move(game, "red-0");
        SurpriseFixture.apply(engine, game, "red-0", ULTRABOOST, dice());
        engine.completeMove(game);
        assertTrue(engine.roll(game, dice(6, 0, 6, 1)).ultraBoost());
        engine.move(game, "red-0");
        SurpriseFixture.apply(engine, game, "red-0", LOSE_NEXT_TURN, dice());
        assertEquals(0, game.pendingExtraRolls());
        assertEquals(!hasBonus, game.hasSkippedTurn(RED));
        engine.completeMove(game);
        assertEquals(BLUE, game.current().color());
        if (hasBonus) {
            passWithZeroMovement(game);
            assertEquals(RED, game.current().color());
        } else {
            playOtherPlayersUntilRedResumes(game);
        }
    }

    @Test
    void twoPendingBonusesLoseExactlyOneAndPreserveExistingSkip() {
        GameSession game = game(Difficulty.MEDIUM, 2);
        SurpriseFixture.apply(engine, game, "red-3", LOSE_NEXT_TURN, dice());
        engine.roll(game, dice(6, 5, 3, 0));
        engine.move(game, "red-0");
        SurpriseFixture.apply(engine, game, "red-0", ULTRABOOST, dice());
        engine.completeMove(game);
        assertTrue(engine.roll(game, dice(6, 5, 6, 1)).ultraBoost());
        engine.move(game, "red-0");
        assertEquals(2, game.pendingExtraRolls());
        SurpriseFixture.apply(engine, game, "red-0", LOSE_NEXT_TURN, dice());
        assertEquals(1, game.pendingExtraRolls());
        assertEquals(1, game.consecutiveSixes());
        assertTrue(game.hasSkippedTurn(RED));
        engine.completeMove(game);
        assertEquals(RED, game.current().color());
        assertInstanceOf(BoostDiceStrategy.class, GameEngine.nextDiceStrategy(game));
        passWithZeroMovement(game);
        playOtherPlayersUntilRedResumes(game);
    }

    @Test
    void chainedBackwardSurpriseCancelsAnEarlierSixBonus() {
        GameSession game = game(Difficulty.MEDIUM, 2);
        game.findPiece("red-0").place(game.board(), 4);
        engine.roll(game, dice(6, 5, 3, 1));
        engine.move(game, "red-0");
        SurpriseFixture.apply(engine, game, "red-0", BACKWARD_THREE, dice());
        SurpriseFixture.apply(engine, game, "red-0", LOSE_NEXT_TURN, dice());
        assertEquals(7, game.findPiece("red-0").pathIndex());
        assertEquals(0, game.pendingExtraRolls());
        assertFalse(game.hasSkippedTurn(RED));
        engine.completeMove(game);
        assertEquals(BLUE, game.current().color());
        passWithZeroMovement(game);
        assertEquals(RED, game.current().color());
    }

    @Test
    void directFiveWithNoBonusSkipsTheNextRegularTurn() {
        GameSession game = game(Difficulty.MEDIUM, 2);
        game.findPiece("red-0").place(game.board(), 4);
        engine.roll(game, dice(6, 4, 3, 1));
        engine.move(game, "red-0");
        SurpriseFixture.apply(engine, game, "red-0", LOSE_NEXT_TURN, dice());
        assertEquals(0, game.pendingExtraRolls());
        engine.completeMove(game);
        playOtherPlayersUntilRedResumes(game);
    }

    @Test
    void immediateUltraBoostIsTheFirstPendingOpportunity() {
        GameSession game = game(Difficulty.MEDIUM, 2);
        engine.roll(game, dice(6, 5, 3, 0));
        engine.move(game, "red-0");
        SurpriseFixture.apply(engine, game, "red-0", ULTRABOOST, dice());
        SurpriseFixture.apply(engine, game, "red-0", LOSE_NEXT_TURN, dice());
        assertFalse(game.isUltraNextRoll());
        assertEquals(1, game.pendingExtraRolls());
        assertFalse(game.hasSkippedTurn(RED));
        engine.completeMove(game);
        assertEquals(RED, game.current().color());
        assertInstanceOf(BoostDiceStrategy.class, GameEngine.nextDiceStrategy(game));
    }

    @Test
    void finishedPlayerWithPendingSkipDoesNotInterruptClockwiseTurns() {
        GameSession game = game(Difficulty.HARD, 4);
        finishFirstThree(game, RED);
        Piece last = game.findPiece("red-3");
        last.place(game.board(), 7);
        SurpriseFixture.apply(engine, game, last.id(), LOSE_NEXT_TURN, dice());
        finishLast(game, RED);
        engine.completeMove(game);
        for (PlayerColor color : List.of(GREEN, YELLOW, BLUE)) {
            assertEquals(color, game.current().color());
            passWithZeroMovement(game);
        }
        assertEquals(GREEN, game.current().color());
        assertEquals(List.of(RED), game.ranking());
        assertTrue(game.events().stream().noneMatch(event -> event.contains("forfeits their turn")));
    }

    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"MEDIUM", "HARD"})
    void ultraBoostFromSurpriseUsesNormalDieInHomeAndRejectsIllegalPieces(Difficulty difficulty) {
        GameSession game = game(difficulty, 2);
        var route = game.board().path(RED);
        Piece track = game.findPiece("red-0");
        Piece exact = game.findPiece("red-1");
        Piece overshoot = game.findPiece("red-2");
        track.place(game.board(), 8);
        exact.place(game.board(), route.size() - 3);
        overshoot.place(game.board(), route.size() - 2);
        SurpriseFixture.apply(engine, game, track.id(), ULTRABOOST, dice());
        engine.roll(game, dice(6, 1, 6, 0));
        assertEquals(java.util.Set.of(exact.id()), game.legalPieceIds());
        assertThrows(IllegalArgumentException.class, () -> engine.move(game, overshoot.id()));
        assertEquals(route.size() - 2, overshoot.pathIndex());
        engine.move(game, exact.id());
        assertEquals(Piece.State.FINISHED, exact.state());
        assertEquals(8, track.pathIndex());
    }

    @Test
    void surpriseRollPrefersAFullHomeMoveOverABlockedTrackMove() {
        GameSession game = game(Difficulty.MEDIUM, 3);
        var board = game.board();
        var route = board.path(RED);
        var opponentRoute = board.path(GREEN);
        int block = IntStream.range(8, route.size() - 12)
                .filter(index -> opponentRoute.contains(route.get(index)) && !board.isSafe(route.get(index)))
                .findFirst().orElseThrow();
        Piece track = game.findPiece("red-0");
        Piece home = game.findPiece("red-1");
        track.place(board, block - 2);
        home.place(board, route.size() - 4);
        game.findPiece("green-0").place(board, opponentRoute.indexOf(route.get(block)));
        game.findPiece("green-1").place(board, opponentRoute.indexOf(route.get(block)));
        SurpriseFixture.apply(engine, game, track.id(), ULTRABOOST, dice());
        engine.roll(game, dice(6, 2, 6, 1));
        assertEquals(java.util.Set.of(home.id()), game.legalPieceIds());
        assertThrows(IllegalArgumentException.class, () -> engine.move(game, track.id()));
        engine.move(game, home.id());
        assertEquals(Piece.State.FINISHED, home.state());
        assertEquals(block - 2, track.pathIndex());
    }

    @Test
    void backwardThreeFromStartDoesNotReportANewLanding() {
        GameSession game = game(Difficulty.HARD, 2);
        Piece red = game.findPiece("red-0");
        red.place(game.board(), 0);
        var feedback = SurpriseFixture.apply(engine, game, red.id(), BACKWARD_THREE, dice());
        assertEquals(0, red.pathIndex());
        assertEquals(game.board().start(RED), red.squareId(game.board()));
        assertNull(feedback.landingSquare());
    }

    @ParameterizedTest
    @MethodSource("backwardCollisions")
    void backwardSurprisesRespectBlocksAndDistinguishProtectedCapture(
            Difficulty difficulty, SurpriseOutcome outcome, String scenario) {
        boolean opponentCommand = outcome == OPPONENT_BACKWARD;
        GameSession game = engine.start(difficulty, List.of("Red", "Green", "Blue"),
                opponentCommand ? 1 : 0, List.of(RED, GREEN, BLUE));
        Board board = game.board();
        var route = board.path(RED);
        var victimRoute = board.path(GREEN);
        boolean protectedLanding = scenario.equals("protected") || scenario.equals("protected stack");
        int distance = switch (scenario) {
            case "adjacent block" -> 1;
            case "truncated by block" -> 2;
            default -> 3;
        };
        int obstacle = IntStream.range(4, route.size() - 12)
                .filter(index -> victimRoute.contains(route.get(index))
                        && board.isSafe(route.get(index)) == protectedLanding)
                .findFirst().orElseThrow();
        String square = route.get(obstacle);
        int origin = obstacle + distance;
        int expectedDestination = switch (scenario) {
            case "adjacent block" -> origin;
            case "truncated by block", "protected stack" -> obstacle + 1;
            default -> obstacle;
        };
        Piece mover = game.findPiece("red-0");
        Piece victim = game.findPiece("green-0");
        Piece partner = game.findPiece("green-1");
        mover.place(board, origin);
        victim.place(board, victimRoute.indexOf(square));
        boolean stack = !scenario.equals("capture") && !scenario.equals("protected");
        if (stack) partner.place(board, victim.pathIndex());
        var before = CaptureMove.observe(game, mover.id());

        if (opponentCommand) {
            var command = SurpriseFixture.opponent(engine, game, mover, 5);
            if (expectedDestination == origin) {
                assertThrows(IllegalArgumentException.class, command::execute);
            } else {
                command.execute();
                assertEquals(expectedDestination - origin, command.getResult().steps());
                assertEquals(route.get(expectedDestination), command.getResult().squareId());
            }
        } else {
            var feedback = SurpriseFixture.apply(engine, game, mover.id(), outcome, dice());
            assertEquals(expectedDestination == origin ? null : route.get(expectedDestination), feedback.landingSquare());
        }
        assertEquals(expectedDestination, mover.pathIndex());
        assertEquals(route.get(expectedDestination), mover.squareId(board));
        if (scenario.equals("capture")) {
            assertEquals(Piece.State.CASTLE, victim.state());
            assertEquals(List.of(victim), before.resolved().victims());
            assertEquals(board.castleSlot(GREEN, 0), victim.squareId(board));
        } else {
            assertEquals(square, victim.squareId(board));
            assertEquals(stack ? square : board.castleSlot(GREEN, 1), partner.squareId(board));
            assertNull(before.resolved());
        }
    }

    private static Stream<Arguments> backwardCollisions() {
        return Stream.of(Difficulty.MEDIUM, Difficulty.HARD).flatMap(difficulty ->
                Stream.of(BACKWARD_THREE, OPPONENT_BACKWARD).flatMap(outcome ->
                        Stream.of("adjacent block", "truncated by block", "capture", "protected", "protected stack")
                                .map(scenario -> Arguments.of(difficulty, outcome, scenario))));
    }

    @ParameterizedTest
    @CsvSource({"MEDIUM, false", "MEDIUM, true", "HARD, false", "HARD, true"})
    void surpriseRollAppliesCaptureProtectionAndBlockTruncation(Difficulty difficulty, boolean protectedSquare) {
        for (int blockers : protectedSquare ? List.of(1) : List.of(1, 2)) {
            GameSession game = game(difficulty, 3);
            Board board = game.board();
            var redRoute = board.path(RED);
            var greenRoute = board.path(GREEN);
            int target = IntStream.range(8, redRoute.size() - 12).filter(index ->
                    greenRoute.contains(redRoute.get(index))
                            && board.isSafe(redRoute.get(index)) == protectedSquare).findFirst().orElseThrow();
            Piece red = game.findPiece("red-0");
            Piece green = game.findPiece("green-0");
            red.place(board, target - 3);
            green.place(board, greenRoute.indexOf(redRoute.get(target)));
            if (blockers == 2) game.findPiece("green-1").place(board, green.pathIndex());
            SurpriseFixture.apply(engine, game, red.id(), ULTRABOOST, dice());
            engine.roll(game, dice(6, 2, 6, 1));
            assertEquals(java.util.Set.of(red.id()), game.legalPieceIds());
            var before = CaptureMove.observe(game, red.id());
            assertEquals(blockers == 2 ? 2 : 3, engine.move(game, red.id()).steps());
            assertEquals(target - (blockers == 2 ? 1 : 0), red.pathIndex());
            if (!protectedSquare && blockers == 1) {
                assertEquals(List.of(green), before.resolved().victims());
                assertEquals(Piece.State.CASTLE, green.state());
            } else {
                assertNull(before.resolved());
                assertEquals(redRoute.get(target), green.squareId(board));
            }
        }
    }

    @Test
    void thirdRegularSixIsCanceledAfterAnInterveningSurpriseRoll() {
        GameSession game = game(Difficulty.MEDIUM, 2);
        engine.roll(game, dice(6, 5, 3, 0));
        engine.move(game, "red-0");
        SurpriseFixture.apply(engine, game, "red-0", ULTRABOOST, dice());
        engine.completeMove(game);
        engine.roll(game, dice(6, 0, 6, 0));
        engine.pass(game);
        assertEquals(1, game.consecutiveSixes());
        engine.roll(game, dice(6, 5, 3, 0));
        engine.move(game, "red-1");
        engine.completeMove(game);
        assertEquals(2, game.consecutiveSixes());
        engine.roll(game, dice(6, 5, 3, 0));
        assertEquals(Piece.State.CASTLE, game.findPiece("red-2").state());
        assertEquals(0, game.pendingExtraRolls());
        assertEquals(BLUE, game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
    }

    @ParameterizedTest
    @EnumSource(value = SurpriseOutcome.class, names = {"DIRECT_FINISH", "RETURN_TO_CASTLE"})
    void nonterminalPieceRelocationAllowsTheEarnedSixBonus(SurpriseOutcome outcome) {
        GameSession game = game(Difficulty.MEDIUM, 2);
        engine.roll(game, dice(6, 5, 3, 0));
        engine.move(game, "red-0");
        SurpriseFixture.apply(engine, game, "red-0", outcome, dice());
        engine.completeMove(game);
        assertTrue(game.ranking().isEmpty());
        assertEquals(RED, game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        passWithZeroMovement(game);
        assertEquals(BLUE, game.current().color());
    }

    @ParameterizedTest
    @MethodSource("ultraFaces")
    void surpriseUltraBoostProducesExpectedMovementForEveryDiePair(Difficulty difficulty, int regular, int special) {
        GameSession game = game(difficulty, 2);
        Piece red = game.findPiece("red-0");
        red.place(game.board(), 1);
        SurpriseFixture.apply(engine, game, red.id(), ULTRABOOST, dice());
        DiceRoll roll = engine.roll(game, dice(6, regular - 1, 6, special - 1));
        assertAll(
                () -> assertEquals(regular, roll.regular()),
                () -> assertEquals(special, roll.special()),
                () -> assertEquals(regular * (special - 1), roll.movement()),
                () -> assertTrue(roll.ultraBoost()),
                () -> assertFalse(game.isUltraNextRoll()));
    }

    private static Stream<Arguments> ultraFaces() {
        return Stream.of(Difficulty.MEDIUM, Difficulty.HARD).flatMap(difficulty ->
                IntStream.rangeClosed(1, 6).boxed().flatMap(regular ->
                        IntStream.rangeClosed(1, 6).mapToObj(special -> Arguments.of(difficulty, regular, special))));
    }

    @Test
    void directFinishRegistersLastPieceAndCompletesMatchWhenDue() {
        GameSession game = game(Difficulty.HARD, 3);
        finishFirstThree(game, RED);
        finishFirstThree(game, GREEN);
        assertTrue(game.ranking().isEmpty());
        finishLast(game, RED);
        assertEquals(List.of(RED), game.ranking());
        engine.completeMove(game);
        assertEquals(GREEN, game.current().color());
        finishLast(game, GREEN);
        assertEquals(GameSession.Phase.FINISHED, game.phase());
        assertEquals(List.of(RED, GREEN, BLUE), game.ranking());
    }

    @Test
    void returnToCastleClearsOccupancyAndAllowsLaterSixExit() {
        GameSession game = game(Difficulty.MEDIUM, 2);
        Piece red = game.findPiece("red-0");
        red.place(game.board(), 8);
        String oldSquare = red.squareId(game.board());
        SurpriseFixture.apply(engine, game, red.id(), RETURN_TO_CASTLE, dice());
        assertEquals(Piece.State.CASTLE, red.state());
        assertEquals(-1, red.pathIndex());
        assertEquals(game.board().castleSlot(RED, 0), red.squareId(game.board()));
        assertNotEquals(oldSquare, red.squareId(game.board()));
        engine.roll(game, dice(6, 0, 3, 0));
        assertFalse(game.legalPieceIds().contains(red.id()));
        engine.pass(game);
        passWithZeroMovement(game);
        engine.roll(game, dice(6, 5, 3, 0));
        assertTrue(game.legalPieceIds().contains(red.id()));
        engine.move(game, red.id());
        assertEquals(game.board().start(RED), red.squareId(game.board()));
    }

    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"MEDIUM", "HARD"})
    void returnToCastleDissolvesTheDoubleBlockFormedOnArrival(Difficulty difficulty) {
        var game = game(difficulty, 2);
        var board = game.board();
        var route = board.path(RED);
        int target = java.util.stream.IntStream.range(1, route.size())
                .filter(i -> "surprise".equals(board.cell(route.get(i)).symbol()))
                .filter(i -> board.path(BLUE).contains(route.get(i)))
                .findFirst().orElseThrow();
        String square = route.get(target);
        var mover = game.findPiece("red-0");
        var ally = game.findPiece("red-1");
        mover.place(board, target - 1);
        ally.place(board, target);

        engine.roll(game, dice(6, 0, difficulty.specialSides(), 1));
        assertEquals(square, engine.move(game, mover.id()).squareId());
        assertTrue(GameEngine.opponentDoubleBlocks(game, BLUE).contains(square));
        engine.applySurprise(game, mover.id(), RETURN_TO_CASTLE, dice());
        assertEquals(Piece.State.CASTLE, mover.state());
        assertEquals(board.castleSlot(RED, 0), mover.squareId(board));
        assertEquals(square, ally.squareId(board));
        assertFalse(GameEngine.opponentDoubleBlocks(game, BLUE).contains(square));
        engine.completeMove(game);
        assertEquals(BLUE, game.current().color());
    }

    @Test
    void nestedOpponentEffectsRestoreInitiatorRollsAndSixStreak() {
        GameSession game = game(Difficulty.MEDIUM, 3);
        game.findPiece("green-0").place(game.board(), 5);
        game.findPiece("blue-0").place(game.board(), 8);
        engine.roll(game, dice(6, 5, 3, 0));
        engine.move(game, "red-0");
        engine.beginOpponentEffect(game, "green-0");
        engine.beginOpponentEffect(game, "blue-0");
        SurpriseFixture.apply(engine, game, "blue-0", LOSE_NEXT_TURN, dice());
        engine.completeMove(game);

        assertFalse(game.hasTemporaryEffectPlayer());
        assertEquals(RED, game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertEquals(1, game.consecutiveSixes());
        assertEquals(0, game.pendingExtraRolls(), "The earned bonus is now the active roll");
        passWithZeroMovement(game);
        assertEquals(GREEN, game.current().color());
        passWithZeroMovement(game);
        assertEquals(RED, game.current().color(), "Blue's penalty belongs to Blue, not the initiator");
    }

    @Test
    void returningToASuspendedPlayerCancelsOnlyThatPlayersBonus() {
        GameSession game = game(Difficulty.MEDIUM, 2);
        engine.roll(game, dice(6, 5, 3, 0));
        engine.move(game, "red-0");
        engine.beginOpponentEffect(game, "blue-0");
        engine.roll(game, dice(6, 5, 3, 0));
        engine.move(game, "blue-0");
        engine.beginOpponentEffect(game, "red-0");
        SurpriseFixture.apply(engine, game, "red-0", LOSE_NEXT_TURN, dice());
        assertFalse(game.hasSkippedTurn(RED));
        engine.completeMove(game);
        assertEquals(BLUE, game.current().color());
        assertEquals(1, game.consecutiveSixes());
        passWithZeroMovement(game);
        assertFalse(game.hasTemporaryEffectPlayer());
        assertEquals(BLUE, game.current().color());
        passWithZeroMovement(game);
        assertEquals(RED, game.current().color());
    }

    private void finishFirstThree(GameSession game, PlayerColor color) {
        int finalIndex = game.board().path(color).size() - 1;
        game.findPlayer(color).pieces().subList(0, 3).forEach(piece -> piece.place(game.board(), finalIndex));
    }

    private void finishLast(GameSession game, PlayerColor color) {
        Piece last = game.findPlayer(color).pieces().get(3);
        last.place(game.board(), 7);
        SurpriseFixture.apply(engine, game, last.id(), DIRECT_FINISH, dice());
        assertEquals(Piece.State.FINISHED, last.state());
        assertEquals(game.board().home(color).get(game.board().home(color).size() - 1),
                last.squareId(game.board()));
    }

    private GameSession game(Difficulty difficulty, int count) {
        return engine.start(difficulty, List.of("Red", "Blue", "Green", "Yellow").subList(0, count), 0,
                List.of(RED, BLUE, GREEN, YELLOW).subList(0, count));
    }

    private void passWithZeroMovement(GameSession game) {
        engine.roll(game, dice(6, 0, game.difficulty().specialSides(), 0));
        assertTrue(game.legalPieceIds().isEmpty());
        engine.pass(game);
    }

    private void playOtherPlayersUntilRedResumes(GameSession game) {
        var clockwise = List.of(GREEN, YELLOW, BLUE).stream()
                .filter(color -> game.findPlayer(color) != null).toList();
        for (int rotation = 0; rotation < 2; rotation++) {
            for (PlayerColor color : clockwise) {
                assertEquals(color, game.current().color());
                passWithZeroMovement(game);
            }
        }
        assertEquals(RED, game.current().color());
        assertEquals(1, game.events().stream().filter(event -> event.contains("forfeits their turn")).count());
    }

    /** Alternating expected RNG bounds and returned values, with no implicit fallback. */
    private static Random dice(int... script) {
        return new Random() {
            private int index;
            @Override public int nextInt(int bound) {
                assertTrue(index < script.length, "Unexpected random draw with bound " + bound);
                assertEquals(script[index++], bound, "Random draw bound");
                return script[index++];
            }
        };
    }
}
