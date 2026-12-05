package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.List;
import java.util.Arrays;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

import static model.PlayerColor.BLUE;
import static model.PlayerColor.RED;
import static org.junit.jupiter.api.Assertions.*;

class CoreEffectPersistenceTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"MEDIUM", "HARD"})
    void backwardThreeCapturesBeforeTheNewQuestionAndAnswerIsMandatory(Difficulty difficulty) {
        var game = game(difficulty);
        var route = game.board().path(RED);
        var otherRoute = game.board().path(BLUE);
        int target = IntStream.range(6, route.size() - 12)
                .filter(i -> otherRoute.contains(route.get(i)) && !game.board().isSafe(route.get(i)))
                .findFirst().orElseThrow();
        SurpriseFixture.mark(game, route.get(target), "question", "green");
        SurpriseFixture.mark(game, route.get(target + 1), "-", "-");
        SurpriseFixture.mark(game, route.get(target + 3), "surprise", "-");
        var mover = game.findPiece("red-0");
        var victim = game.findPiece("blue-0");
        mover.place(game.board(), target + 2);
        victim.place(game.board(), otherRoute.indexOf(route.get(target)));
        engine.roll(game, dice(1));
        assertEquals(route.get(target + 3), engine.move(game, mover.id()).squareId());
        var before = CaptureMove.observe(game, mover.id());
        var result = engine.applySurprise(game, mover.id(), SurpriseOutcome.BACKWARD_THREE, dice(1));
        assertEquals(route.get(target), result.landingSquare());
        assertEquals(target, mover.pathIndex());
        assertEquals(List.of(victim), before.resolved().victims());
        assertEquals(Piece.State.CASTLE, victim.state());
        assertEquals(game.board().castleSlot(BLUE, 0), victim.squareId(game.board()));

        assertThrows(IllegalStateException.class, () -> engine.completeMove(game));
        var pending = engine.beginQuestion(game, mover.id(), question());
        assertThrows(IllegalStateException.class, () -> engine.completeMove(game));
        assertEquals(RED, game.current().color());
        assertEquals(target, mover.pathIndex());
        game.submitAnswer(pending, 0);
        assertTrue(engine.applyPendingQuestion(game, mover.id(), pending).correct());
        assertEquals(target + 1, mover.pathIndex());
        assertEquals(Piece.State.CASTLE, victim.state());
        engine.completeMove(game);
        assertEquals(BLUE, game.current().color());
    }

    @Test
    void nestedQuestionDoesNotLoseTheInitiatorsSuspendedSixBonus() {
        var game = nestedOpponentQuestion();
        var red = game.findPiece("red-0");
        var blue = game.findPiece("blue-0");
        var question = engine.beginQuestion(game, blue.id(), question());
        assertEquals(1, game.temporaryEffectDepth());
        assertEquals(0, game.pendingExtraRolls());
        assertThrows(IllegalStateException.class, () -> engine.completeMove(game));
        assertEquals(BLUE, game.current().color());
        assertEquals(1, game.temporaryEffectDepth());
        assertEquals(17, blue.pathIndex());
        game.submitAnswer(question, 0);
        assertTrue(engine.applyPendingQuestion(game, blue.id(), question).correct());
        engine.completeMove(game);
        assertEquals(18, blue.pathIndex());
        assertEquals(18, red.pathIndex());
        assertEquals(RED, game.current().color());
        assertEquals(0, game.temporaryEffectDepth());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertEquals(0, game.pendingExtraRolls(), "The original bonus is now available to roll");
        assertEquals(1, game.consecutiveSixes());
    }

    @ParameterizedTest
    @CsvSource({"roll,false", "roll,true", "timeout,false", "timeout,true",
            "finish,false", "finish,true", "shift,false", "shift,true"})
    void nestedQuestionCannotBeBypassedByAnotherModelAction(String operation, boolean open) {
        var game = nestedOpponentQuestion();
        var blue = game.findPiece("blue-0");
        var token = open ? engine.beginQuestion(game, blue.id(), question()) : null;
        var replayEvents = new java.util.ArrayList<String>();
        game.observeReplay(replayEvents::add);
        var before = nestedQuestionState(game);
        assertEquals(BLUE, game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertEquals(1, game.temporaryEffectDepth());

        var mustNotDraw = new Random() {
            @Override public int nextInt(int bound) { throw new AssertionError("Rejected roll drew a die"); }
        };
        var rejected = assertThrows(IllegalStateException.class, () -> {
            switch (operation) {
                case "roll" -> engine.roll(game, mustNotDraw);
                case "timeout" -> engine.timeOut(game);
                case "finish" -> engine.finishOpponentEffect(game);
                case "shift" -> engine.shiftPiece(game, blue, 1);
                default -> throw new AssertionError("Unknown test operation " + operation);
            }
        });
        assertEquals("Resolve the pending question first", rejected.getMessage());
        assertEquals(before, nestedQuestionState(game));
        assertTrue(replayEvents.isEmpty());

        var validToken = open ? token : engine.beginQuestion(game, blue.id(), question());
        game.submitAnswer(validToken, 0);
        assertTrue(engine.applyPendingQuestion(game, blue.id(), validToken).correct());
        engine.completeMove(game);
        assertEquals(18, blue.pathIndex());
        assertEquals(18, game.findPiece("red-0").pathIndex());
        assertEquals(RED, game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertEquals(0, game.temporaryEffectDepth());
        assertEquals(1, game.consecutiveSixes());
        assertEquals(6, engine.roll(game, dice(6)).regular());
        assertEquals(2, game.consecutiveSixes(), "The initiating player's restored bonus can be rolled");
    }

    private static List<?> nestedQuestionState(GameSession game) {
        return Arrays.asList(game.currentIndex(), game.turn(), game.phase(), game.dice(), game.consecutiveSixes(),
                game.pendingExtraRolls(), game.isUltraNextRoll(), game.temporaryEffectDepth(),
                game.pendingOpponentBackwardSelection(), Set.copyOf(game.legalPieceIds()), List.copyOf(game.events()),
                List.copyOf(game.ranking()), game.players().stream().flatMap(player -> player.pieces().stream())
                        .map(piece -> List.of(piece.id(), piece.state(), piece.pathIndex())).toList());
    }

    private GameSession nestedOpponentQuestion() {
        var game = game(Difficulty.MEDIUM);
        var red = game.findPiece("red-0");
        var blue = game.findPiece("blue-0");
        var redRoute = game.board().path(RED);
        var blueRoute = game.board().path(BLUE);
        SurpriseFixture.mark(game, redRoute.get(18), "surprise", "-");
        SurpriseFixture.mark(game, blueRoute.get(17), "question", "green");
        SurpriseFixture.mark(game, blueRoute.get(18), "-", "-");
        red.place(game.board(), 12);
        blue.place(game.board(), 20);
        engine.roll(game, dice(6));
        assertEquals(redRoute.get(18), engine.move(game, red.id()).squareId());
        assertEquals(1, game.pendingExtraRolls());
        assertEquals(Set.of(blue.id()), engine.beginOpponentBackward(game, red.id(), dice(5)).targets());
        assertEquals(blueRoute.get(17), engine.applyOpponentBackward(game, blue.id()).squareId());
        engine.beginOpponentEffect(game, blue.id());
        return game;
    }

    @ParameterizedTest
    @EnumSource(SurpriseOutcome.class)
    void savesAndReloadsEachSurpriseResult(SurpriseOutcome outcome, @TempDir Path directory) throws Exception {
        var game = game(Difficulty.MEDIUM);
        var red = game.findPiece("red-0");
        var blue = game.findPiece("blue-0");
        red.place(game.board(), 9);
        var redRoute = game.board().path(RED);
        SurpriseFixture.mark(game, redRoute.get(10), "surprise", "-");
        SurpriseFixture.mark(game, redRoute.get(7), "-", "-");
        blue.place(game.board(), 20);
        SurpriseFixture.mark(game, game.board().path(BLUE).get(17), "-", "-");
        var recorder = new ReplayRecorder(game, Map.of());
        recorder.roll(engine.roll(game, dice(1)));
        var arrival = CaptureMove.observe(game, red.id());
        assertEquals(redRoute.get(10), engine.move(game, red.id()).squareId());
        recorder.record(Replay.Kind.MOVE, arrival.resolved(), null, null, 0);

        if (outcome == SurpriseOutcome.OPPONENT_BACKWARD) {
            var pending = engine.beginOpponentBackward(game, red.id(), dice(5));
            assertEquals(Set.of(blue.id()), pending.targets());
            recorder.record(Replay.Kind.SURPRISE, null, null, outcome, pending.die());
            var before = CaptureMove.observe(game, blue.id());
            assertEquals(-3, engine.applyOpponentBackward(game, blue.id()).steps());
            recorder.record(Replay.Kind.OPPONENT, before.resolved(), null, outcome, pending.die());
        } else {
            var before = CaptureMove.observe(game, red.id());
            engine.applySurprise(game, red.id(), outcome, dice(1));
            recorder.record(Replay.Kind.SURPRISE, before.resolved(), null, outcome, 0);
        }
        engine.completeMove(game);
        recorder.record(Replay.Kind.TURN);

        // Stage the remaining pieces near the end, then use a legal finishing roll so
        // the public replay repository has a completed match to persist.
        var winner = game.current();
        var lastPiece = winner.pieces().get(3);
        int finish = game.board().path(winner.color()).size() - 1;
        winner.pieces().subList(0, 3).forEach(piece -> piece.place(game.board(), finish));
        lastPiece.place(game.board(), finish - 1);
        var roll = engine.roll(game, dice(1));
        recorder.roll(roll);
        assertEquals(outcome == SurpriseOutcome.ULTRABOOST, roll.ultraBoost());
        assertTrue(engine.move(game, lastPiece.id()).finished());
        recorder.record(Replay.Kind.MOVE);
        var original = recorder.complete();
        var history = new HistoryRepository(directory.resolve("history.csv"));
        var entry = history.save(game);
        var repository = new ReplayRepository(history);
        repository.save(entry, original);
        var restored = repository.load(entry).orElseThrow();
        assertEquals(original.frames(), restored.frames());
        var event = restored.frames().get(3);
        assertEquals(outcome, event.surprise());
        assertEquals(Replay.Kind.SURPRISE, event.kind());
        var projected = restored.project(3);
        var actor = projected.findPiece(red.id());
        switch (outcome) {
            case DIRECT_FINISH -> assertEquals(Piece.State.FINISHED, actor.state());
            case RETURN_TO_CASTLE -> assertEquals(Piece.State.CASTLE, actor.state());
            case BACKWARD_THREE -> assertEquals(7, actor.pathIndex());
            case LOSE_NEXT_TURN -> assertTrue(event.messages().stream().anyMatch(m -> m.contains("next regular turn")));
            case ULTRABOOST -> assertTrue(event.ultraBoostPending());
            case OPPONENT_BACKWARD -> {
                assertEquals(5, event.opponentDie());
                var movement = restored.frames().get(4);
                assertEquals(Replay.Kind.OPPONENT, movement.kind());
                assertEquals(5, movement.opponentDie());
                assertEquals(17, restored.project(4).findPiece(blue.id()).pathIndex());
                assertEquals(4, movement.motions().get(0).route().size());
            }
        }
        assertEquals(game.ranking(), restored.project(restored.frames().size() - 1).ranking());
    }

    private GameSession game(Difficulty difficulty) {
        return engine.start(difficulty, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
    }

    private static Question question() {
        return new Question("effect-question", Difficulty.EASY, "", "Question?", List.of("A", "B", "C", "D"), 0, "");
    }

    private static Random dice(int regular) {
        return new Random() {
            private boolean first = true;
            @Override public int nextInt(int bound) {
                int value = first ? regular - 1 : 1;
                first = false;
                return value;
            }
        };
    }
}
