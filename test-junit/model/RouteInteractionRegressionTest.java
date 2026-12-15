package model;

import java.util.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static model.TerminalEffectRegressionTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** K53–58, K61–75 and K78–88. Staged legal positions, real rolls and resolution. */
class RouteInteractionRegressionTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    private GameSession pair(Difficulty level, PlayerColor attacker, PlayerColor other, int seed) {
        return engine.startNewGame(level, List.of("A", "B"), 0,
                List.of(attacker, other), new Random(seed));
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void crossesEveryArrowBothWaysAndRespectsPrivateGate(Difficulty level) {
        int arrows = 0;
        for (var color : PlayerColor.values()) for (var other : PlayerColor.values()) {
            if (other == color) continue;
            var board = new BoardRepository().load(level);
            var route = board.path(color);
            int gate = route.size() - 7;
            for (int i = 1; i < gate; i++) {
                if (!board.cell(route.get(i)).symbol().equals("arrow")) continue;
                var game = pair(level, color, other, 0);
                var mover = game.current().pieces().get(0);
                mover.place(game.board(), i - 1);
                engine.roll(game, dice(2, 2));
                engine.move(game, mover.id());
                assertEquals(i + 1, mover.pathIndex(), mover.id() + " arrow " + i);
                assertEquals(route.get(i + 1), mover.squareId(game.board()));
                assertEquals(Piece.State.TRACK, mover.state());
                // A forward landing can require a question. Use a distinct arrival for the reverse direction.
                var reverse = pair(level, color, other, 0);
                var returning = reverse.current().pieces().get(0);
                returning.place(reverse.board(), i + 1);
                engine.moveBackward(reverse, returning, 2);
                assertEquals(i - 1, returning.pathIndex());
                assertEquals(route.get(i - 1), returning.squareId(reverse.board()));
                arrows++;
            }
            var g = pair(level, color, other, 0);
            var p = g.current().pieces().get(0);
            p.place(g.board(), 1);
            engine.moveBackward(g, p, 3);
            assertEquals(board.start(color), p.squareId(g.board()));
            p.place(g.board(), gate);
            engine.roll(g, dice(1, 2));
            engine.move(g, p.id());
            assertEquals(Piece.State.HOME, p.state());
            assertEquals(board.home(color).get(0), p.squareId(g.board()));
            assertFalse(board.home(other).contains(p.squareId(g.board())));
        }
        assertEquals(12 * switch (level) { case EASY -> 3; case MEDIUM -> 7; case HARD -> 11; }, arrows);
    }

    private enum Arrival { NORMAL, BACKWARD, QUESTION, SURPRISE, SAFE }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void capturesAcrossEveryOrderedColorPair(Difficulty level) {
        for (var a : PlayerColor.values()) for (var v : PlayerColor.values()) {
            if (a == v) continue;
            for (var kind : Arrival.values()) {
                if (level == Difficulty.EASY && (kind == Arrival.QUESTION || kind == Arrival.SURPRISE)) continue;
                checkArrival(level, a, v, kind);
            }
        }
    }

    private void checkArrival(Difficulty level, PlayerColor a, PlayerColor v, Arrival kind) {
        String context = level + " " + a + " vs " + v + " " + kind;
        for (int seed = 0; seed < 150; seed++) {
            var g = pair(level, a, v, seed);
            var b = g.board();
            var route = b.path(a);
            var opposite = b.path(v);
            for (int i = 4; i < route.size() - 10; i++) {
                var cell = b.cell(route.get(i));
                int dest = i;
                if (kind == Arrival.QUESTION) {
                    if (!"question".equals(cell.symbol())) continue;
                    dest += switch (cell.specialColor()) {
                        case "green" -> 1;
                        case "yellow" -> 2;
                        case "red" -> 3;
                        default -> throw new AssertionError(cell);
                    };
                } else if (kind == Arrival.SURPRISE) {
                    if (!"surprise".equals(cell.symbol())) continue;
                    dest -= 3;
                }
                String square = route.get(dest);
                if (!opposite.contains(square) || b.isSafe(square) != (kind == Arrival.SAFE)) continue;
                var mover = g.current().pieces().get(0);
                var victim = g.players().get(1).pieces().get(0);
                var finished = g.players().get(1).pieces().get(1);
                finished.place(b, opposite.size() - 1);
                mover.place(b, kind == Arrival.BACKWARD ? i + 1 : i - 1);
                victim.place(b, opposite.indexOf(square));
                if (kind == Arrival.BACKWARD) {
                    engine.moveBackward(g, mover, 1);
                } else {
                    engine.roll(g, dice(1, 2));
                    engine.move(g, mover.id());
                    if (kind == Arrival.QUESTION || kind == Arrival.SURPRISE) {
                        assertEquals(Piece.State.TRACK, victim.state(), context);
                        if (kind == Arrival.QUESTION) {
                            var q = new Question("fixture", engine.questionLandingDifficulty(g, mover.id()),
                                    "Rules", "Choose A", List.of("A", "B", "C", "D"), 0, "A");
                            var pending = engine.beginQuestion(g, mover.id(), q);
                            g.submitAnswer(pending, 0);
                            assertTrue(engine.applyPendingQuestion(g, mover.id(), pending).correct());
                        } else {
                            engine.applySurprise(g, mover.id(), SurpriseOutcome.BACKWARD_THREE, dice());
                        }
                    }
                }
                assertEquals(dest, mover.pathIndex(), context);
                assertEquals(square, mover.squareId(b), context);
                boolean safe = kind == Arrival.SAFE;
                assertEquals(safe ? Piece.State.TRACK : Piece.State.CASTLE, victim.state(), context);
                assertEquals(safe ? opposite.indexOf(square) : -1, victim.pathIndex(), context);
                assertEquals(Piece.State.FINISHED, finished.state());
                assertEquals(opposite.size() - 1, finished.pathIndex());
                assertEquals(3, g.current().castleCount());
                assertEquals(safe ? 2 : 3, g.players().get(1).castleCount());
                assertEquals(0, g.pendingExtraRolls());
                assertTrue(g.ranking().isEmpty());
                return;
            }
        }
        fail("No legal fixture for " + context);
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void blocksAcrossDiceFamiliesAndStackSizes(Difficulty level) {
        for (int size = 2; size <= 4; size++) for (boolean own : List.of(false, true)) {
            if (own && size == 4) continue; // No fifth mover exists.
            for (boolean safe : List.of(false, true)) for (int gap : List.of(1, 2)) {
                var g = match(engine, level, 2, 0);
                var b = g.board();
                var route = b.path(PlayerColor.RED);
                var owner = g.players().get(own ? 0 : 1);
                var other = b.path(owner.color());
                int i = 4;
                while (i < route.size() - 10 &&
                        (b.isSafe(route.get(i)) != safe || !other.contains(route.get(i)))) i++;
                assertTrue(i < route.size() - 10);
                for (int k = 0; k < size; k++) owner.pieces().get(k).place(b, other.indexOf(route.get(i)));
                var mover = g.current().pieces().get(3);
                mover.place(b, i - gap);
                engine.roll(g, level == Difficulty.EASY ? dice(4) : dice(2, 3));
                assertEquals(own || gap == 2, g.legalPieceIds().contains(mover.id()));
                if (own || gap == 2) {
                    engine.move(g, mover.id());
                    assertEquals(own ? i - gap + 4 : i - 1, mover.pathIndex());
                } else {
                    var before = state(g);
                    assertThrows(IllegalArgumentException.class, () -> engine.move(g, mover.id()));
                    assertEquals(before, state(g));
                }
                var back = match(engine, level, 2, 0);
                var group = back.players().get(own ? 0 : 1);
                for (int k = 0; k < size; k++) group.pieces().get(k).place(back.board(), other.indexOf(route.get(i)));
                var returning = back.current().pieces().get(3);
                returning.place(back.board(), i + gap);
                engine.moveBackward(back, returning, 4);
                assertEquals(own ? i + gap - 4 : i + 1, returning.pathIndex());
            }
        }
    }
}
