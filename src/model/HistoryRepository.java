package model;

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

    public static final String HEADER = "gameID,difficulty,timestamp,"
            + "1st_place_name,2nd_place_name,3rd_place_name,4rd_place_name,game_duration";
    private static final String ANNOTATED_HEADER = HEADER.replace("timestamp", "timestamp(DD/MM/YYYY; HH:MM:SS)")
            .replace("game_duration", "game_duration(HH:MM:SS)");
    private static final String OLD_HEADER = "date,difficulty,players,winner,ranking,duration_seconds";
    private static final int COLUMNS = 8;
    private static final Object SAVE_LOCK = new Object();
    // Sessions exist only in memory. A successful write is idempotent for that match and file.
    private static final Map<GameSession, Map<Path, Entry>> receipts = new WeakHashMap<>();
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("dd/MM/yyyy; HH:mm:ss", Locale.ROOT);

    public HistoryRepository() {
        this(Path.of(System.getProperty("user.home"), ".cheetah-ludo", "history.csv"));
    }
    public HistoryRepository(Path file) { this.historyFile = file.toAbsolutePath().normalize(); }

    Path replayDirectory() { return historyFile.toAbsolutePath().resolveSibling(historyFile.getFileName() + ".replays"); }

    public Entry save(GameSession game) throws IOException {
        if (game.phase() != GameSession.Phase.FINISHED || game.ranking().size() != game.players().size())
            throw new IllegalStateException("Game is not complete");
        return locked(() -> {
            var saved = receipts.computeIfAbsent(game, unused -> new HashMap<>());
            Entry previous = saved.get(historyFile);
            if (previous != null) return previous;
            Entry result = appendCompleted(game);
            saved.put(historyFile, result);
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
        List<String> places = new ArrayList<>();
        for (PlayerColor c : game.ranking()) places.add(game.findPlayer(c).name());
        while (places.size() < 4) places.add("");

        long seconds = Math.max(0, Duration.between(game.started(), game.finished()).toSeconds());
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
        writeRecords(records);
        return entry(parseCsv(line));
    }

    public String displayHistory() throws IOException {
        List<String> lines = currentRecords();
        if (lines.size() <= 1) return "No completed games yet.";
        StringBuilder sb = new StringBuilder("COMPLETED GAMES\n\n");
        for (int i = lines.size() - 1; i >= 1; i--) sb.append(lines.get(i)).append("\n\n");
        return sb.toString();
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

    private static Entry entry(List<String> fields) {
        List<String> names = new ArrayList<>();
        for (int p = 3; p <= 6; p++) if (!fields.get(p).isBlank()) names.add(unprotect(fields.get(p).trim()));
        if (names.isEmpty()) throw new IllegalArgumentException("Missing ranking");
        int id;
        try { id = Integer.parseInt(fields.get(0).trim()); }
        catch (NumberFormatException ex) { id = 0; }
        return new Entry(fields.get(2).trim(), fields.get(1).trim().toUpperCase(Locale.ROOT), names.size(),
                names.get(0), String.join(" > ", names), parseDuration(fields.get(7)), id, names);
    }

    /** Structured history for the desktop table, newest first. */
    public List<Entry> readEntries() throws IOException {
        List<String> lines = currentRecords();
        List<Entry> result = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).isBlank()) continue;
            List<String> f = parseCsv(lines.get(i));
            if (f.size() != COLUMNS) continue;
            try {
                result.add(entry(f));
            } catch (RuntimeException ignored) { /* ignore a malformed historic row */ }
        }
        Collections.reverse(result);
        return result;
    }

    public void export(Path destination) throws IOException {
        List<String> records = currentRecords();
        if (Files.exists(destination) && Files.exists(historyFile) && Files.isSameFile(destination, historyFile)) return;
        Files.write(destination, records.isEmpty() ? List.of(HEADER) : records, StandardCharsets.UTF_8);
    }

    /** Split on record terminators outside quoted fields, preserving embedded CR/LF. */
    private List<String> readRecords() throws IOException {
        List<String> records = new ArrayList<>();
        if (Files.notExists(historyFile)) return records;
        String content = Files.readString(historyFile);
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
        if (quoted) throw new IOException("Unterminated field in game history.");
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
            Files.move(temp, historyFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static int nextGameId(List<String> lines) throws IOException {
        int max = 0;
        for (int i = 1; i < lines.size(); i++) {
            List<String> f = parseCsv(lines.get(i));
            try { max = Math.max(max, Integer.parseInt(f.get(0).trim())); }
            catch (RuntimeException ignored) { /* skip a row without a numeric ID */ }
        }
        if (max == Integer.MAX_VALUE) throw new IOException("No game IDs available.");
        return max + 1;
    }

    private List<String> migrate(List<String> records) throws IOException {
        if (records.isEmpty() || HEADER.equals(records.get(0))) return records;
        boolean annotated = ANNOTATED_HEADER.equals(records.get(0));
        if (!annotated && !OLD_HEADER.equals(records.get(0))) throw new IOException("Unknown history format.");
        List<String> converted = new ArrayList<>();
        converted.add(HEADER);
        for (String row : records.subList(1, records.size())) {
            if (row.isBlank()) continue;
            List<String> fields = parseCsv(row);
            try {
                if (annotated) {
                    if (fields.size() != COLUMNS) throw new IllegalArgumentException();
                    fields.set(2, normalizedDate(fields.get(2)));
                    // Older writers escaped formulas but did not escape a literal apostrophe.
                    for (int i = 3; i <= 6; i++) {
                        String name = fields.get(i);
                        if (name.startsWith("'") && (name.length() == 1 || "=+-@".indexOf(name.charAt(1)) < 0)) {
                            fields.set(i, "'" + name);
                        }
                    }
                    converted.add(String.join(",", fields.stream().map(HistoryRepository::quote).toList()));
                } else {
                    if (fields.size() != 6) throw new IllegalArgumentException();
                    String date = Instant.parse(fields.get(0)).atZone(ZoneId.systemDefault()).format(TIMESTAMP);
                    List<String> names = new ArrayList<>(Arrays.asList(fields.get(4).split(" > ")));
                    if (names.size() < 2 || names.size() > 4) throw new IllegalArgumentException();
                    while (names.size() < 4) names.add("");
                    converted.add(String.join(",", Integer.toString(converted.size()), fields.get(1).toLowerCase(Locale.ROOT),
                            date, csv(names.get(0)), csv(names.get(1)), csv(names.get(2)), csv(names.get(3)),
                            duration(Long.parseLong(fields.get(5).trim()))));
                }
            } catch (RuntimeException invalid) {
                throw new IOException("Cannot convert a historical game record.", invalid);
            }
        }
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
        String[] p = text.trim().split(":");
        if (p.length != 3) throw new IllegalArgumentException("Bad duration: " + text);
        return Long.parseLong(p[0]) * 3600 + Long.parseLong(p[1]) * 60 + Long.parseLong(p[2]);
    }

    private static List<String> parseCsv(String text){
        List<String> fields=new ArrayList<>();StringBuilder s=new StringBuilder();boolean quote=false;
        for(int i=0;i<text.length();i++){
            char ch=text.charAt(i);
            if(ch=='\"'){
                if(quote && i+1<text.length() && text.charAt(i+1)=='\"'){s.append('\"');i++;}
                else quote=!quote;
            } else if(ch==','&&!quote){fields.add(s.toString());s.setLength(0);}
            else s.append(ch);
        }
        fields.add(s.toString());return fields;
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
