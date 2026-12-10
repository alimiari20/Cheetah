package view;

import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.GameSession;
import model.Piece;
import model.PlayerColor;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** What the board and the final rankings tell the player: landing square, Double Block and game time. */
class BoardInfoTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    // BI-01
    @Test
    void theLandingSquareIsTheSquareTheRollReaches() throws Exception {
        GameSession game = easyGame();
        place(game, "red-0", 4);
        engine.roll(game, die(3));
        BoardPanel board = boardFor(game);
        Piece hero = game.findPiece("red-0");
        assertEquals(hero.route(game.board()).get(7), board.landingSquare("red-0"));
    }

    // BI-02
    @Test
    void aHeroLeavingTheCastleLandsOnItsStartSquare() throws Exception {
        GameSession game = easyGame();
        engine.roll(game, die(6));
        BoardPanel board = boardFor(game);
        Piece hero = game.findPiece("red-1");
        assertEquals(Piece.State.CASTLE, hero.state());
        assertEquals(hero.route(game.board()).get(0), board.landingSquare("red-1"));
    }

    // BI-03
    @Test
    void noLandingSquareBeforeTheDiceAreRolled() throws Exception {
        GameSession game = easyGame();
        place(game, "red-0", 4);
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertNull(boardFor(game).landingSquare("red-0"));
    }

    // BI-04
    @Test
    void noLandingSquareForAnOpponentHero() throws Exception {
        GameSession game = easyGame();
        place(game, "red-0", 4);
        place(game, "green-0", 4);
        engine.roll(game, die(3));
        assertNull(boardFor(game).landingSquare("green-0"));
        assertNull(boardFor(game).landingSquare(null));
    }

    // BI-05
    @Test
    void twoHeroesOfOneTeamOnASquareAreADoubleBlock() {
        GameSession game = easyGame();
        assertEquals(PlayerColor.RED, BoardPanel.blockOwner(pieces(game, "red-0", "red-1")));
        assertEquals(PlayerColor.GREEN, BoardPanel.blockOwner(pieces(game, "green-0", "green-1", "green-2")));
    }

    // BI-06
    @Test
    void oneHeroOrHeroesOfDifferentTeamsAreNotABlock() {
        GameSession game = easyGame();
        assertNull(BoardPanel.blockOwner(pieces(game, "red-0")));
        assertNull(BoardPanel.blockOwner(pieces(game, "red-0", "green-0")));
        assertNull(BoardPanel.blockOwner(List.of()));
    }

    // BI-07
    @Test
    void theGameTimeIsWrittenAsMinutesAndSecondsOrWithHours() {
        assertEquals("00:00", GameFrame.clockText(Duration.ZERO));
        assertEquals("01:05", GameFrame.clockText(Duration.ofSeconds(65)));
        assertEquals("59:59", GameFrame.clockText(Duration.ofSeconds(3599)));
        assertEquals("1:02:05", GameFrame.clockText(Duration.ofSeconds(3725)));
    }

    // BI-08
    @Test
    void theFinalRankingsShowTheLevelAndTheGameTime() {
        GameSession game = engine.start(Difficulty.MEDIUM, List.of("Raghad", "Lana"));
        assertEquals("Difficulty: " + Difficulty.MEDIUM.label() + "   •   Game time: 12:34",
                GameFrame.matchSummary(game, "12:34"));
        assertEquals("Difficulty: " + Difficulty.MEDIUM.label(), GameFrame.matchSummary(game, null));
    }

    private GameSession easyGame() {
        return engine.start(Difficulty.EASY, List.of("Red", "Green"));
    }

    private static BoardPanel boardFor(GameSession game) {
        BoardPanel board = new BoardPanel();
        board.setSession(game);
        return board;
    }

    private static List<Piece> pieces(GameSession game, String... ids) {
        return java.util.Arrays.stream(ids).map(game::findPiece).toList();
    }

    /** A standard die that always shows this value. */
    private static Random die(int value) {
        return new Random() {
            @Override public int nextInt(int bound) { return value - 1; }
        };
    }

    /** Puts a hero on a square of its route (the model keeps this method inside its own package). */
    private static void place(GameSession game, String pieceId, int pathIndex) throws ReflectiveOperationException {
        Method place = Piece.class.getDeclaredMethod("place", model.Board.class, int.class);
        place.setAccessible(true);
        place.invoke(game.findPiece(pieceId), game.board(), pathIndex);
    }
}
