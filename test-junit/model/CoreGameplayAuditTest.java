package model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class CoreGameplayAuditTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());
    private static final List<PlayerColor> COLORS =
            List.of(PlayerColor.RED, PlayerColor.BLUE, PlayerColor.GREEN, PlayerColor.YELLOW);

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void onlyThreeFinishersEndFourPlayerMatchInActualFinishOrder(Difficulty difficulty) {
        var game = engine.start(difficulty, List.of("Red", "Blue", "Green", "Yellow"), 0, COLORS);
        var clockwise = List.of(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE);
        var order = List.of(clockwise.get(0));
        var finishers = new ArrayList<>(order);
        for (int rank = 0; rank < 3; rank++) {
            var player = game.current();
            assertEquals(clockwise.get(rank), player.color());
            int last = game.board().path(player.color()).size() - 1;
            player.pieces().subList(0, 3).forEach(piece -> piece.place(game.board(), last));
            var piece = player.pieces().get(3);
            piece.place(game.board(), last - 1);
            assertEquals(3, player.finishedCount());
            assertFalse(player.hasFinished());
            engine.roll(game, dice(1));
            assertEquals(Set.of(piece.id()), game.legalPieceIds());
            assertTrue(engine.move(game, piece.id()).finished());
            assertEquals(4, player.finishedCount());
            assertTrue(player.hasFinished());
            assertEquals(last, piece.pathIndex());
            if (rank < 2) {
                assertEquals(finishers, game.ranking());
                assertNotEquals(GameSession.Phase.FINISHED, game.phase());
                engine.completeMove(game);
                assertFalse(game.current().hasFinished());
                finishers.add(clockwise.get(rank + 1));
            }
        }
        var remaining = COLORS.stream().filter(color -> !finishers.contains(color)).findFirst().orElseThrow();
        finishers.add(remaining);
        assertEquals(finishers, game.ranking());
        assertEquals(GameSession.Phase.FINISHED, game.phase());
        assertEquals(0, game.findPlayer(remaining).finishedCount());
        var afterFinish = snapshot(game);
        assertThrows(IllegalStateException.class, () -> engine.roll(game, dice(6)));
        assertEquals(afterFinish, snapshot(game));
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void mandatoryRollRejectsHumanPassAndAiUsesOnlyLegalSelections(Difficulty difficulty) {
        var game = engine.start(difficulty, List.of("Red", "Blue"), 0, COLORS.subList(0, 2));
        engine.roll(game, dice(6));
        var before = snapshot(game);
        assertEquals(4, game.legalPieceIds().size());
        assertThrows(IllegalStateException.class, () -> engine.pass(game));
        assertEquals(before, snapshot(game));
        for (var level : List.of(AiLevel.EASY, AiLevel.MEDIUM, AiLevel.HARD)) {
            var choice = AiMoveStrategy.forLevel(level).choose(engine, game, new Random(37));
            assertTrue(game.legalPieceIds().contains(choice));
            assertEquals(before, snapshot(game));
        }
        var piece = game.current().pieces().get(0);
        engine.move(game, piece.id());
        var after = snapshot(game);
        assertThrows(IllegalArgumentException.class, () -> engine.move(game, piece.id()));
        assertEquals(after, snapshot(game));
        assertEquals(game.board().start(piece.color()), piece.squareId(game.board()));
        assertEquals(1, game.pendingExtraRolls());
    }

    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"MEDIUM", "HARD"})
    void opponentSelectionUsesOneD6AcrossInvalidAndRepeatedSelections(Difficulty difficulty) {
        var game = engine.startNewGame(difficulty, List.of("Red", "Blue", "Green"), 0,
                COLORS.subList(0, 3), new Random(27));
        var path = game.board().path(PlayerColor.RED);
        int destination = IntStream.range(1, path.size() - 7)
                .filter(i -> "surprise".equals(game.board().cell(path.get(i)).symbol()))
                .findFirst().orElseThrow();
        var trigger = game.findPiece("red-0");
        var target = game.findPiece("blue-0");
        trigger.place(game.board(), destination - 1);
        target.place(game.board(), 12);
        engine.roll(game, dice(1));
        assertEquals(path.get(destination), engine.move(game, trigger.id()).squareId());

        var bounds = new ArrayList<Integer>();
        var die = new Random() {
            @Override public int nextInt(int bound) {
                bounds.add(bound);
                return 4;
            }
        };
        var selection = engine.beginOpponentBackward(game, trigger.id(), die);
        assertEquals(List.of(6), bounds);
        assertEquals(5, selection.die());
        assertEquals(Set.of(target.id()), selection.targets());
        var before = snapshot(game);
        assertThrows(IllegalArgumentException.class, () -> engine.applyOpponentBackward(game, "green-0"));
        assertThrows(IllegalStateException.class, () -> engine.beginOpponentBackward(game, trigger.id(), die));
        assertEquals(before, snapshot(game));
        assertEquals(List.of(6), bounds);
        assertEquals(-3, engine.applyOpponentBackward(game, target.id()).steps());
        assertEquals(9, target.pathIndex());
        assertEquals(destination, trigger.pathIndex());
        var after = snapshot(game);
        assertTrue(game.pendingOpponentBackwardSelection().isEmpty());
        assertThrows(IllegalStateException.class, () -> engine.applyOpponentBackward(game, target.id()));
        assertEquals(after, snapshot(game));
        assertEquals(List.of(6), bounds);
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

    private static List<?> snapshot(GameSession game) {
        return List.of(game.currentIndex(), game.turn(), game.phase(), game.dice(), game.consecutiveSixes(),
                Set.copyOf(game.legalPieceIds()), game.pendingExtraRolls(), game.isUltraNextRoll(),
                game.temporaryEffectDepth(), game.pendingOpponentBackwardSelection(), game.ranking().stream().toList(),
                game.players().stream().map(player -> game.hasSkippedTurn(player.color())).toList(),
                game.players().stream().flatMap(player -> player.pieces().stream())
                        .map(piece -> List.of(piece.id(), piece.color(), piece.state(), piece.pathIndex())).toList(),
                List.copyOf(game.events()));
    }
}
