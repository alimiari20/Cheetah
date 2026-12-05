package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class SurpriseCommandArchitectureTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @EnumSource(SurpriseOutcome.class)
    void everyOutcomeUsesItsAuthorizedRequestAndCannotRepeatTheArrival(SurpriseOutcome outcome) {
        var game = game();
        Piece trigger = game.current().pieces().get(0);
        Piece opponent = game.players().get(1).pieces().get(0);
        trigger.place(game.board(), 8);
        opponent.place(game.board(), 12);
        SurpriseFixture.mark(game, game.board().path(trigger.color()).get(9), "surprise", "");
        engine.roll(game, roll(1));
        engine.move(game, trigger.id());
        switch (outcome) {
            case OPPONENT_BACKWARD -> {
                var choice = engine.beginOpponentBackward(game, trigger.id(), roll(5));
                assertSame(choice, game.pendingOpponentBackwardSelection().orElseThrow());
                assertThrows(UnsupportedOperationException.class, () -> choice.targets().clear());
                assertEquals(5, choice.die());
                assertEquals(-3, engine.applyOpponentBackward(game, opponent.id()).steps());
                assertEquals(9, opponent.pathIndex());
                assertTrue(game.pendingOpponentBackwardSelection().isEmpty());
                assertThrows(IllegalStateException.class, () -> engine.applyOpponentBackward(game, opponent.id()));
            }
            default -> {
                var result = engine.applySurprise(game, trigger.id(), outcome, roll(1));
                assertEquals(outcome, result.outcome());
                switch (outcome) {
                    case DIRECT_FINISH -> assertEquals(Piece.State.FINISHED, trigger.state());
                    case RETURN_TO_CASTLE -> assertEquals(Piece.State.CASTLE, trigger.state());
                    case BACKWARD_THREE -> {
                        assertEquals(6, trigger.pathIndex());
                        assertEquals(trigger.squareId(game.board()), result.landingSquare());
                    }
                    case LOSE_NEXT_TURN -> assertTrue(game.hasSkippedTurn(trigger.color()));
                    case ULTRABOOST -> assertTrue(game.isUltraNextRoll());
                    default -> fail("Unexpected immediate outcome");
                }
            }
        }
        assertThrows(IllegalStateException.class,
                () -> engine.applySurprise(game, trigger.id(), SurpriseOutcome.DIRECT_FINISH, roll(1)));
    }

    @Test
    void turnLossChangesOnlyTheOwnersNextOpportunity() {
        var game = game();
        var owner = game.current().color();
        var opponent = game.players().get(1).color();
        assertFalse(game.applyTurnLoss(owner));
        game.pendingExtraRolls(2);
        game.scheduleUltraBoost();
        engine.beginOpponentEffect(game, game.players().get(1).pieces().get(0).id());
        game.pendingExtraRolls(1);

        assertTrue(game.applyTurnLoss(owner));
        assertEquals(1, game.pendingExtraRolls());
        assertFalse(game.hasSkippedTurn(opponent));
        engine.finishOpponentEffect(game);
        assertFalse(game.isUltraNextRoll());
        assertEquals(2, game.pendingExtraRolls());
        assertTrue(game.hasSkippedTurn(owner), "Bonus cancellation preserves the existing penalty");
        assertTrue(game.applyTurnLoss(owner));
        assertEquals(1, game.pendingExtraRolls());
    }

    @Test
    void anIsolatedCommandFitsTheContractWithoutGainingProductionAuthority() {
        var game = game();
        var receiver = new java.util.ArrayList<String>();
        SurpriseCommand isolated = () -> {
            receiver.add("test action");
            return SurpriseCommand.Result.noMovement();
        };
        assertTrue(isolated.execute().movement().isEmpty());
        assertEquals(List.of("test action"), receiver);

        var invoked = new AtomicBoolean();
        SurpriseCommand probe = new SurpriseCommand() {
            @Override public Result execute() {
                game.requireSurpriseAuthorization(this);
                invoked.set(true);
                return Result.noMovement();
            }
        };
        assertThrows(IllegalStateException.class, probe::execute);
        assertThrows(IllegalStateException.class, () -> game.executeSurprise(null));
        assertFalse(invoked.get());
        assertEquals(6, SurpriseOutcome.values().length);
    }

    @Test
    void nullCommandCannotMatchAnEmptyAuthorization() {
        var game = game();
        assertThrows(IllegalStateException.class, () -> game.requireSurpriseAuthorization(null));
    }

    private GameSession game() {
        return engine.start(Difficulty.EASY, List.of("Red", "Blue"), 0,
                List.of(PlayerColor.RED, PlayerColor.BLUE));
    }

    private static Random roll(int face) {
        return new Random() {
            @Override public int nextInt(int bound) { return face - 1; }
        };
    }
}
