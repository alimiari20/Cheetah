package model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Why a hero of the current player cannot move: the reason shown when the mouse is over it. */
class MoveBlockTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    // UT-RT-13
    @Test
    void aCastleHeroNeedsASix() {
        GameSession game = easyGame();
        game.findPiece("red-0").place(game.board(), 0);
        engine.roll(game, dice(3, 1));
        assertEquals(GameEngine.MoveBlock.CASTLE_NEEDS_SIX, GameEngine.moveBlock(game, game.findPiece("red-1")));
    }

    // UT-RT-14
    @Test
    void aHeroThatCanMoveHasNoReason() {
        GameSession game = easyGame();
        game.findPiece("red-0").place(game.board(), 0);
        engine.roll(game, dice(3, 1));
        assertTrue(game.legalPieceIds().contains("red-0"));
        assertNull(GameEngine.moveBlock(game, game.findPiece("red-0")));
    }

    // UT-RT-15
    @Test
    void thereIsNoReasonBeforeTheRoll() {
        GameSession game = easyGame();
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertNull(GameEngine.moveBlock(game, game.findPiece("red-0")));
    }

    // UT-RT-16
    @Test
    void anOpponentHeroHasNoReason() {
        GameSession game = easyGame();
        game.findPiece("red-0").place(game.board(), 0);
        engine.roll(game, dice(3, 1));
        assertNull(GameEngine.moveBlock(game, game.findPiece("green-0")));
    }

    // UT-RT-17
    @Test
    void aRollPastTheEndNeedsAnExactRoll() {
        GameSession game = easyGame();
        int last = game.board().path(PlayerColor.RED).size() - 1;
        game.findPiece("red-0").place(game.board(), last - 2);
        engine.roll(game, dice(5, 1));
        assertEquals(GameEngine.MoveBlock.EXACT_ROLL_HOME, GameEngine.moveBlock(game, game.findPiece("red-0")));
    }

    // UT-RT-18
    @Test
    void aBoostOfOneGivesNoMovementOnTheSharedTrack() {
        GameSession game = engine.start(Difficulty.MEDIUM, List.of("Red", "Green"));
        game.findPiece("red-0").place(game.board(), 0);
        engine.roll(game, dice(4, 1));
        assertEquals(GameEngine.MoveBlock.NO_MOVEMENT, GameEngine.moveBlock(game, game.findPiece("red-0")));
    }

    // UT-RT-19
    @Test
    void aDoubleBlockOnTheNextSquareStopsTheHero() {
        GameSession game = easyGame();
        game.findPiece("red-0").place(game.board(), 0);
        putGreenPairOn(game, game.board().path(PlayerColor.RED).get(1));
        engine.roll(game, dice(3, 1));
        assertEquals(GameEngine.MoveBlock.BLOCK_AHEAD, GameEngine.moveBlock(game, game.findPiece("red-0")));
    }

    // UT-RT-20
    @Test
    void aDoubleBlockOnTheStartSquareKeepsTheCastleClosed() {
        GameSession game = easyGame();
        putGreenPairOn(game, game.board().start(PlayerColor.RED));
        engine.roll(game, dice(6, 1));
        assertEquals(GameEngine.MoveBlock.START_BLOCKED, GameEngine.moveBlock(game, game.findPiece("red-0")));
    }

    private GameSession easyGame() {
        return engine.start(Difficulty.EASY, List.of("Red", "Green"));
    }

    private static void putGreenPairOn(GameSession game, String square) {
        int index = game.board().path(PlayerColor.GREEN).indexOf(square);
        assertTrue(index >= 0, "Green's route passes " + square);
        game.findPiece("green-0").place(game.board(), index);
        game.findPiece("green-1").place(game.board(), index);
    }

    /** Dice that always show the given faces: the regular die has 6 sides, the Boost die 3. */
    private static Random dice(int regular, int boost) {
        return new Random() {
            @Override public int nextInt(int bound) { return bound == 6 ? regular - 1 : Math.min(bound, boost) - 1; }
        };
    }
}
