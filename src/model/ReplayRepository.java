package model;

import storage.FileReplacement;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Versioned, compressed sidecars associated with completed history entries. */
public final class ReplayRepository {
    private static final String MAGIC = "CHEETAH-REPLAY-1";
    private static final String HEBREW_MAGIC = "CHEETAH-REPLAY-HE-1";
    private static final int MAX_FRAMES = 100_000;
    private static final int MAX_TRANSLATED_TEXT_BYTES = 8_192 * 3;
    private static final System.Logger LOG = System.getLogger(ReplayRepository.class.getName());
    private final Path directory;

    public static List<Properties> teamReplay(HistoryRepository history,String id) throws IOException {
        return database.MatchStore.teams(history.teamDatabase(),true,Objects.requireNonNull(id));
    }

    public ReplayRepository(HistoryRepository history) { directory = history.replayDirectory(); }

    public Set<Integer> available(List<HistoryRepository.Entry> entries) {
        Set<Integer> found = new HashSet<>();
        var db = database.DatabaseManager.forFile(directory);
        for (var entry : entries) {
            int id = entry.gameId();
            if (id > 0 && (Files.isRegularFile(path(id), LinkOption.NOFOLLOW_LINKS)
                    || (db != null && directory.endsWith("history.csv.replays") && db.hasReplay(id)))) found.add(id);
        }
        return Set.copyOf(found);
    }

    public void save(HistoryRepository.Entry entry, Replay replay) throws IOException {
        if (entry.gameId() <= 0 || !matches(entry, replay) || replay.frames().size() > MAX_FRAMES) {
            throw new IOException("Replay does not match completed history");
        }
        Files.createDirectories(directory);
        var digest = replayDigest();
        Path temporary = Files.createTempFile(directory, "replay-", ".tmp");
        try {
            try (var file = new DigestOutputStream(Files.newOutputStream(temporary), digest);
                 var out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(file)))) {
                out.writeUTF(MAGIC);
                out.writeInt(entry.gameId());
                out.writeUTF(entry.date());
                out.writeLong(entry.seconds());
                writeBoard(out, replay.board());
                out.writeInt(replay.players().size());
                for (var p : replay.players()) {
                    out.writeUTF(p.name());
                    out.writeUTF(p.color().name());
                    out.writeUTF(p.control().name());
                }
                out.writeInt(replay.frames().size());
                for (var frame : replay.frames()) writeFrame(out, frame);
            }
            Path target = path(entry.gameId());
            var active = database.DatabaseManager.forFile(directory);
            if (active != null && directory.endsWith("history.csv.replays")) {
                if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                    if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS) || Files.mismatch(temporary,target) != -1)
                        throw new IOException("Conflicting local replay preserved");
                } else {
                    if (active.hasReplay(entry.gameId())) throw new IOException("Stored replay already exists");
                    Files.move(temporary, target);
                }
            } else publish(temporary, target);
        } finally {
            Files.deleteIfExists(temporary);
        }
        try {
            saveHebrew(entry.gameId(), digest.digest(), replay);
        } catch (IOException | SecurityException ex) {
            LOG.log(System.Logger.Level.WARNING, "Could not save Hebrew replay content.", ex);
        }
        var db = database.DatabaseManager.forFile(directory);
        if (db != null && directory.endsWith("history.csv.replays"))
            database.ProfileSync.submit(() -> {
                importRecording(db,entry);
                database.ProfileSync.snapshot(db);
            });
    }

    boolean needsTranslation(database.DatabaseManager db,int id) {
        return !db.hasTranslation(id) && Files.isRegularFile(hebrewPath(id),LinkOption.NOFOLLOW_LINKS);
    }

    void importRecording(database.DatabaseManager db, HistoryRepository.Entry entry) throws IOException {
        var source = path(entry.gameId());
        byte[] bytes = Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS) ? Files.readAllBytes(source)
                : db.hasReplay(entry.gameId()) ? database.MatchStore.recording(db,entry.gameId()) : null;
        if (bytes==null) return;
        var replay = decode(entry,new ByteArrayInputStream(bytes),false);
        if (replay.isEmpty()) throw new IOException("Invalid replay preserved for game " + entry.gameId());
        Path supplement=hebrewPath(entry.gameId());
        byte[] hebrew=null;
        if (Files.isRegularFile(supplement, LinkOption.NOFOLLOW_LINKS)) {
            byte[] local=readSupplement(supplement);
            if (translated(local,replayDigest().digest(bytes),replay.get())!=replay.get()) hebrew=local;
            else LOG.log(System.Logger.Level.WARNING,"Invalid replay translation preserved: "+supplement);
        }
        database.MatchStore.record(db,entry,replay.get(),bytes,hebrew);
    }

    // Reporting is read-only. Never repair a sidecar or consult a newer translation here.
    Optional<Replay> forReport(database.DatabaseManager db, HistoryRepository.Entry entry) throws IOException {
        byte[] recording = database.MatchStore.recording(db,entry.gameId());
        if(recording!=null) return decode(entry,new ByteArrayInputStream(recording),false);
        Path source = path(entry.gameId());
        if(!Files.isRegularFile(source,LinkOption.NOFOLLOW_LINKS))return Optional.empty();
        return decode(entry,Files.newInputStream(source,LinkOption.NOFOLLOW_LINKS),false);
    }

    public Optional<Replay> load(HistoryRepository.Entry entry) {
        if (entry.gameId() <= 0) return Optional.empty();
        Path source = path(entry.gameId());
        try {
            var local = decode(entry, Files.newInputStream(source, LinkOption.NOFOLLOW_LINKS));
            if (local.isPresent()) return local;
        } catch (IOException | SecurityException unavailable) {
            // A missing or unreadable sidecar can be recovered from a validated recording.
        }
        var db = database.DatabaseManager.forFile(directory);
        if (db == null || !directory.endsWith("history.csv.replays")
                || javax.swing.SwingUtilities.isEventDispatchThread()) return Optional.empty();
        try {
            var bytes = database.MatchStore.recording(db, entry.gameId());
            if (bytes == null) return Optional.empty();
            var recovered = decode(entry, new ByteArrayInputStream(bytes));
            if (recovered.isPresent() && Files.notExists(source, LinkOption.NOFOLLOW_LINKS)) {
                try {
                    Files.createDirectories(directory);
                    if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Unsafe replay directory");
                    Path staged = Files.createTempFile(directory, "replay-", ".tmp");
                    try {
                        QuestionFileProtection.restrictToOwner(staged);
                        Files.write(staged, bytes);
                        Files.move(staged, source); // no replacement if another writer won
                    } finally { Files.deleteIfExists(staged); }
                } catch (IOException | SecurityException failure) {
                    LOG.log(System.Logger.Level.WARNING, "Playing SQLite replay without a local copy", failure);
                }
            }
            return recovered;
        } catch (IOException error) {
            LOG.log(System.Logger.Level.WARNING, "Unable to read stored replay", error);
            return Optional.empty();
        }
    }

    private Optional<Replay> decode(HistoryRepository.Entry entry, InputStream source) {
        return decode(entry,source,true);
    }

    private Optional<Replay> decode(HistoryRepository.Entry entry, InputStream source,boolean localize) {
        var digest = replayDigest();
        try (var file = new DigestInputStream(source, digest);
             var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(file)))) {
            String magic = in.readUTF();
            if (!MAGIC.equals(magic) || in.readInt() != entry.gameId()
                    || !HistoryRepository.normalizedDate(in.readUTF()).equals(HistoryRepository.normalizedDate(entry.date())) || in.readLong() != entry.seconds()) return Optional.empty();
            Board board = readBoard(in);
            var players = new ArrayList<Replay.Participant>();
            for (int n = count(in, 4); n > 0; n--) {
                players.add(new Replay.Participant(in.readUTF(), PlayerColor.valueOf(in.readUTF()), AiLevel.valueOf(in.readUTF())));
            }
            var frames = new ArrayList<Replay.Frame>();
            for (int n = count(in, MAX_FRAMES); n > 0; n--) frames.add(readFrame(in));
            Replay replay = new Replay(board, players, frames);
            if (in.read() != -1 || !matches(entry, replay)) return Optional.empty();
            return Optional.of(localize ? loadHebrew(entry.gameId(), digest.digest(), replay) : replay);
        } catch (IOException | IllegalArgumentException | SecurityException ex) {
            return Optional.empty();
        }
    }

    private Path path(int id) { return directory.resolve(id + ".replay.gz"); }

    private Path hebrewPath(int id) { return directory.resolve(id + ".replay-he.gz"); }

    private void saveHebrew(int id, byte[] fingerprint, Replay replay) throws IOException {
        Path destination = hebrewPath(id);
        var translations = new LinkedHashMap<Integer, QuestionTranslation>();
        for (int i = 0; i < replay.frames().size(); i++) {
            var answer = replay.frames().get(i).answer();
            if (answer != null && answer.question().hebrew() != null) {
                translations.put(i, answer.question().hebrew());
            }
        }
        boolean managed = database.DatabaseManager.forFile(directory)!=null && directory.endsWith("history.csv.replays");
        if (translations.isEmpty()) {
            if (!managed) Files.deleteIfExists(destination);
            return;
        }

        Path temporary = Files.createTempFile(directory, "replay-he-", ".tmp");
        try {
            try (var out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temporary))))) {
                out.writeUTF(HEBREW_MAGIC);
                out.write(fingerprint);
                out.writeInt(translations.size());
                for (var entry : translations.entrySet()) {
                    var translation = entry.getValue();
                    out.writeInt(entry.getKey());
                    text(out, translation.prompt());
                    for (String choice : translation.choices()) text(out, choice);
                    text(out, translation.explanation());
                }
            }
            if (!managed) publish(temporary,destination);
            else if (Files.notExists(destination,LinkOption.NOFOLLOW_LINKS)) Files.move(temporary,destination);
            else if (!Files.isRegularFile(destination,LinkOption.NOFOLLOW_LINKS)
                    || Files.mismatch(temporary,destination)!=-1)
                throw new IOException("Conflicting replay translation preserved");
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private Replay loadHebrew(int id, byte[] fingerprint, Replay replay) {
        Path source = hebrewPath(id);
        try {
            if (Files.isRegularFile(source,LinkOption.NOFOLLOW_LINKS)) {
                var local=translated(readSupplement(source),fingerprint,replay);
                if (local!=replay) return local;
            }
            var db=database.DatabaseManager.forFile(directory);
            if (db==null || !directory.endsWith("history.csv.replays") || !db.hasTranslation(id)
                    || javax.swing.SwingUtilities.isEventDispatchThread()) return replay;
            var bytes=database.MatchStore.translation(db,id);
            if (bytes==null) return replay;
            var result=translated(bytes,fingerprint,replay);
            if (result!=replay && Files.notExists(source,LinkOption.NOFOLLOW_LINKS)) {
                try {
                    Files.createDirectories(directory);
                    if (!Files.isDirectory(directory,LinkOption.NOFOLLOW_LINKS)) throw new IOException("Unsafe replay directory");
                    Path temp=Files.createTempFile(directory,"replay-he-",".tmp");
                    try {
                        QuestionFileProtection.restrictToOwner(temp);
                        Files.write(temp,bytes);
                        Files.move(temp,source);
                    } finally { Files.deleteIfExists(temp); }
                } catch (IOException failure) {
                    LOG.log(System.Logger.Level.WARNING,"Replay translation publication pending",failure);
                }
            }
            return result;
        } catch (IOException | SecurityException failure) {
            LOG.log(System.Logger.Level.WARNING,"Replay translation unavailable",failure);
            return replay;
        }
    }

    private static byte[] readSupplement(Path source) throws IOException {
        try (var in=Files.newInputStream(source,LinkOption.NOFOLLOW_LINKS)) {
            int limit=32*1024*1024;
            byte[] bytes=in.readNBytes(limit+1);
            if (bytes.length>limit) throw new IOException("Oversized replay supplement preserved");
            return bytes;
        }
    }

    private Replay translated(byte[] bytes,byte[] fingerprint,Replay replay) {
            try (var file = new ByteArrayInputStream(bytes);
                 var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(file)))) {
                if (!HEBREW_MAGIC.equals(in.readUTF())
                        || !MessageDigest.isEqual(fingerprint, in.readNBytes(fingerprint.length))) return replay;
                int size = count(in, replay.frames().size());
                if (size == 0) return replay;
                var frames = new ArrayList<>(replay.frames());
                int previous = -1;
                for (int i = 0; i < size; i++) {
                    int index = in.readInt();
                    if (index <= previous || index >= frames.size()) return replay;
                    var frame = frames.get(index);
                    var answer = frame.answer();
                    if (answer == null) return replay;
                    var translation = new QuestionTranslation(translatedText(in),
                            List.of(translatedText(in), translatedText(in), translatedText(in), translatedText(in)),
                            translatedText(in));
                    var localizedAnswer = new Replay.Answer(answer.question().withHebrew(translation),
                            answer.selected(), answer.correct());
                    frames.set(index, new Replay.Frame(frame.kind(), frame.elapsedMillis(), frame.turn(),
                            frame.currentPlayer(), frame.phase(), frame.dice(), frame.extraRolls(),
                            frame.ultraBoostPending(), frame.sixes(), frame.positions(), frame.ranking(),
                            frame.doubleBlocks(), frame.messages(), frame.motions(), localizedAnswer,
                            frame.surprise(), frame.opponentDie()));
                    previous = index;
                }
                return in.read() == -1 ? new Replay(replay.board(), replay.players(), frames) : replay;
        } catch (IOException | IllegalArgumentException | SecurityException ex) {
            return replay;
        }
    }

    private static String translatedText(DataInputStream in) throws IOException {
        byte[] bytes = new byte[count(in, MAX_TRANSLATED_TEXT_BYTES)];
        in.readFully(bytes);
        return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
    }

    private static void publish(Path temporary, Path destination) throws IOException {
        try {
            FileReplacement.replace(temporary, destination);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static MessageDigest replayDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private static boolean matches(HistoryRepository.Entry entry, Replay replay) {
        var names = replay.frames().get(replay.frames().size()-1).ranking().stream()
                .map(color -> replay.players().stream().filter(p -> p.color() == color).findFirst().orElseThrow().name().trim())
                .toList();
        return replay.board().difficulty().name().equals(entry.difficulty())
                && names.size() == entry.players() && names.get(0).equals(entry.winner())
                && names.equals(entry.placements());
    }

    public static byte[] boardImage(Board board) throws IOException {
        var buffer = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(buffer)) { writeBoard(out,board); }
        return buffer.toByteArray();
    }

    private static void writeBoard(DataOutputStream out, Board board) throws IOException {
        out.writeUTF(board.difficulty().name());
        for (int row=1; row<=board.size(); row++) for (int column=1; column<=board.size(); column++) {
            var cell = board.cell(row,column);
            out.writeUTF(cell.type());
            out.writeUTF(cell.color());
            out.writeUTF(cell.symbol());
            out.writeUTF(cell.arrow());
            out.writeUTF(cell.specialColor());
        }
        for (var color : PlayerColor.values()) {
            strings(out, board.path(color));
            strings(out, board.home(color));
            for (int i=0; i<4; i++) out.writeUTF(board.castleSlot(color,i));
            out.writeUTF(board.start(color));
        }
    }

    private static Board readBoard(DataInputStream in) throws IOException {
        Difficulty difficulty = Difficulty.valueOf(in.readUTF());
        int size = difficulty.boardSize();
        Map<String,Board.Cell> cells = new HashMap<>();
        for (int row=1; row<=size; row++) for (int column=1; column<=size; column++) {
            var cell = new Board.Cell(row,column,in.readUTF(),in.readUTF(),in.readUTF(),in.readUTF(),in.readUTF());
            cells.put(cell.id(),cell);
        }
        var paths = new EnumMap<PlayerColor,List<String>>(PlayerColor.class);
        var homes = new EnumMap<PlayerColor,List<String>>(PlayerColor.class);
        var castles = new EnumMap<PlayerColor,List<String>>(PlayerColor.class);
        var starts = new EnumMap<PlayerColor,String>(PlayerColor.class);
        for (var color : PlayerColor.values()) {
            paths.put(color,strings(in,400));
            homes.put(color,strings(in,400));
            castles.put(color,List.of(in.readUTF(),in.readUTF(),in.readUTF(),in.readUTF()));
            starts.put(color,in.readUTF());
            if (castles.get(color).stream().anyMatch(id -> !cells.containsKey(id))) {
                throw new IOException("Invalid replay castle");
            }
        }
        return new Board(difficulty,size,cells,paths,homes,castles,starts);
    }

    private static void writeFrame(DataOutputStream out, Replay.Frame f) throws IOException {
        out.writeUTF(f.kind().name()); out.writeLong(f.elapsedMillis()); out.writeInt(f.turn());
        out.writeInt(f.currentPlayer()); out.writeUTF(f.phase().name());
        out.writeBoolean(f.dice() != null);
        if (f.dice() != null) {
            var d = f.dice();
            out.writeInt(d.regular()); out.writeInt(d.special()); out.writeInt(d.multiplier());
            out.writeInt(d.movement()); out.writeBoolean(d.ultraBoost());
        }
        out.writeInt(f.extraRolls()); out.writeBoolean(f.ultraBoostPending()); out.writeInt(f.sixes());
        out.writeInt(f.positions().size());
        for (int position : f.positions()) out.writeInt(position);
        strings(out, f.ranking().stream().map(Enum::name).toList());
        strings(out, f.doubleBlocks()); strings(out, f.messages());
        out.writeInt(f.motions().size());
        for (var motion : f.motions()) {
            out.writeInt(motion.piece()); strings(out, motion.route()); out.writeBoolean(motion.captured());
        }
        out.writeBoolean(f.answer() != null);
        if (f.answer() != null) {
            var q = f.answer().question();
            out.writeUTF(q.id()); out.writeUTF(q.difficulty().name()); text(out,q.category()); text(out,q.text());
            out.writeInt(q.choices().size());
            for (String choice : q.choices()) text(out,choice);
            out.writeInt(q.correctIndex()); text(out,q.explanation());
            out.writeInt(f.answer().selected()); out.writeBoolean(f.answer().correct());
        }
        out.writeUTF(f.surprise() == null ? "" : f.surprise().name());
        out.writeInt(f.opponentDie());
    }

    private static Replay.Frame readFrame(DataInputStream in) throws IOException {
        var kind = Replay.Kind.valueOf(in.readUTF());
        long elapsed = in.readLong();
        int turn = in.readInt(), current = in.readInt();
        var phase = GameSession.Phase.valueOf(in.readUTF());
        DiceRoll dice = in.readBoolean()
                ? new DiceRoll(in.readInt(),in.readInt(),in.readInt(),in.readInt(),in.readBoolean()) : null;
        int extras = in.readInt();
        boolean ultra = in.readBoolean();
        int sixes = in.readInt();
        var positions = new ArrayList<Integer>();
        for (int n=count(in,16); n>0; n--) positions.add(in.readInt());
        var ranking = strings(in,4).stream().map(PlayerColor::valueOf).toList();
        var blocks = strings(in,400);
        var notes = strings(in,4096);
        var motions = new ArrayList<Replay.Motion>();
        for (int n=count(in,16); n>0; n--) {
            motions.add(new Replay.Motion(in.readInt(),strings(in,400),in.readBoolean()));
        }
        Replay.Answer answer = null;
        if (in.readBoolean()) {
            String id = in.readUTF();
            var difficulty = Difficulty.valueOf(in.readUTF());
            String category = text(in), prompt = text(in);
            var choices = new ArrayList<String>();
            for (int n=count(in,4); n>0; n--) choices.add(text(in));
            var question = new Question(id,difficulty,category,prompt,choices,in.readInt(),text(in));
            answer = new Replay.Answer(question,in.readInt(),in.readBoolean());
        }
        String effect = in.readUTF();
        int opponentDie = in.readInt();
        return new Replay.Frame(kind,elapsed,turn,current,phase,dice,extras,ultra,sixes,positions,ranking,
                blocks,notes,motions,answer,effect.isEmpty()?null:SurpriseOutcome.valueOf(effect),opponentDie);
    }

    private static void strings(DataOutputStream out, List<String> list) throws IOException {
        out.writeInt(list.size());
        for (String value : list) out.writeUTF(value);
    }

    private static List<String> strings(DataInputStream in, int max) throws IOException {
        var values = new ArrayList<String>();
        for (int n=count(in,max); n>0; n--) values.add(in.readUTF());
        return values;
    }

    private static int count(DataInputStream in, int max) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > max) throw new IOException("Invalid replay count");
        return n;
    }

    private static void text(DataOutputStream out, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > 1_048_576) throw new IOException("Replay text exceeds storage limit");
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    private static String text(DataInputStream in) throws IOException {
        byte[] bytes = new byte[count(in,1_048_576)];
        in.readFully(bytes);
        return new String(bytes,StandardCharsets.UTF_8);
    }
}
