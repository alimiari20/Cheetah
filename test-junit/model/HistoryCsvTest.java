package model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class HistoryCsvTest {
    /** First line of the course template "History-DataBase Tempalte - Game.csv" (Moodle). */
    private static final String COURSE_HEADER = "gameID,difficulty,timestamp(DD/MM/YYYY; HH:MM:SS),1st_place_name,"
            + "2nd_place_name,3rd_place_name,4rd_place_name,game_duration(HH:MM:SS)";
    private static final String SHORT_HEADER = "gameID,difficulty,timestamp,1st_place_name,"
            + "2nd_place_name,3rd_place_name,4rd_place_name,game_duration";

    @TempDir Path directory;
    private Path file;
    private HistoryRepository history;
    private GameEngine engine;

    @BeforeEach
    void openEmptyHistory() {
        file = directory.resolve("history.csv");
        history = new HistoryRepository(file);
        engine = new GameEngine(new BoardRepository());
    }

    private GameSession complete(List<String> names) {
        var game = engine.start(Difficulty.EASY, names);
        Random one = new Random() {
            @Override public int nextInt(int bound) { return 0; }
        };
        for (int turn = 0; turn < names.size() - 1; turn++) {
            var player = game.current();
            int finish = game.board().path(player.color()).size() - 1;
            for (Piece piece : player.pieces()) piece.place(game.board(), finish);
            Piece last = player.pieces().get(3);
            last.place(game.board(), finish - 1);
            engine.roll(game, one);
            engine.move(game, last.id());
            engine.completeMove(game);
        }
        assertEquals(GameSession.Phase.FINISHED, game.phase(), "All but the last player finished");
        return game;
    }

    @Test
    void unsupportedAtomicReplacementPreservesHistoryAndAllowsRetry() throws IOException {
        var first = history.save(complete(List.of("One", "Two")));
        byte[] before = Files.readAllBytes(file);
        var game = complete(List.of("Three", "Four"));
        var unsupported = new HistoryRepository(file, (from, to) -> {
            throw new java.nio.file.AtomicMoveNotSupportedException(from.toString(), to.toString(), "fixture");
        });
        assertThrows(java.nio.file.AtomicMoveNotSupportedException.class, () -> unsupported.save(game));
        assertArrayEquals(before, Files.readAllBytes(file));
        var retry = history.save(game);
        assertEquals(List.of(retry, first), history.readEntries());
        assertEquals(java.time.Duration.between(game.started(), game.finished()).toSeconds(), retry.seconds());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1,easy,missing-fields", "1,easy,01/12/2026; 12:00:00,A,B,,,01:60:03",
            "1,easy,01/12/2026; 12:00:00,A,,C,,00:00:00",
            "1,easy,31/02/2026; 12:00:00,A,B,,,00:00:00",
            "1,unknown,01/12/2026; 12:00:00,A,B,,,00:00:00",
            "1,easy,01/12/2026; 12:00:00,A\"BC\",B,,,00:00:00",
            "1,easy,01/12/2026; 12:00:00,\"A\"BC,B,,,00:00:00"})
    void malformedRowIsReportedAndCannotBeOverwrittenByALaterSave(String row) throws IOException {
        var original = HistoryRepository.HEADER + "\n" + row + "\n";
        Files.writeString(file, original);
        assertEquals("Invalid history record 2.", assertThrows(IOException.class, history::readEntries).getMessage());
        assertThrows(IOException.class, () -> history.save(complete(List.of("Alpha", "Beta"))));
        Path exported = directory.resolve("export.csv");
        assertThrows(IOException.class, () -> history.export(exported));
        assertFalse(Files.exists(exported));
        assertEquals(original, Files.readString(file));
    }

    @Test
    void spreadsheetFormulaPrefixIsEscapedOnDiskAndRestoredForDisplay() throws IOException {
        var game = complete(List.of("=Red", "@Blue"));
        history.save(game);
        assertTrue(Files.readString(file).contains(",'=Red,'@Blue,,,"));
        assertEquals(List.of("=Red", "@Blue"), history.readEntries().get(0).placements());
    }

    @Test
    void replayRequiresTheSameIndividualPlacementsWhenNamesContainSeparators() throws IOException {
        var entry = history.save(complete(List.of("One", "Two > Team", "Three")));
        var other = complete(List.of("One", "Two", "Team > Three"));
        var replay = new ReplayRecorder(other, java.util.Map.of()).complete();
        var replays = new ReplayRepository(history);
        assertThrows(IOException.class, () -> replays.save(entry, replay));
        assertTrue(replays.load(entry).isEmpty());
    }

    @Test
    void twoRequestsForOneMatchReturnTheSameReceipt() throws IOException {
        var game = complete(List.of("One", "Two"));
        var first = history.save(game);
        var second = new HistoryRepository(file).save(game);
        assertEquals(first, second);
        assertEquals(List.of(first), history.readEntries());
    }

    @Test
    void identicalResultsFromSeparateGamesHaveSeparateIds() throws IOException {
        var names = List.of("One", "Two");
        var first = history.save(complete(names));
        var second = history.save(complete(names));
        assertEquals(first.gameId() + 1, second.gameId());
        assertEquals(List.of(second, first), history.readEntries());
    }

    @Test
    void unfinishedGameLeavesExistingHistoryIntact() throws IOException {
        var names = List.of("One", "Two");
        var completed = history.save(complete(names));
        var interrupted = engine.start(Difficulty.EASY, names);
        assertThrows(IllegalStateException.class, () -> history.save(interrupted));
        assertEquals(List.of(completed), new HistoryRepository(file).readEntries());
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4})
    void exportsAllAndOnlyRankedPlayersInTheRequiredColumns(int count) throws IOException {
        var names = List.of("Ali", "לנה", "Green", "Yellow").subList(0, count);
        var entry = history.save(complete(names));
        Path export = directory.resolve("export.csv");
        new HistoryRepository(file).export(export);
        var lines = Files.readAllLines(export);
        assertEquals(COURSE_HEADER, lines.get(0));
        var fields = List.of(lines.get(1).split(",", -1));
        assertEquals(8, fields.size());
        assertEquals(List.of("1", "easy"), fields.subList(0, 2));
        assertTrue(fields.get(2).matches("\\d{2}/\\d{2}/\\d{4}; \\d{2}:\\d{2}:\\d{2}"));
        assertEquals(names, fields.subList(3, 3 + count));
        assertTrue(fields.subList(3 + count, 7).stream().allMatch(String::isEmpty));
        assertTrue(fields.get(7).matches("\\d{2}:\\d{2}:\\d{2}"));
        assertEquals(List.of(entry), new HistoryRepository(export).readEntries());
    }

    @Test
    void multilineQuotedUnicodeNameRoundTripsInOneRecord() throws IOException {
        String winner = "עלי, \"Ali\"\r\nMiari > Team";
        history.save(complete(List.of(winner, "'=Blue")));
        var saved = new HistoryRepository(file).readEntries();
        assertEquals(1, saved.size());
        assertEquals(winner, saved.get(0).winner());
        assertEquals(List.of(winner, "'=Blue"), saved.get(0).placements());
        assertEquals(winner + " > '=Blue", saved.get(0).ranking());
    }

    @Test
    void shortHeaderBecomesTheCourseHeaderAndKeepsEveryGame() throws IOException {
        String rows = "8,easy,01/12/2026; 01:02:03,'=A,\"B, C\",,,00:01:30\n";
        Files.writeString(file, SHORT_HEADER + "\n" + rows);
        var entry = history.readEntries().get(0);
        assertEquals(8, entry.gameId());
        assertEquals(List.of("=A", "B, C"), entry.placements());
        assertEquals(List.of(COURSE_HEADER, rows.stripTrailing()), Files.readAllLines(file));
        assertEquals(SHORT_HEADER + "\n" + rows, Files.readString(directory.resolve("history.csv.bak")));
        assertEquals(9, history.save(complete(List.of("A", "B"))).gameId());
    }

    @Test
    void courseTemplateFileIsReadWithoutChangingItsHeader() throws IOException {
        String template = COURSE_HEADER + "\r\n1,hard,19/10/2026;12:01:00 ,Mor,Noy,Safa,Muhammed,01:05:04";
        Files.writeString(file, template);
        var entry = history.readEntries().get(0);
        assertEquals("19/10/2026; 12:01:00", entry.date());
        assertEquals(List.of("Mor", "Noy", "Safa", "Muhammed"), entry.placements());
        assertEquals(template, Files.readString(file));
        assertEquals(2, history.save(complete(List.of("A", "B"))).gameId());
        assertEquals(COURSE_HEADER, Files.readAllLines(file).get(0));
    }
}
