package model;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The way of the cheetah to heroes that it cannot reach in one run. */
class CheetahPathTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    /** A hero alone on either side, equally far: the choice may not depend on who sits first at the table. */
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void betweenTwoEquallyNearHeroesTheSeatsDoNotDecide(Difficulty difficulty) {
        List<List<String>> plans = new ArrayList<>();
        for (boolean swapped : new boolean[] {false, true}) {
            GameSession game = hunt(difficulty);
            List<String> path = game.board().path(GREEN);
            int at = path.indexOf(game.cheetah().square()), distance = evenDistance(game, at);
            place(game, swapped ? "green-0" : "red-0", path.get(at + distance));
            place(game, swapped ? "red-0" : "green-0", path.get(at - distance));
            game.cheetah().planNextRun(game);
            plans.add(game.cheetah().plan());
        }
        assertEquals(CheetahHunt.speed(difficulty), plans.get(0).size());
        assertEquals(plans.get(0), plans.get(1));
    }

    /** Two heroes together close the short way: the cheetah takes the free way round instead of waiting at the block. */
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void aClosedWayIsAvoidedWhenAnotherWayIsFree(Difficulty difficulty) {
        GameSession game = hunt(difficulty);
        List<String> path = game.board().path(GREEN);
        int at = path.indexOf(game.cheetah().square());
        place(game, "red-0", path.get(at + 1));
        place(game, "red-1", path.get(at + 1));
        place(game, "green-0", path.get(at + evenDistance(game, at)));
        game.cheetah().planNextRun(game);
        assertEquals(CheetahHunt.speed(difficulty), game.cheetah().plan().size());
        assertFalse(game.cheetah().plan().contains(path.get(at + 1)));
    }

    @Test
    void aPlayerWhoBringsAllHeroesHomeIsNamedInTheTeamMatch() {
        GameSession game = hunt(Difficulty.EASY);
        int home = game.board().path(RED).size() - 1;
        for (int i = 0; i < 4; i++) game.findPiece("red-" + i).place(game.board(), i == 0 ? home - 1 : home);
        engine.shiftPiece(game, game.findPiece("red-0"), 1);
        assertTrue(game.events().stream().anyMatch(event -> event.endsWith("Ana brought all four heroes Home!")));
        assertNotEquals(GameSession.Phase.FINISHED, game.phase(), "the team still plays for Ben");
    }

    private GameSession hunt(Difficulty difficulty) {
        GameSession game = engine.start(difficulty, List.of("Ana", "Ben"), 0, List.of(RED, GREEN));
        GameEngine.releaseCheetah(game, new Random(1));
        return game;
    }

    /** The nearest distance out of its reach at which the squares on both sides protect nobody. */
    private static int evenDistance(GameSession game, int at) {
        List<String> path = game.board().path(GREEN);
        for (int d = CheetahHunt.speed(game.difficulty()) + 1; ; d++) {
            if (!game.board().isSafe(path.get(at + d)) && !game.board().isSafe(path.get(at - d))) return d;
        }
    }

    private static void place(GameSession game, String hero, String square) {
        Piece piece = game.findPiece(hero);
        int at = piece.route(game.board()).indexOf(square);
        assertTrue(at >= 0, square + " is not on the way of " + hero);
        piece.place(game.board(), at);
    }
}
