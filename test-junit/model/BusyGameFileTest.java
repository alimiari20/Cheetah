package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static model.PlayerColor.BLUE;
import static model.PlayerColor.RED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Raghad Tarabeh / Iteration 3: the history, the questions and the replays are saved although another program
 * reads the old file. Windows refuses to replace a file that is open, for example during a virus scan.
 */
class BusyGameFileTest {
    @TempDir Path folder;
    private final GameEngine engine = new GameEngine(new BoardRepository());

    // UT-RT-165
    @Test
    void aGameIsAddedToTheHistoryWhenTheFileIsReadForAMoment() throws Exception {
        Path csv = folder.resolve("history.csv");
        var history = new HistoryRepository(csv);
        history.save(finishedGame());
        whileReading(csv, () -> history.save(finishedGame()));
        assertEquals(2, history.readEntries().size());
    }

    // UT-RT-166
    @Test
    void theQuestionsAreSavedWhenTheWorkbookIsReadForAMoment() throws Exception {
        var bank = new QuestionRepository(folder.resolve("questions.xlsx"));
        var fewer = bank.list().subList(1, bank.list().size());
        whileReading(bank.workbookPath(), () -> bank.saveAll(fewer));
        assertEquals(fewer, bank.list());
    }

    // UT-RT-167
    @Test
    void aReplayIsSavedAgainWhenTheFileIsReadForAMoment() throws Exception {
        var history = new HistoryRepository(folder.resolve("history.csv"));
        var replays = new ReplayRepository(history);
        var game = engine.start(Difficulty.EASY, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
        var recorder = new ReplayRecorder(game, Map.of());
        finish(game);
        recorder.record(Replay.Kind.MOVE);
        var replay = recorder.complete();
        var entry = history.save(game);
        replays.save(entry, replay);
        Path file;
        try (var saved = Files.list(folder.resolve("history.csv.replays"))) {
            file = saved.findFirst().orElseThrow();
        }
        whileReading(file, () -> replays.save(entry, replay));
        assertEquals(replay.frames(), replays.load(entry).orElseThrow().frames());
    }

    // UT-RT-168
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void aHistoryFileThatStaysOpenIsReportedAndTheGameCanBeSavedLater() throws Exception {
        Path csv = folder.resolve("history.csv");
        var history = new HistoryRepository(csv);
        history.save(finishedGame());
        var second = finishedGame();
        try (InputStream reader = Files.newInputStream(csv)) {
            assertThrows(IOException.class, () -> history.save(second));
        }
        assertEquals(1, history.readEntries().size());
        history.save(second);
        assertEquals(2, history.readEntries().size());
    }

    private GameSession finishedGame() {
        var game = engine.start(Difficulty.EASY, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
        finish(game);
        return game;
    }

    private void finish(GameSession game) {
        for (Piece piece : game.findPlayer(RED).pieces()) engine.finishPieceDirectly(game, piece);
        assertEquals(GameSession.Phase.FINISHED, game.phase());
    }

    private interface Save { void run() throws IOException; }

    /** Saves while another task has the old file open for 300 ms. */
    private static void whileReading(Path file, Save save) throws Exception {
        InputStream reader = Files.newInputStream(file);
        var closing = CompletableFuture.runAsync(() -> {
            try (reader) {
                Thread.sleep(300);
            } catch (IOException | InterruptedException failure) {
                throw new IllegalStateException(failure);
            }
        });
        try {
            save.run();
        } finally {
            closing.get(5, TimeUnit.SECONDS);
        }
    }
}
