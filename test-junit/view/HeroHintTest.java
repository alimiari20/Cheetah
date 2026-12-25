package view;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import model.*;
import org.junit.jupiter.api.Test;

/** Why a hero cannot move, in the words that the player reads: every reason in a position where it is true. */
class HeroHintTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());
    private final GameSession game = engine.start(Difficulty.EASY, List.of("Ana", "Ben"), 0, List.of(RED, GREEN));
    private final List<String> red = game.board().path(RED), green = game.board().path(GREEN);

    @Test
    void aDoubleBlockOnTheStartSquareKeepsAHeroInTheCastle() {
        int start = green.indexOf(red.get(0));
        Positions.place(game, "green-0", start);
        Positions.place(game, "green-1", start);
        Positions.roll(engine, game, 6);
        assertEquals("An opponent's double block is on your start square.", hint("red-0"));
    }

    @Test
    void aDoubleBlockOnTheNextSquareStopsAHero() {
        int next = green.indexOf(red.get(5));
        Positions.place(game, "red-0", 4);
        Positions.place(game, "green-0", next);
        Positions.place(game, "green-1", next);
        Positions.roll(engine, game, 3);
        assertEquals("A double block stops this hero on the next square.", hint("red-0"));
    }

    @Test
    void homeNeedsTheExactRollAndAHeroAtHomeIsDone() {
        Positions.place(game, "red-0", red.size() - 2);
        Positions.place(game, "red-1", red.size() - 1);
        Positions.roll(engine, game, 5);
        assertEquals("You need an exact roll to reach Home.", hint("red-0"));
        assertEquals("This hero is already Home.", hint("red-1"));
    }

    @Test
    void aHeroThatIsStoppedOnTheWayWaitsForOneThatCanGoAllTheWay() {
        int block = green.indexOf(red.get(8));
        Positions.place(game, "red-0", 5);
        Positions.place(game, "red-1", 20);
        Positions.place(game, "green-0", block);
        Positions.place(game, "green-1", block);
        Positions.roll(engine, game, 4);
        assertEquals("Another hero can make a full move. Pick a glowing hero.", hint("red-0"));
        assertNull(hint("red-1"), "this one can move");
        assertNull(hint("green-0"), "no hint for a hero of another player");
    }

    private String hint(String hero) { return GameFrame.blockedPieceText(game, hero); }
}
