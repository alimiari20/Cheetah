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
    void durationRoundTripsWithoutWrappingAtClockBoundaries() {
        long[] seconds = {0, 59, 60, 3599, 3600, 360000};
        String[] formatted = {"00:00:00", "00:00:59", "00:01:00", "00:59:59", "01:00:00", "100:00:00"};
        for (int i = 0; i < seconds.length; i++) {
            assertEquals(formatted[i], HistoryRepository.duration(seconds[i]));
            assertEquals(seconds[i], HistoryRepository.parseDuration(formatted[i]));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1:02:03", "00:00:60", "-01:00:00", "00:00", "00:00:01.5"})
    void durationRejectsMalformedTimeComponents(String value) {
        assertThrows(IllegalArgumentException.class, () -> HistoryRepository.parseDuration(value));
    }

    @Test
    void durationRejectsTheFirstSecondBeyondLongRange() {
        assertEquals(Long.MAX_VALUE, HistoryRepository.parseDuration("2562047788015215:30:07"));
        assertThrows(ArithmeticException.class, () -> HistoryRepository.parseDuration("2562047788015215:30:08"));
    }

    @Test
    void exportingBeforeTheFirstMatchWritesOnlyTheHeader() throws IOException {
        Path destination = directory.resolve("empty.csv");
        assertTrue(history.readEntries().isEmpty());

        history.export(destination);

        assertEquals(List.of(HistoryRepository.HEADER), Files.readAllLines(destination));
        assertFalse(Files.exists(file));
    }

    @Test
    void exportingToTheHistoryFilePreservesItsOriginalBytes() throws IOException {
        String csv = HistoryRepository.HEADER + "\n1,easy,29/02/2024; 23:59:59,A,B,,,00:00:01";
        Files.writeString(file, csv);
        byte[] original = Files.readAllBytes(file);

        history.export(directory.resolve(".").resolve("history.csv"));

        assertArrayEquals(original, Files.readAllBytes(file));
    }

    @Test
    void appendingUsesTheMaximumIdAndExportsInStorageOrder() throws IOException {
        String first = "8,hard,01/01/2026; 00:00:01,A,B,,,00:00:01";
        String second = "3,easy,01/01/2026; 00:00:02,C,D,,,00:00:02";
        Files.writeString(file, HistoryRepository.HEADER + "\r\n" + first + "\r\n" + second);

        var saved = history.save(complete(List.of("E", "F")));
        assertEquals(9, saved.gameId());
        Path destination = directory.resolve("matches.csv");
        new HistoryRepository(file).export(destination);

        var rows = Files.readAllLines(destination);
        assertEquals(List.of(HistoryRepository.HEADER, first, second), rows.subList(0, 3));
        assertTrue(rows.get(3).startsWith("9,easy,"));
        var reopened = new HistoryRepository(destination).readEntries();
        assertEquals(List.of(9, 3, 8), reopened.stream().map(HistoryRepository.Entry::gameId).toList());
        assertEquals(saved, reopened.get(0));
    }

    @Test
    void exhaustingGameIdsCannotWrapOrOverwriteHistory() throws IOException {
        Files.writeString(file, HistoryRepository.HEADER + "\n2147483646,easy,01/01/2026; 00:00:00,A,B,,,00:01:00");
        assertEquals(Integer.MAX_VALUE, history.save(complete(List.of("C", "D"))).gameId());
        byte[] lastValid = Files.readAllBytes(file);
        var next = complete(List.of("E", "F"));

        var failure = assertThrows(IOException.class, () -> history.save(next));

        assertEquals("No game IDs available.", failure.getMessage());
        assertArrayEquals(lastValid, Files.readAllBytes(file));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "2147483648"})
    void invalidGameIdPreventsPartialResults(String id) throws IOException {
        String csv = HistoryRepository.HEADER + "\n1,easy,01/01/2026; 00:00:00,A,B,,,00:01:00\n"
                + id + ",hard,02/01/2026; 00:00:00,C,D,,,00:02:00";
        Files.writeString(file, csv);

        var failure = assertThrows(IOException.class, history::readEntries);

        assertEquals("Invalid history record 3.", failure.getMessage());
        assertEquals(csv, Files.readString(file));
    }

    @Test
    void duplicateNumericIdsPreserveHistoryAndPreviousExport() throws IOException {
        String csv = HistoryRepository.HEADER + "\n7,easy,01/01/2026; 00:00:00,A,B,,,00:01:00\n"
                + "007,hard,02/01/2026; 00:00:00,C,D,,,00:02:00";
        Files.writeString(file, csv);
        Path destination = Files.writeString(directory.resolve("export.csv"), "previous export");
        var game = complete(List.of("E", "F"));

        var failure = assertThrows(IOException.class, history::readEntries);
        assertEquals("Duplicate game ID", failure.getCause().getMessage());
        assertThrows(IOException.class, () -> history.save(game));
        assertThrows(IOException.class, () -> history.export(destination));

        assertEquals(csv, Files.readString(file));
        assertEquals("previous export", Files.readString(destination));
    }

    @Test
    void matchReceiptsAreScopedToTheNormalizedHistoryPath() throws IOException {
        var other = new HistoryRepository(directory.resolve("other.csv"));
        var prior = other.save(complete(List.of("First", "Second")));
        var game = complete(List.of("Red", "Blue"));
        var first = history.save(game);

        var alias = new HistoryRepository(directory.resolve("subfolder/../history.csv"));
        assertEquals(first, alias.save(game));
        var separate = other.save(game);

        assertEquals(1, first.gameId());
        assertEquals(2, separate.gameId());
        assertEquals(List.of(first), history.readEntries());
        assertEquals(List.of(separate, prior), other.readEntries());
    }

    @Test
    void concurrentSavesOfOneMatchProduceOneRecord() throws Exception {
        var game = complete(List.of("Anna", "Ben"));
        var gate = new java.util.concurrent.CyclicBarrier(2);
        var writers = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<HistoryRepository.Entry> save = () -> {
                var repository = new HistoryRepository(file);
                gate.await(10, java.util.concurrent.TimeUnit.SECONDS);
                return repository.save(game);
            };
            var first = writers.submit(save);
            var second = writers.submit(save);
            var entry = first.get(15, java.util.concurrent.TimeUnit.SECONDS);

            assertEquals(entry, second.get(15, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(List.of(entry), history.readEntries());
        } finally {
            writers.shutdownNow();
        }
    }

    @Test
    void exportDistinguishesSignedNamesFromLiteralApostrophes() throws IOException {
        var names = List.of("+One, Team", "-Two", "'Three", "'-Four");
        history.save(complete(names));
        Path destination = directory.resolve("players.csv");

        history.export(destination);

        assertTrue(Files.readString(destination).contains(",\"'+One, Team\",'-Two,''Three,''-Four,"));
        assertEquals(names, new HistoryRepository(destination).readEntries().get(0).placements());
    }

    @Test
    void truncatedQuotedRecordBlocksAppendUntilRepaired() throws IOException {
        String partial = HistoryRepository.HEADER + "\n5,easy,01/01/2026; 00:00:00,\"Team\r\nA";
        Files.writeString(file, partial);
        var game = complete(List.of("C", "D"));

        assertThrows(IOException.class, () -> history.save(game));
        assertEquals(partial, Files.readString(file));

        Files.writeString(file, partial + "\",B,,,00:01:00");
        var receipt = history.save(game);
        var rows = new HistoryRepository(file).readEntries();
        assertEquals(6, receipt.gameId());
        assertEquals(2, rows.size());
        assertEquals(receipt, rows.get(0));
        assertEquals("Team\r\nA", rows.get(1).winner());
    }

    @Test
    void invalidLegacyRowCannotPublishAPartialMigration() throws IOException {
        String legacy = "date,difficulty,players,winner,ranking,duration_seconds\n"
                + "2026-01-01T00:00:00Z,EASY,2,A,A > B,90\n"
                + "not-an-instant,HARD,2,C,C > D,60\n";
        Files.writeString(file, legacy);
        Path destination = directory.resolve("export.csv");

        assertThrows(IOException.class, () -> history.export(destination));

        assertEquals(legacy, Files.readString(file));
        assertFalse(Files.exists(directory.resolve("history.csv.bak")));
        assertFalse(Files.exists(destination));
    }

    @Test
    void interruptedMigrationCanRetryWithoutReplacingTheFirstBackup() throws IOException {
        String original = "date,difficulty,players,winner,ranking,duration_seconds\n"
                + "2026-01-01T00:00:00Z,EASY,2,A,A > B,90\n";
        Files.writeString(file, original);
        Path backup = directory.resolve("history.csv.bak");
        var interrupted = new HistoryRepository(file, (from, to) -> {
            throw new IOException("Interrupted migration");
        });

        assertThrows(IOException.class, interrupted::readEntries);
        assertEquals(original, Files.readString(file));
        assertEquals(original, Files.readString(backup));

        Files.writeString(file, original + "2026-01-02T00:00:00Z,HARD,2,C,C > D,60\n");
        var migrated = history.readEntries();
        assertEquals(List.of("C", "A"), migrated.stream().map(HistoryRepository.Entry::winner).toList());
        assertEquals(migrated, new HistoryRepository(file).readEntries());
        assertEquals(original, Files.readString(backup));
    }

    @Test
    void completedHistorySurvivesAFreshJvmAndAnotherMatch() throws Exception {
        var local = new HistoryRepository(directory.resolve(".cheetah-ludo/history.csv"));
        var first = local.save(complete(List.of("North", "South")));
        Path log = directory.resolve("restart.log");
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        var child = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Duser.home=" + directory, "-cp", classpath, HistoryCsvTest.class.getName(), directory.toString())
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertTrue(child.waitFor(45, java.util.concurrent.TimeUnit.SECONDS), "History restart timed out");
            assertEquals(0, child.exitValue(), new String(Files.readAllBytes(log), java.nio.charset.StandardCharsets.UTF_8));
        } finally {
            if (child.isAlive()) child.destroyForcibly().waitFor();
        }

        var rows = local.readEntries();
        assertEquals(2, rows.size());
        assertEquals(first, rows.get(1));
        assertEquals(2, rows.get(0).gameId());
        assertEquals(List.of("East", "West"), rows.get(0).placements());
    }

    public static void main(String[] args) throws IOException {
        assertEquals(Path.of(args[0]), Path.of(System.getProperty("user.home")));
        var repository = new HistoryRepository();
        var rows = repository.readEntries();
        assertEquals(1, rows.size());
        assertEquals(List.of("North", "South"), rows.get(0).placements());
        var fixture = new HistoryCsvTest();
        fixture.engine = new GameEngine(new BoardRepository());
        repository.save(fixture.complete(List.of("East", "West")));
    }

    @Test
    void reorderedPlacementHeadersCannotSilentlySwapTheWinner() throws IOException {
        String swapped = HistoryRepository.HEADER.replace("1st_place_name,2nd_place_name",
                "2nd_place_name,1st_place_name");
        String csv = swapped + "\n1,easy,01/01/2026; 00:00:00,B,A,,,00:01:00";
        Files.writeString(file, csv);
        var game = complete(List.of("C", "D"));

        assertThrows(IOException.class, history::readEntries);
        assertThrows(IOException.class, () -> history.save(game));

        assertEquals(csv, Files.readString(file));
        assertFalse(Files.exists(directory.resolve("history.csv.bak")));
    }

    @Test
    void malformedUtf8InANameCannotReplaceAGoodExport() throws IOException {
        Path destination = directory.resolve("export.csv");
        var saved = history.save(complete(List.of("Alice", "Bob")));
        history.export(destination);
        byte[] valid = Files.readAllBytes(destination);
        String prefix = HistoryRepository.HEADER + "\n1,easy,01/01/2026; 00:00:00,";
        byte[] broken = (prefix + "Alice,Bob,,,00:01:00").getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        broken[prefix.length()] = (byte) 0xFF;
        Files.write(file, broken);

        assertThrows(java.nio.charset.MalformedInputException.class, () -> history.export(destination));

        assertArrayEquals(broken, Files.readAllBytes(file));
        assertArrayEquals(valid, Files.readAllBytes(destination));
        assertEquals(List.of(saved), new HistoryRepository(destination).readEntries());
    }

    @Test
    void annotatedMigrationDistinguishesLiteralAndProtectiveApostrophes() throws IOException {
        String header = HistoryRepository.HEADER.replace("timestamp", "timestamp(DD/MM/YYYY; HH:MM:SS)")
                .replace("game_duration", "game_duration(HH:MM:SS)");
        Files.writeString(file, header + "\n2,thunder,01/12/2026;01:02:03,'Ali,'=Ben,,,00:00:30");
        Path destination = directory.resolve("legacy.csv");

        history.export(destination);

        assertTrue(Files.readString(destination).contains(",''Ali,'=Ben,,,"));
        var migrated = new HistoryRepository(destination).readEntries().get(0);
        assertEquals("THUNDER", migrated.difficulty());
        assertEquals(List.of("'Ali", "=Ben"), migrated.placements());
        assertEquals(List.of(migrated), history.readEntries());
    }

    private static final String LEGACY_HEADER = "date,difficulty,players,winner,ranking,duration_seconds\n";

    private void writeLegacyRow(String players, String winner, String ranking) throws IOException {
        Files.writeString(file, LEGACY_HEADER + "2026-01-01T00:00:00Z,EASY," + players + ","
                + winner + "," + ranking + ",90\n");
    }

    @Test
    void legacyWinnerContainingRankingSeparatorKeepsItsFullName() throws IOException {
        writeLegacyRow("2", "One > Team", "One > Team > Ben");
        byte[] original = Files.readAllBytes(file);

        var entry = history.readEntries().get(0);

        assertEquals(2, entry.players());
        assertEquals("One > Team", entry.winner());
        assertEquals(List.of("One > Team", "Ben"), entry.placements());
        assertArrayEquals(original, Files.readAllBytes(directory.resolve("history.csv.bak")));
    }

    @Test
    void contradictoryLegacyWinnerCannotReplaceHistory() throws IOException {
        writeLegacyRow("2", "Anne", "Ben > Anne");
        byte[] original = Files.readAllBytes(file);

        assertThrows(IOException.class, history::readEntries);

        assertArrayEquals(original, Files.readAllBytes(file));
        assertFalse(Files.exists(directory.resolve("history.csv.bak")));
    }

    @Test
    void twoPlayerLegacyRankingPreservesSeparatorsInSecondPlace() throws IOException {
        writeLegacyRow("2", "Ali", "Ali > Ben > Team");

        var entry = history.readEntries().get(0);

        assertEquals(2, entry.players());
        assertEquals(List.of("Ali", "Ben > Team"), entry.placements());
        assertTrue(Files.readAllLines(file).get(1).endsWith(",Ali,Ben > Team,,,00:01:30"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "1", "5", "-1", "two"})
    void invalidDeclaredLegacyPlayerCountPreventsMigration(String players) throws IOException {
        writeLegacyRow(players, "Ali", "Ali > Ben");
        byte[] original = Files.readAllBytes(file);

        assertThrows(IOException.class, history::readEntries);

        assertArrayEquals(original, Files.readAllBytes(file));
        assertFalse(Files.exists(directory.resolve("history.csv.bak")));
    }

    @Test
    void legacyRankingWithMissingPlayersCannotBeMigrated() throws IOException {
        writeLegacyRow("4", "Ali", "Ali > Ben > Carl");
        byte[] original = Files.readAllBytes(file);

        assertThrows(IOException.class, history::readEntries);

        assertArrayEquals(original, Files.readAllBytes(file));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Ali >  > Carl", "Ali > Ben > ", "Ali > Ben >   "})
    void legacyRankingRejectsEmptyPlacementNames(String ranking) throws IOException {
        writeLegacyRow("3", "Ali", ranking);
        byte[] original = Files.readAllBytes(file);

        assertThrows(IOException.class, history::readEntries);

        assertArrayEquals(original, Files.readAllBytes(file));
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 4})
    void ambiguousMultiplayerLegacyRankingPreservesOriginalHistory(int players) throws IOException {
        String ranking = players == 3 ? "Ali > Ben > Team > Carl" : "Ali > Ben > Team > Carl > Dana";
        writeLegacyRow(Integer.toString(players), "Ali", ranking);
        byte[] original = Files.readAllBytes(file);

        assertThrows(IOException.class, history::readEntries);

        assertArrayEquals(original, Files.readAllBytes(file));
        assertFalse(Files.exists(directory.resolve("history.csv.bak")));
    }

    @Test
    void overlappingLegacySeparatorsCannotChooseBetweenTwoValidRankings() throws IOException {
        // Either "Ben >" or "> Carl" could be the name containing the extra symbol.
        writeLegacyRow("3", "Ali", "Ali > Ben > > Carl");
        byte[] original = Files.readAllBytes(file);

        assertThrows(IOException.class, history::readEntries);

        assertArrayEquals(original, Files.readAllBytes(file));
    }

    @Test
    void invalidLegacyRankingCannotPartiallyMigrateEarlierValidGames() throws IOException {
        String legacy = LEGACY_HEADER
                + "2026-01-01T00:00:00Z,EASY,2,Ali,Ali > Ben,90\n"
                + "2026-01-02T00:00:00Z,HARD,3,Dana,Carl > Dana > Eve,60\n";
        Files.writeString(file, legacy);
        Path backup = Files.writeString(directory.resolve("history.csv.bak"), "earlier backup");
        Path destination = Files.writeString(directory.resolve("export.csv"), "earlier export");

        assertThrows(IOException.class, () -> history.export(destination));

        assertEquals(legacy, Files.readString(file));
        assertEquals("earlier backup", Files.readString(backup));
        assertEquals("earlier export", Files.readString(destination));
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 4})
    void migratedSeparatorNamesSurviveExportReopeningAndSubsequentSave(int players) throws IOException {
        var names = List.of("One > Team", "Ben", "Carl", "Dana").subList(0, players);
        writeLegacyRow(Integer.toString(players), names.get(0), String.join(" > ", names));
        byte[] original = Files.readAllBytes(file);
        Path destination = directory.resolve("export.csv");

        history.export(destination);
        var migrated = new HistoryRepository(destination).readEntries().get(0);
        assertEquals(names, migrated.placements());
        assertEquals(players, migrated.players());
        assertEquals(1, migrated.gameId());

        var next = new HistoryRepository(file).save(complete(List.of("East", "West")));
        assertEquals(2, next.gameId());
        assertEquals(List.of(next, migrated), new HistoryRepository(file).readEntries());
        assertEquals(List.of(migrated), new HistoryRepository(destination).readEntries());
        assertArrayEquals(original, Files.readAllBytes(directory.resolve("history.csv.bak")));

    void courseTemplateFileIsReadWithoutChangingItsHeader() throws IOException {
        String template = COURSE_HEADER + "\r\n1,hard,19/10/2026;12:01:00 ,Mor,Noy,Safa,Muhammed,01:05:04";
        Files.writeString(file, template);
        var entry = history.readEntries().get(0);
        assertEquals("19/10/2026; 12:01:00", entry.date());
        assertEquals(List.of("Mor", "Noy", "Safa", "Muhammed"), entry.placements());
        assertEquals(template, Files.readString(file));
        assertEquals(2, history.save(complete(List.of("A", "B"))).gameId());
        assertEquals(COURSE_HEADER, Files.readAllLines(file).get(0));
 main
    }
}
