package model;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static model.PlayerColor.*;
import static model.SurpriseOutcome.*;
import static model.TerminalEffectRegressionTest.*;
import static org.junit.jupiter.api.Assertions.*;

class CommandChainRegressionTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @Test
    void compositionSelectsEachReceiverWithoutExecutingIt() {
        var g = match(engine, Difficulty.HARD, 2, 19);
        var actor = g.findPiece("red-0");
        var target = g.findPiece("green-0");
        var before = state(g);
        var expected = Map.of(DIRECT_FINISH, DirectFinishCommand.class,
                RETURN_TO_CASTLE, ReturnToCastleCommand.class,
                BACKWARD_THREE, BackwardThreeCommand.class,
                LOSE_NEXT_TURN, LoseNextTurnCommand.class,
                ULTRABOOST, UltraBoostCommand.class);
        assertAll(expected.entrySet().stream().map(entry -> () ->
                assertEquals(entry.getValue(), SurpriseCommands.immediate(engine, g, actor, entry.getKey()).getClass())));
        assertEquals(OpponentBackwardCommand.class,
                SurpriseCommands.opponentBackward(engine, g, target, 1).getClass());
        assertThrows(IllegalStateException.class, () -> SurpriseCommands.immediate(engine, g, actor, OPPONENT_BACKWARD));
        assertEquals(before, state(g));
    }

    // Seed 19 is unchanged. No placement, queue, phase or turn setters.
    @ParameterizedTest
    @CsvSource({"MEDIUM,36,52", "HARD,84,67"})
    void fourthPieceFinishesOnOpponentsBonusFromCastles(Difficulty level, int red, int green) {
        var g = match(engine, level, 2, 19);
        var target = g.findPiece("green-3");
        var actor = g.findPiece("red-0");
        int turns = 0;
        while (target.pathIndex() != green || actor.pathIndex() != red || g.current().color() != RED) {
            assertTrue(++turns < 300, "Script must reach both approach cells");
            var p = g.current().pieces().stream().filter(v -> v.state() != Piece.State.FINISHED)
                    .findFirst().orElseThrow();
            int destination = p.color() == RED ? red : p == target ? green : green - 1;
            if (p.pathIndex() == destination) {
                engine.roll(g, dice(1, 1));
                assertTrue(g.legalPieceIds().isEmpty());
                engine.pass(g);
                continue;
            }
            int face = 6;
            if (p.state() != Piece.State.CASTLE) {
                var path = g.board().path(p.color());
                face = Math.min(5, destination - p.pathIndex());
                while (face > 0) {
                    int next = p.pathIndex() + face;
                    if (next == destination || !Set.of("question", "surprise").contains(
                            g.board().cell(path.get(next)).symbol())) break;
                    face--;
                }
                assertTrue(face > 0, "No ordinary landing before " + destination);
            }
            engine.roll(g, dice(face, 2));
            assertTrue(g.legalPieceIds().contains(p.id()), p.id());
            engine.move(g, p.id());
            if (p.color() == GREEN && p != target && p.pathIndex() == destination) {
                engine.applySurprise(g, p.id(), DIRECT_FINISH, dice());
                assertEquals(Piece.State.FINISHED, p.state());
            }
            engine.completeMove(g);
        }
        assertTrue(g.ranking().isEmpty());
        engine.roll(g, dice(6, 2));
        engine.move(g, actor.id());
        assertEquals(1, g.pendingExtraRolls());
        assertEquals(Set.of(target.id()), Set.copyOf(engine.beginOpponentBackward(g, actor.id(), dice(1)).targets()));
        assertEquals(-1, engine.applyOpponentBackward(g, target.id()).steps());
        engine.beginOpponentEffect(g, target.id());
        engine.applySurprise(g, target.id(), DIRECT_FINISH, dice());
        assertEquals(GameSession.Phase.FINISHED, g.phase());
        assertEquals(List.of(GREEN, RED), g.ranking());
        assertEquals(0, g.temporaryEffectDepth());
        assertEquals(0, g.pendingExtraRolls());
        assertEquals(1, g.events().stream().filter(x -> x.contains("Game over!")).count());
        var terminal = state(g);
        engine.completeMove(g);
        assertThrows(IllegalStateException.class, () -> engine.finishOpponentEffect(g));
        assertEquals(terminal, state(g));
    }

    @Test
    void restoredQueueConsumesOneOpportunityAtATime() {
        // Defensive queue injected before suspension. Reachability of two queued rolls is not assumed.
        var g = match(engine, Difficulty.MEDIUM, 3, 19);
        g.pendingExtraRolls(2);
        engine.beginOpponentEffect(g, "green-0");
        engine.beginOpponentEffect(g, "yellow-0");
        engine.finishOpponentEffect(g);
        engine.finishOpponentEffect(g);
        assertEquals(RED, g.current().color());
        assertEquals(2, g.pendingExtraRolls());
        for (int remaining = 1; remaining >= -1; remaining--) {
            engine.roll(g, dice(1, 1));
            assertTrue(g.legalPieceIds().isEmpty());
            engine.pass(g);
            assertEquals(Math.max(0, remaining), g.pendingExtraRolls());
            assertEquals(remaining < 0 ? GREEN : RED, g.current().color());
            assertEquals(GameSession.Phase.ROLL, g.phase());
        }
    }

    @ParameterizedTest
    @CsvSource({"MEDIUM,11,22,6", "HARD,24,124,108"})
    void twoOpponentEffectsFromCastlesEitherFinishOrCancelTheQueuedSix(
            Difficulty level, int seed, int redSquare, int greenSquare) {
        for (var outcome : List.of(DIRECT_FINISH, LOSE_NEXT_TURN)) {
            var g = match(engine, level, 2, seed);
            for (int i = 0; i < 3; i++) {
                var piece = g.findPiece("red-" + i);
                approach(g, piece, redSquare);
                engine.applySurprise(g, piece.id(), DIRECT_FINISH, dice());
                engine.completeMove(g);
            }
            var red = g.findPiece("red-3");
            var green = g.findPiece("green-0");
            approach(g, red, redSquare - 4);
            engine.completeMove(g);
            approach(g, green, greenSquare + 1);
            engine.completeMove(g);
            assertEquals(RED, g.current().color());
            engine.roll(g, dice(6, 2));
            engine.move(g, red.id());
            assertEquals(redSquare + 2, red.pathIndex());
            assertEquals(1, g.pendingExtraRolls());
            assertTrue(engine.beginOpponentBackward(g, red.id(), dice(1)).targets().contains(green.id()));
            assertEquals(-1, engine.applyOpponentBackward(g, green.id()).steps());
            engine.beginOpponentEffect(g, green.id());
            assertEquals(greenSquare, green.pathIndex());
            assertEquals(1, g.temporaryEffectDepth());
            assertTrue(engine.beginOpponentBackward(g, green.id(), dice(3)).targets().contains(red.id()));
            assertEquals(-2, engine.applyOpponentBackward(g, red.id()).steps());
            engine.beginOpponentEffect(g, red.id());
            assertEquals(redSquare, red.pathIndex());
            assertEquals(2, g.temporaryEffectDepth());
            engine.applySurprise(g, red.id(), outcome, dice());
            if (outcome == DIRECT_FINISH) {
                assertEquals(List.of(RED, GREEN), g.ranking());
                assertEquals(GameSession.Phase.FINISHED, g.phase());
                var before = state(g);
                engine.completeMove(g);
                engine.timeOut(g);
                assertEquals(before, state(g));
            } else {
                engine.finishOpponentEffect(g);
                engine.finishOpponentEffect(g);
                assertEquals(0, g.pendingExtraRolls());
                assertFalse(g.hasSkippedTurn(RED));
                engine.completeMove(g);
                assertEquals(GREEN, g.current().color());
                assertEquals(GameSession.Phase.ROLL, g.phase());
                assertTrue(g.ranking().isEmpty());
            }
            assertEquals(0, g.temporaryEffectDepth());
            assertEquals(0, g.pendingExtraRolls());
        }
    }

    // Phase 2.9 (Raghad Kabiya): the same natural two-level nesting reached from the castles with
    // legal rolls only, for both a bonus face (6) and an ordinary face (4) and for every ending
    // surprise of the inner effect. 2 levels x 2 faces x 4 endings = 16 natural sequences.
    @ParameterizedTest
    @CsvSource({"MEDIUM,11,22,6", "HARD,24,124,108"})
    void nestedOpponentEffectsRestoreOrDiscardTheTurnForEveryFaceAndEnding(
            Difficulty level, int seed, int redSquare, int greenSquare) {
        for (int face : List.of(6, 4)) {
            for (var outcome : List.of(RETURN_TO_CASTLE, BACKWARD_THREE, LOSE_NEXT_TURN, DIRECT_FINISH)) {
                String context = level + " face=" + face + " " + outcome;
                var g = match(engine, level, 2, seed);
                for (int i = 0; i < 3; i++) {
                    var piece = g.findPiece("red-" + i);
                    approach(g, piece, redSquare);
                    engine.applySurprise(g, piece.id(), DIRECT_FINISH, dice());
                    engine.completeMove(g);
                }
                var red = g.findPiece("red-3");
                var green = g.findPiece("green-0");
                approach(g, red, redSquare + 2 - face);
                engine.completeMove(g);
                approach(g, green, greenSquare + 1);
                engine.completeMove(g);
                assertEquals(RED, g.current().color(), context);
                engine.roll(g, dice(face, 2));
                engine.move(g, red.id());
                assertEquals(redSquare + 2, red.pathIndex(), context);
                assertEquals(face == 6 ? 1 : 0, g.pendingExtraRolls(), context);
                assertTrue(engine.beginOpponentBackward(g, red.id(), dice(1)).targets().contains(green.id()), context);
                assertEquals(-1, engine.applyOpponentBackward(g, green.id()).steps(), context);
                engine.beginOpponentEffect(g, green.id());
                assertEquals(1, g.temporaryEffectDepth(), context);
                assertTrue(engine.beginOpponentBackward(g, green.id(), dice(3)).targets().contains(red.id()), context);
                assertEquals(-2, engine.applyOpponentBackward(g, red.id()).steps(), context);
                engine.beginOpponentEffect(g, red.id());
                assertEquals(redSquare, red.pathIndex(), context);
                assertEquals(2, g.temporaryEffectDepth(), context);
                engine.applySurprise(g, red.id(), outcome, dice());
                if (outcome == DIRECT_FINISH) {
                    assertEquals(List.of(RED, GREEN), g.ranking(), context);
                    assertEquals(GameSession.Phase.FINISHED, g.phase(), context);
                    assertEquals(0, g.pendingExtraRolls(), context);
                    assertEquals(0, g.temporaryEffectDepth(), context);
                    var before = state(g);
                    engine.completeMove(g);
                    engine.timeOut(g);
                    assertEquals(before, state(g), context + ": late callbacks after FINISHED");
                    continue;
                }
                engine.finishOpponentEffect(g);
                engine.finishOpponentEffect(g);
                assertEquals(0, g.temporaryEffectDepth(), context);
                // Lose Next Turn cancels a queued bonus; without a bonus the penalty is kept.
                boolean bonusSurvives = face == 6 && outcome != LOSE_NEXT_TURN;
                assertEquals(bonusSurvives ? 1 : 0, g.pendingExtraRolls(), context);
                assertEquals(outcome == LOSE_NEXT_TURN && face != 6, g.hasSkippedTurn(RED), context);
                engine.completeMove(g);
                assertEquals(bonusSurvives ? RED : GREEN, g.current().color(), context);
                assertEquals(GameSession.Phase.ROLL, g.phase(), context);
                assertTrue(g.ranking().isEmpty(), context);
            }
        }
    }

    // Phase 2.9 (Raghad Kabiya): UltraBoost granted to the innermost temporary player of a natural
    // two-level nesting. The immediate roll runs inside the effect (depth stays 2); only then do the
    // effects unwind and the owner's turn resumes with or without its queued six bonus.
    @ParameterizedTest
    @CsvSource({"MEDIUM,11,22,6", "HARD,24,124,108"})
    void nestedUltraBoostIsRolledInsideTheEffectBeforeTheOwnerTurnResumes(
            Difficulty level, int seed, int redSquare, int greenSquare) {
        for (int face : List.of(6, 4)) {
            String context = level + " face=" + face;
            var g = match(engine, level, 2, seed);
            for (int i = 0; i < 3; i++) {
                var piece = g.findPiece("red-" + i);
                approach(g, piece, redSquare);
                engine.applySurprise(g, piece.id(), DIRECT_FINISH, dice());
                engine.completeMove(g);
            }
            var red = g.findPiece("red-3");
            var green = g.findPiece("green-0");
            approach(g, red, redSquare + 2 - face);
            engine.completeMove(g);
            approach(g, green, greenSquare + 1);
            engine.completeMove(g);
            engine.roll(g, dice(face, 2));
            engine.move(g, red.id());
            assertTrue(engine.beginOpponentBackward(g, red.id(), dice(1)).targets().contains(green.id()), context);
            engine.applyOpponentBackward(g, green.id());
            engine.beginOpponentEffect(g, green.id());
            assertTrue(engine.beginOpponentBackward(g, green.id(), dice(3)).targets().contains(red.id()), context);
            engine.applyOpponentBackward(g, red.id());
            engine.beginOpponentEffect(g, red.id());
            assertEquals(2, g.temporaryEffectDepth(), context);

            engine.applySurprise(g, red.id(), ULTRABOOST, dice());
            assertTrue(g.isUltraNextRoll(), context);
            engine.completeMove(g);
            assertEquals(2, g.temporaryEffectDepth(), context + ": the UltraBoost roll belongs to the effect");
            assertEquals(GameSession.Phase.ROLL, g.phase(), context);
            assertEquals(RED, g.current().color(), context);
            assertTrue(g.isUltraNextRoll(), context);

            engine.roll(g, dice(1, 1));
            assertFalse(g.isUltraNextRoll(), context + ": the immediate roll was consumed");
            assertTrue(g.legalPieceIds().isEmpty(), context);
            engine.pass(g);
            assertEquals(0, g.temporaryEffectDepth(), context);
            assertEquals(GameSession.Phase.ROLL, g.phase(), context);
            assertEquals(face == 6 ? RED : GREEN, g.current().color(), context + ": owner bonus restored only after a six");
            assertEquals(0, g.pendingExtraRolls(), context);
            assertTrue(g.ranking().isEmpty(), context);
        }
    }

    // Phase 2.9 (Raghad Kabiya), defensive: the natural chain above is followed until the innermost
    // temporary player holds its own six bonus while the suspended owner of the same colour also holds
    // one. A bounded search of 1,500 boards per level found no legal landing on a surprise square from
    // there, so exactly one placement stages that landing. Lose Next Turn must cancel the temporary
    // player's immediate bonus first and leave the suspended owner's bonus untouched.
    @ParameterizedTest
    @CsvSource({"MEDIUM,11,22,6", "HARD,24,124,108"})
    void penaltyInsideNestedEffectCancelsTheTemporaryBonusBeforeTheSuspendedOwnerBonus(
            Difficulty level, int seed, int redSquare, int greenSquare) {
        var g = match(engine, level, 2, seed);
        for (int i = 0; i < 3; i++) {
            var piece = g.findPiece("red-" + i);
            approach(g, piece, redSquare);
            engine.applySurprise(g, piece.id(), DIRECT_FINISH, dice());
            engine.completeMove(g);
        }
        var red = g.findPiece("red-3");
        var green = g.findPiece("green-0");
        approach(g, red, redSquare - 4);
        engine.completeMove(g);
        approach(g, green, greenSquare + 1);
        engine.completeMove(g);
        engine.roll(g, dice(6, 2));
        engine.move(g, red.id());
        assertEquals(1, g.pendingExtraRolls(), "owner six bonus");
        engine.beginOpponentBackward(g, red.id(), dice(1));
        engine.applyOpponentBackward(g, green.id());
        engine.beginOpponentEffect(g, green.id());
        engine.beginOpponentBackward(g, green.id(), dice(3));
        engine.applyOpponentBackward(g, red.id());
        engine.beginOpponentEffect(g, red.id());
        engine.applySurprise(g, red.id(), ULTRABOOST, dice());
        engine.completeMove(g);
        engine.roll(g, dice(6, 2));                       // UltraBoost roll with a regular six
        assertEquals(1, g.pendingExtraRolls(), "temporary player's own six bonus");
        engine.move(g, red.id());
        engine.completeMove(g);
        assertEquals(2, g.temporaryEffectDepth());
        assertEquals(GameSession.Phase.ROLL, g.phase());

        var path = g.board().path(RED);
        int surprise = 7;
        while (!"surprise".equals(g.board().cell(path.get(surprise)).symbol())
                || !"-".equals(g.board().cell(path.get(surprise - 6)).symbol())) surprise++;
        red.place(g.board(), surprise - 6);               // the single staged placement
        engine.roll(g, dice(6, 2));
        assertEquals(1, g.pendingExtraRolls(), "a second six queues another temporary bonus");
        assertTrue(g.legalPieceIds().contains(red.id()));
        engine.move(g, red.id());
        assertEquals(surprise, red.pathIndex());

        engine.applySurprise(g, red.id(), LOSE_NEXT_TURN, dice());
        assertEquals(0, g.pendingExtraRolls(), "the temporary bonus is the next opportunity and is lost");
        assertFalse(g.hasSkippedTurn(RED), "a cancelled bonus replaces the skipped turn");
        engine.completeMove(g);
        assertEquals(0, g.temporaryEffectDepth(), "no temporary roll is left, so the effects unwind");
        assertEquals(RED, g.current().color(), "the suspended owner keeps its six bonus");
        assertEquals(GameSession.Phase.ROLL, g.phase());
        assertTrue(g.ranking().isEmpty());
    }

    // Real legal rolls only. End immediately after arrival so the caller resolves the landing.
    private void approach(GameSession g, Piece piece, int goal) {
        var route = g.board().path(piece.color());
        for (int turns = 0; turns < 500; turns++) {
            if (g.current().color() != piece.color()) {
                engine.roll(g, dice(1, 1));
                assertTrue(g.legalPieceIds().isEmpty());
                engine.pass(g);
                continue;
            }
            int face = 6;
            if (piece.state() != Piece.State.CASTLE) {
                face = Math.min(5, goal - piece.pathIndex());
                while (face > 0) {
                    int next = piece.pathIndex() + face;
                    if (next == goal || !Set.of("surprise", "question").contains(
                            g.board().cell(route.get(next)).symbol())) break;
                    face--;
                }
                assertTrue(face > 0, "No ordinary landing before " + goal);
            }
            engine.roll(g, dice(face, 2));
            assertTrue(g.legalPieceIds().contains(piece.id()));
            engine.move(g, piece.id());
            if (piece.pathIndex() == goal) return;
            engine.completeMove(g);
        }
        fail("Approach exceeded the legal script budget");
    }
}
