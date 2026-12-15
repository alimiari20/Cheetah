package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

/** Raghad Tarabeh / Iteration 3: match setup and turn order (SRS 3.2.1, 3.2.3). */
class GameSetupTurnTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    // UT-RT-65
    @ParameterizedTest
    @CsvSource({"EASY,2", "EASY,3", "EASY,4", "MEDIUM,2", "MEDIUM,3", "MEDIUM,4", "HARD,2", "HARD,3", "HARD,4"})
    void everyPlayerStartsWithFourHeroesInTheCastle(Difficulty difficulty, int count) {
        var names = List.of("A", "B", "C", "D").subList(0, count);
        var game = engine.start(difficulty, names);
        assertEquals(names, game.players().stream().map(Player::name).toList());
        for (Player player : game.players()) {
            assertEquals(4, player.pieces().size());
            assertTrue(player.pieces().stream().allMatch(piece -> piece.state() == Piece.State.CASTLE));
        }
        assertEquals(GameSession.Phase.ROLL, game.phase());
    }

    // UT-RT-66
    @Test
    void twoPlayersCannotChooseTheSameColour() {
        var names = List.of("A", "B");
        for (List<PlayerColor> colours : Arrays.asList(null, List.of(RED), List.of(RED, RED), Arrays.asList(RED, null))) {
            assertEquals("Each player must have a unique color", assertThrows(IllegalArgumentException.class,
                    () -> engine.start(Difficulty.EASY, names, 0, colours)).getMessage());
        }
    }

    // UT-RT-67
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void theLevelStaysTheSameAfterManyTurns(Difficulty difficulty) {
        var game = engine.start(difficulty, List.of("A", "B", "C"));
        for (int turn = 0; turn < 12; turn++) rollAndPass(game);
        assertEquals(13, game.turn());
        assertEquals(difficulty, game.difficulty());
        assertEquals(difficulty.boardSize(), game.board().size());
    }

    // UT-RT-68
    @Test
    void aNewGameKeepsNothingFromTheLastGame() {
        var names = List.of("A", "B");
        var last = engine.start(Difficulty.EASY, names);
        engine.roll(last, die(6));
        engine.move(last, "red-0");
        engine.completeMove(last);
        assertEquals(1, last.consecutiveSixes());

        var game = engine.start(Difficulty.EASY, names);
        assertEquals(1, game.turn());
        assertEquals(RED, game.current().color());
        assertNull(game.dice());
        assertEquals(0, game.consecutiveSixes());
        assertEquals(0, game.pendingExtraRolls());
        assertTrue(game.ranking().isEmpty());
        assertTrue(game.legalPieceIds().isEmpty());
        assertEquals(Piece.State.CASTLE, game.findPiece("red-0").state());
        assertEquals(Piece.State.TRACK, last.findPiece("red-0").state(), "the last game is not changed");
    }

    // UT-RT-69
    @ParameterizedTest
    @CsvSource({"2", "3", "4"})
    void theTurnGoesRoundEveryPlayerAndBackToTheFirst(int count) {
        var game = engine.start(Difficulty.EASY, List.of("A", "B", "C", "D").subList(0, count));
        var order = game.players().stream().map(Player::color)
                .sorted(java.util.Comparator.comparingInt(Enum::ordinal)).toList();
        int first = order.indexOf(game.current().color());
        for (int turn = 0; turn <= count; turn++) {
            assertEquals(order.get((first + turn) % count), game.current().color());
            rollAndPass(game);
        }
    }

    // UT-RT-70
    @Test
    void aPlayerCannotMoveTheHeroOfAnotherPlayer() {
        var game = engine.start(Difficulty.EASY, List.of("A", "B"), 0, List.of(RED, BLUE));
        game.findPiece("blue-0").place(game.board(), 0);
        engine.roll(game, die(6));
        assertThrows(RuntimeException.class, () -> engine.move(game, "blue-0"));
        assertEquals(0, game.findPiece("blue-0").pathIndex());
        assertEquals(RED, game.current().color());
        assertEquals(GameSession.Phase.SELECT_PIECE, game.phase(), "Red can still choose a hero");
        engine.move(game, "red-0");
        assertEquals(0, game.findPiece("red-0").pathIndex());
    }

    // UT-RT-71
    @Test
    void thePlayerCannotRollAgainBeforeChoosingAHero() {
        var game = engine.start(Difficulty.EASY, List.of("A", "B"));
        engine.roll(game, die(6));
        assertThrows(IllegalStateException.class, () -> engine.roll(game, die(3)));
        assertEquals(6, game.dice().regular());
        assertEquals(1, game.pendingExtraRolls());
        assertEquals(1, game.consecutiveSixes());
    }

    // UT-RT-72
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void afterTwoSixesTheThirdIsCancelledAndNoHeroLeavesTheCastle(Difficulty difficulty) {
        var game = engine.start(difficulty, List.of("A", "B"), 0, List.of(RED, BLUE));
        for (int six = 1; six <= 2; six++) {
            engine.roll(game, die(6));
            assertEquals(six, game.consecutiveSixes());
            // a different hero leaves the castle each time, so a third one could leave as well
            engine.move(game, "red-" + six);
            engine.completeMove(game);
            assertEquals(RED, game.current().color(), "a six gives another roll");
        }
        var before = game.players().get(0).pieces().stream().map(Piece::pathIndex).toList();
        engine.roll(game, die(6));
        assertEquals(before, game.players().get(0).pieces().stream().map(Piece::pathIndex).toList());
        assertEquals(BLUE, game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertEquals(0, game.consecutiveSixes());
        assertEquals(0, game.pendingExtraRolls());
    }

    /** All heroes are in the castle, so a roll of 1 cannot move any of them. */
    private void rollAndPass(GameSession game) {
        engine.roll(game, die(1));
        engine.pass(game);
    }

    /** The regular die always shows this number; the Boost die shows 1 (no movement on the track). */
    private static Random die(int face) {
        return new Random() {
            private boolean regular = true;
            @Override public int nextInt(int bound) {
                boolean now = regular;
                regular = false;
                return now ? face - 1 : 0;
            }
        };
    }
}
