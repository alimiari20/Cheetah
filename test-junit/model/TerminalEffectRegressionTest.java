package model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.*;
import java.util.stream.IntStream;

import static model.PlayerColor.*;
import static model.SurpriseOutcome.*;
import static org.junit.jupiter.api.Assertions.*;

class TerminalEffectRegressionTest {
    final GameEngine engine = new GameEngine(new BoardRepository());

    static GameSession match(GameEngine engine, Difficulty level, int count, int seed) {
        var colors = List.of(RED, GREEN, YELLOW, BLUE).subList(0, count);
        return engine.startNewGame(level, colors.stream().map(PlayerColor::label).toList(),
                0, colors, new Random(seed));
    }

    static Random dice(int... faces) {
        return new Random(0) {
            int next;
            @Override public int nextInt(int bound) {
                int value = faces[next++] - 1;
                assertTrue(value >= 0 && value < bound, "Invalid scripted face");
                return value;
            }
        };
    }

    static Piece stage(GameSession game, Player player, int distance) {
        int end = game.board().path(player.color()).size() - 1;
        for (Piece p : player.pieces()) {
            p.place(game.board(), p.number() == 3 ? end - distance : end);
        }
        return player.pieces().get(3);
    }

    static List<?> state(GameSession g) {
        return List.of(g.status(), g.phase(), g.currentIndex(), g.turn(), g.consecutiveSixes(),
                g.pendingExtraRolls(), g.isUltraNextRoll(), g.isSurpriseRollInProgress(),
                List.copyOf(g.ranking()), Set.copyOf(g.legalPieceIds()), List.copyOf(g.events()),
                Optional.ofNullable(g.dice()), Optional.ofNullable(g.finished()), g.temporaryEffectDepth(),
                g.players().stream().map(p -> g.hasSkippedTurn(p.color())).toList(),
                g.players().stream().flatMap(p -> p.pieces().stream())
                        .map(p -> List.of(p.id(), p.state(), p.pathIndex())).toList());
    }

    private void assertTerminal(GameSession game, Piece piece) throws Exception {
        assertEquals(GameSession.Phase.FINISHED, game.phase());
        assertNotNull(game.finished());
        assertEquals(0, game.temporaryEffectDepth());
        // The public depth reports the owner stack only.
        var turns = GameSession.class.getDeclaredField("suspendedTurns");
        turns.setAccessible(true);
        assertTrue(((List<?>) turns.get(game)).isEmpty());
        assertEquals(0, game.pendingExtraRolls());
        assertFalse(game.isUltraNextRoll());
        assertTrue(game.legalPieceIds().isEmpty());
        assertEquals(1, game.events().stream().filter(s -> s.contains("Game over!")).count());
        var terminal = state(game);
        for (int i = 0; i < 2; i++) {
            assertThrows(IllegalStateException.class, () -> engine.finishOpponentEffect(game));
            engine.completeMove(game);
            engine.timeOut(game);
            assertThrows(IllegalStateException.class, () -> engine.roll(game, dice(1, 2)));
            assertThrows(IllegalStateException.class, () -> engine.move(game, piece.id()));
            assertEquals(terminal, state(game));
        }
    }

    // Staged positions, then real authorized arrivals on the seed-19 board.
    @ParameterizedTest
    @CsvSource({"MEDIUM,36,52", "HARD,84,67"})
    void backwardOntoSurpriseEndsMatchWithoutResumingSix(Difficulty level, int red, int green)
            throws Exception {
        var game = match(engine, level, 2, 19);
        var actor = game.findPiece("red-0");
        actor.place(game.board(), red);
        var target = stage(game, game.findPlayer(GREEN), game.board().path(GREEN).size() - 1 - green);
        engine.roll(game, dice(6, 2));
        engine.move(game, actor.id());
        assertEquals(1, game.pendingExtraRolls());
        assertTrue(engine.beginOpponentBackward(game, actor.id(), dice(1)).targets().contains(target.id()));
        engine.applyOpponentBackward(game, target.id());
        engine.beginOpponentEffect(game, target.id());
        assertEquals(1, game.temporaryEffectDepth());
        engine.applySurprise(game, target.id(), DIRECT_FINISH, dice());
        assertEquals(List.of(GREEN, RED), game.ranking());
        assertTerminal(game, target);
    }

    // Defensive states: the nested owners and previous finishers are injected.
    static GameSession nestedFinish(GameEngine engine, Difficulty level, int count, boolean bonus, boolean skip) {
        return stagedFinish(engine, level, count, 2, bonus ? 1 : 0, bonus, skip);
    }

    // Defensive cross-product. No claim that every queue is reachable from a natural deal.
    private static GameSession stagedFinish(GameEngine engine, Difficulty level, int count,
            int depth, int rolls, boolean ultra, boolean skip) {
        var g = match(engine, level, count, 19);
        if (skip) assertFalse(g.applyTurnLoss(RED));
        for (int i = 1; i <= depth; i++) {
            g.pendingExtraRolls(rolls);
            if (ultra) g.scheduleUltraBoost();
            engine.beginOpponentEffect(g, g.players().get(i % count).pieces().get(3).id());
        }
        assertEquals(depth, g.temporaryEffectDepth());
        var winner = g.current();
        var last = g.players().get((depth + 1) % count);
        var order = new ArrayList<PlayerColor>();
        for (var p : g.players()) {
            if (p != winner && p != last) {
                stage(g, p, 0);
                order.add(p.color());
            }
        }
        g.mutableRanking().addAll(order);
        var path = g.board().path(winner.color());
        int surprise = IntStream.range(1, path.size())
                .filter(i -> "surprise".equals(g.board().cell(path.get(i)).symbol())).findFirst().orElseThrow();
        var target = stage(g, winner, path.size() - surprise);
        engine.roll(g, dice(1, 2));
        engine.move(g, target.id());
        engine.applySurprise(g, target.id(), DIRECT_FINISH, dice());
        order.add(winner.color());
        order.add(last.color());
        assertEquals(order, g.ranking());
        return g;
    }

    @ParameterizedTest
    @CsvSource({"MEDIUM,2", "MEDIUM,3", "MEDIUM,4", "HARD,2", "HARD,3", "HARD,4"})
    void nestedCompletionDiscardsAllContexts(Difficulty level, int count) throws Exception {
        for (int depth : List.of(1, 2)) for (int rolls : List.of(0, 1, 2)) {
            for (boolean ultra : List.of(false, true)) for (boolean skip : List.of(false, true)) {
                var game = stagedFinish(engine, level, count, depth, rolls, ultra, skip);
                var piece = game.current().pieces().get(3);
                assertEquals(Piece.State.FINISHED, piece.state());
                assertEquals(game.board().path(piece.color()).size() - 1, piece.pathIndex());
                assertTerminal(game, piece);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"1,1", "2,0"})
    void penaltiesConsumeSuspendedUltraThenBonusWithoutStealingMiddleTurn(int losses, int left) {
        var g = match(engine, Difficulty.HARD, 2, 21);
        stage(g, g.current(), 1);
        engine.roll(g, dice(6, 2));
        engine.pass(g);
        engine.roll(g, dice(6, 2));
        g.scheduleUltraBoost();
        engine.beginOpponentEffect(g, "green-0");
        g.pendingExtraRolls(2);
        engine.beginOpponentEffect(g, "red-3");
        for (int i = 0; i < losses; i++) assertTrue(g.applyTurnLoss(RED));
        engine.finishOpponentEffect(g);
        assertEquals(2, g.pendingExtraRolls());
        engine.finishOpponentEffect(g);
        assertEquals(RED, g.current().color());
        assertFalse(g.isUltraNextRoll());
        assertEquals(left, g.pendingExtraRolls());
        assertEquals(2, g.consecutiveSixes());
        engine.pass(g);
        if (left == 1) engine.roll(g, dice(6, 2));
        assertEquals(GREEN, g.current().color());
        assertEquals(0, g.consecutiveSixes());
    }

    @ParameterizedTest
    @EnumSource(SurpriseOutcome.class)
    void finishedTokenCannotAuthorizeAnEffect(SurpriseOutcome outcome) {
        var g = match(engine, Difficulty.HARD, 2, 19);
        var frozen = g.findPiece("green-0");
        frozen.place(g.board(), g.board().path(GREEN).size() - 1);
        var before = state(g);
        assertFalse(engine.eligibleOpponentBackwardTargets(g, 1).contains(frozen.id()));
        assertThrows(IllegalStateException.class, () -> engine.applySurprise(g, frozen.id(), outcome, dice()));
        assertEquals(0, engine.moveBackward(g, frozen, 3).steps());
        assertEquals(before, state(g));
    }

    @ParameterizedTest
    @CsvSource({"MEDIUM,0,21,EASY,1", "HARD,7,2,MEDIUM,2"})
    void answerReachesSurpriseButOnlyDirectFinishEndsGame(Difficulty d, int seed, int index,
                                                          Difficulty questionLevel, int steps) throws Exception {
        var g = match(engine, d, 2, seed);
        var piece = stage(g, g.current(), g.board().path(RED).size() - index);
        engine.roll(g, dice(1, 2));
        engine.move(g, piece.id());
        var question = new Question("fixture", questionLevel, "math", "1+1?",
                List.of("2","3","4","5"), 0, "2");
        var pending = engine.beginQuestion(g, piece.id(), question);
        g.submitAnswer(pending, 0);
        engine.applyPendingQuestion(g, piece.id(), pending);
        assertEquals(index + steps, piece.pathIndex());
        assertNull(g.finished());
        engine.applySurprise(g, piece.id(), DIRECT_FINISH, dice());
        assertEquals(List.of(RED, GREEN), g.ranking());
        assertTerminal(g, piece);
    }

    // The red question grants three steps, so Backward Three returns to the same square.
    @ParameterizedTest
    @CsvSource({"MEDIUM,17,19", "HARD,23,20"})
    void surpriseReturnsToQuestionAndRequiresAFreshAnswer(Difficulty level, int seed, int index) {
        var game = match(engine, level, 2, seed);
        var piece = game.findPiece("red-0");
        piece.place(game.board(), index - 1);
        engine.roll(game, dice(1, 2));
        engine.move(game, piece.id());
        var question = new Question("math", Difficulty.HARD, "math", "2+3?",
                List.of("5", "6", "7", "8"), 0, "5");
        var first = engine.beginQuestion(game, piece.id(), question);
        game.submitAnswer(first, 0);
        assertTrue(engine.applyPendingQuestion(game, piece.id(), first).correct());
        assertEquals(index + 3, piece.pathIndex());
        engine.applySurprise(game, piece.id(), BACKWARD_THREE, dice());
        assertEquals(index, piece.pathIndex());
        assertThrows(IllegalStateException.class, () -> engine.completeMove(game));
        var next = engine.beginQuestion(game, piece.id(), question);
        assertNotSame(first, next);
        game.submitAnswer(next, 1);
        assertFalse(engine.applyPendingQuestion(game, piece.id(), next).correct());
        assertEquals(index - 3, piece.pathIndex());
        assertTrue(game.ranking().isEmpty());
    }
}
