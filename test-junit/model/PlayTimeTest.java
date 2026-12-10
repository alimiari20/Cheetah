package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The play time of a match leaves out the time the pause screen was open (on screen and in the history file). */
class PlayTimeTest {
    @TempDir Path directory;
    private final GameEngine engine = new GameEngine(new BoardRepository());

    private GameSession newGame() {
        return engine.start(Difficulty.EASY, List.of("One", "Two"));
    }

    private static Instant at(GameSession game, long seconds) {
        return game.started().plusSeconds(seconds);
    }

    // PT-01
    @Test
    void withoutAPauseThePlayTimeIsTheTimeSinceTheStart() {
        GameSession game = newGame();
        assertEquals(Duration.ofSeconds(90), game.playTime(at(game, 90)));
        assertFalse(game.clockPaused());
    }

    // PT-02
    @Test
    void aClosedPauseIsLeftOut() {
        GameSession game = newGame();
        game.pauseClock(at(game, 10));
        game.resumeClock(at(game, 40));
        assertEquals(Duration.ofSeconds(70), game.playTime(at(game, 100)));
    }

    // PT-03
    @Test
    void theClockDoesNotMoveWhileThePauseScreenIsOpen() {
        GameSession game = newGame();
        game.pauseClock(at(game, 10));
        assertTrue(game.clockPaused());
        assertEquals(Duration.ofSeconds(10), game.playTime(at(game, 50)));
        assertEquals(Duration.ofSeconds(10), game.playTime(at(game, 500)));
    }

    // PT-04
    @Test
    void aSecondPauseCallKeepsTheFirstPauseStart() {
        GameSession game = newGame();
        game.pauseClock(at(game, 10));
        game.pauseClock(at(game, 20));
        game.resumeClock(at(game, 30));
        assertEquals(Duration.ofSeconds(40), game.playTime(at(game, 60)), "20 paused seconds, not 10");
    }

    // PT-05
    @Test
    void resumingWithoutAPauseChangesNothing() {
        GameSession game = newGame();
        game.resumeClock(at(game, 30));
        assertEquals(Duration.ofSeconds(60), game.playTime(at(game, 60)));
    }

    // PT-06
    @Test
    void severalPausesAddUp() {
        GameSession game = newGame();
        game.pauseClock(at(game, 10));
        game.resumeClock(at(game, 20));
        game.pauseClock(at(game, 50));
        game.resumeClock(at(game, 80));
        assertEquals(Duration.ofSeconds(60), game.playTime(at(game, 100)), "100 seconds minus 10 and 30 paused");
    }

    // PT-07
    @Test
    void theClockStopsWhenTheMatchEnds() {
        GameSession game = complete(newGame());
        Duration atTheEnd = game.playTime(game.finished());
        assertEquals(atTheEnd, game.playTime(game.finished().plusSeconds(3600)));
        assertFalse(game.clockPaused());
    }

    // PT-08
    @Test
    void theHistoryFileSavesThePlayTimeWithoutThePause() throws Exception {
        GameSession game = newGame();
        game.pauseClock(Instant.now());
        Thread.sleep(1_100);                       // more than one second on the pause screen
        game.resumeClock(Instant.now());
        complete(game);
        var entry = new HistoryRepository(directory.resolve("history.csv")).save(game);
        assertTrue(Duration.between(game.started(), game.finished()).toSeconds() >= 1, "the paused second really passed");
        assertEquals(0, entry.seconds(), "the paused second is not saved as play time");
        assertEquals(game.playTime(game.finished()).toSeconds(), entry.seconds());
    }

    // PT-09
    @Test
    void aPauseStillOpenWhenTheMatchEndsIsClosedAtTheEnd() throws IOException {
        GameSession game = newGame();
        game.pauseClock(game.started());
        complete(game);
        assertFalse(game.clockPaused());
        assertEquals(Duration.ZERO, game.playTime(game.finished()));
    }

    /** Finishes every player but the last one with a roll of 1, as in HistoryCsvTest. */
    private GameSession complete(GameSession game) {
        Random one = new Random() {
            @Override public int nextInt(int bound) { return 0; }
        };
        int players = game.players().size();
        for (int turn = 0; turn < players - 1; turn++) {
            var player = game.current();
            int finish = game.board().path(player.color()).size() - 1;
            for (Piece piece : player.pieces()) piece.place(game.board(), finish);
            Piece last = player.pieces().get(3);
            last.place(game.board(), finish - 1);
            engine.roll(game, one);
            engine.move(game, last.id());
            engine.completeMove(game);
        }
        assertEquals(GameSession.Phase.FINISHED, game.phase());
        return game;
    }
}
