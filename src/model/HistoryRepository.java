package model;

import storage.FileReplacement;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Local UTF-8 history in the eight-column course format. */
public final class HistoryRepository {
    private final Path historyFile;

    public ProfileRepository shop() {
        var db = database.DatabaseManager.forFile(historyFile);
        return db==null || !historyFile.endsWith("history.csv") ? null : new database.ProfileStore(db);
    }

    /** First line of the course template, copied exactly; the fixed schema must not be changed. */
    public static final String HEADER = "gameID,difficulty,timestamp(DD/MM/YYYY; HH:MM:SS),"
            + "1st_place_name,2nd_place_name,3rd_place_name,4rd_place_name,game_duration(HH:MM:SS)";
    /** Same columns without the formats, written by the game for a short time in December 2026. */
    private static final String SHORT_HEADER = "gameID,difficulty,timestamp,"
            + "1st_place_name,2nd_place_name,3rd_place_name,4rd_place_name,game_duration";
    private static final String OLD_HEADER = "date,difficulty,players,winner,ranking,duration_seconds";
    private static final int COLUMNS = 8;
    private static final Object SAVE_LOCK = new Object();
    // Sessions exist only in memory. A successful write is idempotent for that match and file.
    private static final Map<GameSession, Map<Path, Entry>> receipts = new WeakHashMap<>();
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("dd/MM/uuuu; HH:mm:ss", Locale.ROOT)
            .withResolverStyle(java.time.format.ResolverStyle.STRICT);

    public HistoryRepository() {
        this(Path.of(System.getProperty("user.home"), ".cheetah-ludo", "history.csv"));
    }
    @FunctionalInterface
    interface AtomicReplace { void move(Path from, Path to) throws IOException; }
    private final AtomicReplace atomicReplace;

    public HistoryRepository(Path file) {
        this(file, FileReplacement::replace);
    }

    HistoryRepository(Path file, AtomicReplace atomicReplace) {
        this.historyFile = file.toAbsolutePath().normalize();
        this.atomicReplace = atomicReplace;
    }

    public database.DatabaseManager teamDatabase() throws IOException {
        var db=database.DatabaseManager.forFile(historyFile);
        if(db==null)throw new IOException("The profile database is unavailable.");
        return db;
    }
    public List<Properties> teamEntries(boolean completed) throws IOException {
        return database.MatchStore.teams(teamDatabase(),completed,null);
    }

    Path replayDirectory() { return historyFile.toAbsolutePath().resolveSibling(historyFile.getFileName() + ".replays"); }

    public database.ProfileData.Checkpoint checkpoint(GameSession session) {
        var db = database.DatabaseManager.forFile(historyFile);
        return db == null || !historyFile.endsWith("history.csv") ? null
                : new database.ProfileData.Checkpoint(db,session);
    }

    public Entry save(GameSession game) throws IOException {
        if (game.phase() != GameSession.Phase.FINISHED || game.ranking().size() != game.players().size())
            throw new IllegalStateException("Game is not complete");
        return locked(() -> {
            var saved = receipts.computeIfAbsent(game, unused -> new HashMap<>());
            Entry previous = saved.get(historyFile);
            if (previous != null) return previous;
            Entry result = appendCompleted(game);
            saved.put(historyFile, result);
            var db = database.DatabaseManager.forFile(historyFile);
            if (db != null && historyFile.endsWith("history.csv"))
                database.ProfileSync.submit(() -> {
                    database.MatchStore.reconcile(db,List.of(result));
                    database.ProfileSync.snapshot(db);
                });
            return result;
        });
    }

    @FunctionalInterface
    private interface FileOperation<T> { T run() throws IOException; }

    private <T> T locked(FileOperation<T> operation) throws IOException {
        Files.createDirectories(historyFile.getParent());
        synchronized (SAVE_LOCK) {
            Path lock = historyFile.resolveSibling(historyFile.getFileName() + ".lock");
            try (var channel = FileChannel.open(lock, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 var ignored = channel.lock()) {
                return operation.run();
            }
        }
    }

    private Entry appendCompleted(GameSession game) throws IOException {
        List<String> records = migrate(readRecords());
        var db = database.DatabaseManager.forFile(historyFile);
        var store = db!=null && historyFile.endsWith("history.csv") ? new database.RewardStore(db) : null;
        var rewards = game.rewards();
        if (store!=null) store.recover(records);
        if (rewards!=null) {
            if (store==null) throw new IOException("Profile storage unavailable");
            String receipt = store.receipt(rewards.id());
            if (receipt!=null) return entry(parseCsv(receipt));
        }
        List<String> places = new ArrayList<>();
        for (PlayerColor c : game.ranking()) places.add(game.findPlayer(c).name());
        while (places.size() < 4) places.add("");

        // Paused time is left out, so the saved duration matches the on-screen clock.
        long seconds = game.playTime(game.finished()).toSeconds();
        int id = nextGameId(records);
        String date = LocalDateTime.ofInstant(game.finished(), ZoneId.systemDefault()).format(TIMESTAMP);
        String line = String.join(",",
                Integer.toString(id),
                game.difficulty().name().toLowerCase(Locale.ROOT),
                date,
                csv(places.get(0)), csv(places.get(1)), csv(places.get(2)), csv(places.get(3)),
                duration(seconds));
        if (records.isEmpty()) records.add(HEADER);
        records.add(line);
        if (rewards!=null) store.prepare(rewards.id(),line,rewards.amounts(game),rewards.names());
        writeRecords(records);
        if (rewards!=null) store.recover(records);
        return entry(parseCsv(line));
    }

    public record Entry(String date, String difficulty, int players, String winner, String ranking,
                        long seconds, int gameId, List<String> placements) {
        public Entry {
            placements = List.copyOf(placements);
        }

        public Entry(String date, String difficulty, int players, String winner, String ranking, long seconds, int gameId) {
            this(date, difficulty, players, winner, ranking, seconds, gameId, List.of(ranking.split(" > ")));
        }
        public Entry(String date,String difficulty,int players,String winner,String ranking,long seconds) {
            this(date,difficulty,players,winner,ranking,seconds,0);
        }
    }

    /** Only used for receipts already linked to this profile, never for name-only history. */
    public static boolean wonReceipt(String line,String name) {
        try {
            var fields=parseCsv(line);
            return fields.size()==COLUMNS && entry(fields).winner().equals(name);
        } catch (IllegalArgumentException | java.time.DateTimeException invalid) {
            return false;
        }
    }

    private static Entry entry(List<String> fields) {
        List<String> names = new ArrayList<>();
        for (int p = 3; p <= 6; p++) {
            String name = fields.get(p).trim();
            if (name.isEmpty()) continue;
            if (p != 3 + names.size()) throw new IllegalArgumentException("Gap in ranking");
            names.add(unprotect(name));
        }
        if (names.size() < 2) throw new IllegalArgumentException("Missing ranking");
        int id = Integer.parseInt(fields.get(0).trim());
        if (id < 1) throw new IllegalArgumentException("Invalid game ID");
        String date = normalizedDate(fields.get(2));
        LocalDateTime.parse(date, TIMESTAMP);
        String difficulty = fields.get(1).trim().toUpperCase(Locale.ROOT);
        // Thunder appears in historical games and is still displayed by HistoryPage.
        if (!"THUNDER".equals(difficulty)) Difficulty.valueOf(difficulty);
        return new Entry(date, difficulty, names.size(),
                names.get(0), String.join(" > ", names), parseDuration(fields.get(7)), id, names);
    }

    /** Structured history for the desktop table, newest first. */
    public List<Entry> readEntries() throws IOException {
        List<Entry> result = entries(currentRecords());
        Collections.reverse(result);
        return result;
    }

    private static List<Entry> entries(List<String> lines) throws IOException {
        List<Entry> result = new ArrayList<>();
        Set<Integer> ids = new HashSet<>();
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).isBlank()) continue;
            try {
                List<String> fields = parseCsv(lines.get(i));
                if (fields.size() != COLUMNS) throw new IllegalArgumentException("Expected eight columns");
                Entry row = entry(fields);
                if (!ids.add(row.gameId())) throw new IllegalArgumentException("Duplicate game ID");
                result.add(row);
            } catch (IllegalArgumentException | DateTimeException | ArithmeticException invalid) {
                throw new IOException("Invalid history record " + (i + 1) + ".", invalid);
            }
        }
        return result;
    }

    public void reconcile() throws IOException {
        var db = database.DatabaseManager.forFile(historyFile);
        if (db == null || !historyFile.endsWith("history.csv")) return;
        var entries = locked(() -> {
            var recovered = recoverHistory(db);
            new database.RewardStore(db).recover(readRecords());
            return recovered;
        });
        var missing = database.MatchStore.reconcile(db,entries);
        var replays = new ReplayRepository(this);
        IOException failures = null;
        for (var entry : entries) {
            if (!missing.contains(entry.gameId()) && !replays.needsTranslation(db,entry.gameId())) continue;
            try { replays.importRecording(db,entry); }
            catch (IOException failure) {
                if (failures == null) failures = new IOException("Some replay imports need recovery");
                failures.addSuppressed(failure);
            }
        }
        if (failures != null) throw failures;
    }

    private List<Entry> recoverHistory(database.DatabaseManager db) throws IOException {
        if (!Files.notExists(historyFile, LinkOption.NOFOLLOW_LINKS)
                && !Files.isRegularFile(historyFile, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Unsafe history path");
        var stored = database.MatchStore.history(db);
        List<String> records;
        boolean damaged = false;
        try { records = readRecords(true); }
        catch (java.nio.charset.MalformedInputException invalid) {
            // Keep intact UTF-8 records. A replacement character cannot be trusted in a repaired row.
            records = splitRecords(new String(Files.readAllBytes(historyFile), StandardCharsets.UTF_8),true);
            records.removeIf(line -> line.indexOf('\ufffd') >= 0);
            damaged = true;
        }
        var merged = new TreeMap<Integer,Entry>();
        for (var row : stored) merged.put(row.gameId(),row);
        if (!records.isEmpty() && (SHORT_HEADER.equals(records.get(0)) || OLD_HEADER.equals(records.get(0))))
            records = migrate(records);
        if (!records.isEmpty() && !HEADER.equals(records.get(0))) {
            if (records.size()>1) throw new IOException("Unknown history format preserved");
            damaged = true;
        }
        var ids = new HashSet<Integer>();
        for (int i=1; i<records.size(); i++) {
            String line = records.get(i);
            if (line.isBlank()) continue;
            Entry row;
            try { row = entries(List.of(HEADER,line)).get(0); }
            catch (IOException invalid) { damaged = true; continue; }
            var previous = merged.putIfAbsent(row.gameId(),row);
            if (!ids.add(row.gameId()) || previous != null && !previous.equals(row))
                throw new database.DatabaseException("Conflicting history " + row.gameId());
        }
        if (damaged && merged.isEmpty()) throw new IOException("No verified history rows available");
        if (!damaged && ids.size()==merged.size()) return new ArrayList<>(merged.values());
        var output = new ArrayList<String>();
        output.add(HEADER);
        for (var row : merged.values()) {
            var fields = new ArrayList<>(List.of(Integer.toString(row.gameId()),
                    row.difficulty().toLowerCase(Locale.ROOT),row.date()));
            for (String name : row.placements()) fields.add(csv(name));
            while (fields.size()<7) fields.add("");
            fields.add(duration(row.seconds()));
            output.add(String.join(",",fields));
        }
        var checked = entries(output);
        if (!checked.equals(List.copyOf(merged.values()))) throw new IOException("Invalid stored history");
        if (damaged) {
            Path saved = Files.createTempFile(historyFile.getParent(),"history-damaged-",".backup");
            QuestionFileProtection.restrictToOwner(saved);
            try (var out = Files.newOutputStream(saved)) { Files.copy(historyFile,out); }
            System.getLogger("database").log(System.Logger.Level.WARNING,
                    "Partial history recovery. Unreadable records preserved in " + saved);
        }
        writeRecords(output);
        return checked;
    }

    public void export(Path destination) throws IOException {
        List<String> records = currentRecords();
        entries(records);
        if (Files.exists(destination) && Files.exists(historyFile) && Files.isSameFile(destination, historyFile)) return;
        Files.write(destination, records.isEmpty() ? List.of(HEADER) : records, StandardCharsets.UTF_8);
    }

    /** Split on record terminators outside quoted fields, preserving embedded CR/LF. */
    private List<String> readRecords() throws IOException {
        return readRecords(false);
    }

    private List<String> readRecords(boolean recovering) throws IOException {
        if (Files.notExists(historyFile)) return new ArrayList<>();
        return splitRecords(Files.readString(historyFile),recovering);
    }

    private static List<String> splitRecords(String content, boolean recovering) throws IOException {
        List<String> records = new ArrayList<>();
        int start = 0;
        boolean quoted = false;
        for (int i = 0; i < content.length(); i++) {
            char ch = content.charAt(i);
            if (ch == '"') quoted = !quoted;
            if (!quoted && (ch == '\r' || ch == '\n')) {
                records.add(content.substring(start, i));
                if (ch == '\r' && i + 1 < content.length() && content.charAt(i + 1) == '\n') i++;
                start = i + 1;
            }
        }
        if (quoted && !recovering) throw new IOException("Unterminated field in game history.");
        if (start < content.length()) records.add(content.substring(start));
        return records;
    }

    private List<String> currentRecords() throws IOException {
        List<String> records = readRecords();
        if (records.isEmpty() || HEADER.equals(records.get(0))) return records;
        return locked(() -> migrate(readRecords()));
    }

    private void writeRecords(List<String> records) throws IOException {
        Path temp = Files.createTempFile(historyFile.getParent(), "history-", ".tmp");
        try {
            Files.write(temp, records, StandardCharsets.UTF_8);
            try (var channel = FileChannel.open(temp,StandardOpenOption.WRITE)) { channel.force(true); }
            atomicReplace.move(temp, historyFile);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private int nextGameId(List<String> lines) throws IOException {
        int max = entries(lines).stream().mapToInt(Entry::gameId).max().orElse(0);
        var db = database.DatabaseManager.forFile(historyFile);
        if (db != null && historyFile.endsWith("history.csv")) max = Math.max(max, db.highestGameId());
        if (max == Integer.MAX_VALUE) throw new IOException("No game IDs available.");
        return max + 1;
    }

    private List<String> migrate(List<String> records) throws IOException {
        if (records.isEmpty() || HEADER.equals(records.get(0))) return records;
        boolean shortHeader = SHORT_HEADER.equals(records.get(0));
        if (!shortHeader && !OLD_HEADER.equals(records.get(0))) throw new IOException("Unknown history format.");
        List<String> converted = new ArrayList<>();
        converted.add(HEADER);
        for (String row : records.subList(1, records.size())) {
            if (row.isBlank()) continue;
            try {
                if (shortHeader) {
                    converted.add(row);   // same columns, only the header differs
                } else {
                    List<String> fields = parseCsv(row);
                    if (fields.size() != 6) throw new IllegalArgumentException();
                    String date = Instant.parse(fields.get(0)).atZone(ZoneId.systemDefault()).format(TIMESTAMP);
                    int players = Integer.parseInt(fields.get(2).trim());
                    String winner = fields.get(3);
                    String ranking = fields.get(4);
                    String prefix = winner + " > ";
                    if (players < 2 || players > 4 || winner.isBlank() || !ranking.startsWith(prefix))
                        throw new IllegalArgumentException("Inconsistent legacy winner or player count");

                    // The winner is known. With two players the entire remainder is one name.
                    String remaining = ranking.substring(prefix.length());
                    List<String> names = new ArrayList<>();
                    names.add(winner);
                    if (players == 2) names.add(remaining);
                    else Collections.addAll(names, remaining.split(" > ", -1));
                    if (names.size() != players || names.stream().anyMatch(String::isBlank))
                        throw new IllegalArgumentException("Ambiguous or incomplete legacy ranking");
                    // After the fixed winner, "Ben > > Carl" admits two different splits.
                    if (names.stream().skip(2).anyMatch(name -> name.startsWith("> ")))
                        throw new IllegalArgumentException("Overlapping legacy ranking separators");
                    while (names.size() < 4) names.add("");
                    converted.add(String.join(",", Integer.toString(converted.size()), fields.get(1).toLowerCase(Locale.ROOT),
                            date, csv(names.get(0)), csv(names.get(1)), csv(names.get(2)), csv(names.get(3)),
                            duration(Long.parseLong(fields.get(5).trim()))));
                }
            } catch (RuntimeException invalid) {
                throw new IOException("Cannot convert a historical game record.", invalid);
            }
        }
        entries(converted);
        Path backup = historyFile.resolveSibling(historyFile.getFileName() + ".bak");
        if (Files.notExists(backup)) Files.copy(historyFile, backup);
        writeRecords(converted);
        return converted;
    }

    static String normalizedDate(String date) {
        return date.trim().replaceFirst("; *", "; ");
    }

    /** 3725 -> "01:02:05" */
    static String duration(long seconds) {
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, (seconds / 60) % 60, seconds % 60);
    }

    /** "01:02:05" -> 3725 */
    static long parseDuration(String text) {
        String value = text.trim();
        if (!value.matches("[0-9]{2,}:[0-5][0-9]:[0-5][0-9]")) throw new IllegalArgumentException("Invalid duration");
        String[] parts = value.split(":");
        return Math.addExact(Math.multiplyExact(Long.parseLong(parts[0]), 3600L),
                Long.parseLong(parts[1]) * 60 + Long.parseLong(parts[2]));
    }

    private static List<String> parseCsv(String text) {
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        boolean closed = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch != '"') field.append(ch);
                else if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    field.append('"');
                    i++;
                } else {
                    quoted = false;
                    closed = true;
                }
            } else if (ch == ',') {
                fields.add(field.toString());
                field.setLength(0);
                closed = false;
            } else if (closed) {
                throw new IllegalArgumentException("Unexpected text after closing quote");
            } else if (ch == '"') {
                if (field.length() != 0) throw new IllegalArgumentException("Quote inside unquoted field");
                quoted = true;
            } else {
                field.append(ch);
            }
        }
        if (quoted) throw new IllegalArgumentException("Unterminated quoted field");
        fields.add(field.toString());
        return fields;
    }

    /** Writes a name like the template (no quotes), quoting only when the name needs it. */
    private static String csv(String raw) {
        // Protect spreadsheet software against formula execution on exported player names.
        return quote(needsPrefix(raw) ? "'" + raw : raw);
    }

    private static boolean needsPrefix(String name) {
        return !name.isEmpty() && "'=+-@".indexOf(name.charAt(0)) >= 0;
    }

    private static String quote(String value) {
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r"))
            return '"' + value.replace("\"", "\"\"") + '"';
        return value;
    }

    private static String unprotect(String name) {
        return name.startsWith("'") && needsPrefix(name.substring(1)) ? name.substring(1) : name;
    }
}
