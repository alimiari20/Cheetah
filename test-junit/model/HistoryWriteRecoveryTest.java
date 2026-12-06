package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class HistoryWriteRecoveryTest {
    @Test
    void failedHistoryWriteLeavesCompletedGameAvailableForRetry(@TempDir Path directory) throws IOException {
        var engine = new GameEngine(new BoardRepository());
        var game = engine.start(Difficulty.EASY, List.of("Red", "Blue"));
        int finish = game.board().path(game.current().color()).size() - 1;
        var pieces = game.current().pieces();
        pieces.get(0).place(game.board(), finish - 1);
        for (var piece : pieces.subList(1, 4)) piece.place(game.board(), finish);
        engine.roll(game, new Random() { @Override public int nextInt(int bound) { return 0; } });
        engine.move(game, pieces.get(0).id());
        assertEquals(GameSession.Phase.FINISHED, game.phase());
        var ranking = List.copyOf(game.ranking());

        var parent = Files.writeString(directory.resolve("occupied"), "unrelated file");
        var file = parent.resolve("history.csv");
        var repository = new HistoryRepository(file);
        assertThrows(IOException.class, () -> repository.save(game));
        assertEquals("unrelated file", Files.readString(parent));
        assertEquals(ranking, game.ranking());
        assertEquals(GameSession.Phase.FINISHED, game.phase());

        Files.move(parent, directory.resolve("preserved"));
        var saved = repository.save(game);
        assertEquals(1, saved.gameId());
        assertEquals("Red > Blue", saved.ranking());
        assertEquals(List.of(saved), repository.readEntries());
        assertEquals("unrelated file", Files.readString(directory.resolve("preserved")));
    }
}
