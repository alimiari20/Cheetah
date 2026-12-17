package database;

import java.io.*;
import java.security.*;
import java.sql.*;
import java.util.*;
import model.*;

/** Reproducible reference content and independent, non-playable match snapshots. */
public final class ProfileData {
    private ProfileData() {}

    static byte[] digest(byte[]... parts) {
        try {
            var hash = MessageDigest.getInstance("SHA-256");
            for (var part : parts) hash.update(part);
            return hash.digest();
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    static void verify(Statement s) throws SQLException {
        try (var rows = s.executeQuery("SELECT payload,digest FROM profile_content")) {
            while (rows.next()) if (!MessageDigest.isEqual(digest(rows.getBytes(1)),rows.getBytes(2)))
                throw new SQLException("Invalid reference data");
        }
        try (var rows = s.executeQuery("SELECT board,state,digest FROM match_checkpoints")) {
            while (rows.next()) if (!MessageDigest.isEqual(digest(rows.getBytes(1),rows.getBytes(2)),rows.getBytes(3)))
                throw new SQLException("Invalid match checkpoint");
        }
    }

    record DamagedCheckpoint(String match, long revision, byte[] digest) {}

    /** Checkpoints whose stored digest no longer matches SHA-256(board || state), the check verify applies. */
    static List<DamagedCheckpoint> damagedCheckpoints(Connection c) throws SQLException {
        var found = new ArrayList<DamagedCheckpoint>();
        try (var s = c.createStatement();
             var rows = s.executeQuery("SELECT match_id,revision,board,state,digest FROM match_checkpoints")) {
            while (rows.next()) if (!MessageDigest.isEqual(digest(rows.getBytes(3),rows.getBytes(4)),rows.getBytes(5)))
                found.add(new DamagedCheckpoint(rows.getString(1),rows.getLong(2),rows.getBytes(5)));
        }
        return found;
    }

    /** Removes the listed rows only while they are unchanged and still damaged. Returns how many were removed. */
    static int removeDamagedCheckpoints(Connection c, List<DamagedCheckpoint> damaged) throws SQLException {
        int removed = 0;
        try (var read = c.prepareStatement(
                     "SELECT board,state,digest FROM match_checkpoints WHERE match_id=? AND revision=? AND digest=?");
             var delete = c.prepareStatement(
                     "DELETE FROM match_checkpoints WHERE match_id=? AND revision=? AND digest=?")) {
            for (var row : damaged) {
                for (var s : List.of(read, delete)) {
                    s.setString(1,row.match());
                    s.setLong(2,row.revision());
                    s.setBytes(3,row.digest());
                }
                boolean stillDamaged;
                try (var r = read.executeQuery()) {
                    stillDamaged = r.next() && !MessageDigest.isEqual(digest(r.getBytes(1),r.getBytes(2)),r.getBytes(3));
                }
                if (stillDamaged) removed += delete.executeUpdate();
            }
        }
        return removed;
    }

    private static byte[] xml(Properties fields) throws IOException {
        var bytes = new ByteArrayOutputStream();
        fields.storeToXML(bytes,null);
        return bytes.toByteArray();
    }

    static void install(DatabaseManager db) throws IOException {
        var data = new LinkedHashMap<String,byte[]>();
        var boards = new BoardRepository();
        for (var level : Difficulty.values())
            data.put("board/"+level.name(),ReplayRepository.boardImage(boards.load(level)));
        var tutorial = new TutorialScript();
        var fields = new Properties();
        int chapter = 0;
        for (var text : tutorial.chapters()) {
            fields.setProperty("chapter."+chapter+".en",text.english());
            fields.setProperty("chapter."+chapter+".he",text.hebrew());
            chapter++;
        }
        int index = 0;
        for (var shot : tutorial.shots()) {
            String key = "shot."+(index++)+".";
            fields.setProperty(key+"chapter",Integer.toString(shot.chapter()));
            fields.setProperty(key+"duration",Integer.toString(shot.duration()));
            fields.setProperty(key+"board",shot.board().difficulty().name());
            fields.setProperty(key+"visual",shot.visual().name());
            fields.setProperty(key+"en",shot.caption().english());
            fields.setProperty(key+"he",shot.caption().hebrew());
            fields.setProperty(key+"dice",Objects.toString(shot.dice(),""));
            fields.setProperty(key+"active",Integer.toString(shot.active()));
            fields.setProperty(key+"positions",shot.positions().toString());
            fields.setProperty(key+"move",Objects.toString(shot.move(),""));
            fields.setProperty(key+"highlights",shot.highlights().toString());
        }
        data.put("tutorial/v1",xml(fields));
        db.transaction(c -> {
            for (var item : data.entrySet())
                DatabaseManager.update(c,"""
                        INSERT INTO profile_content VALUES(?,?,?) ON CONFLICT(name) DO UPDATE
                        SET payload=excluded.payload,digest=excluded.digest
                        WHERE digest<>excluded.digest OR payload<>excluded.payload""",
                        item.getKey(),item.getValue(),digest(item.getValue()));
            return null;
        });
    }

    public static final class Checkpoint {
        private final String id = UUID.randomUUID().toString();
        private final DatabaseManager db;
        private final Board board;
        private final String started;
        private byte[] image;
        private long revision;
        private long lastBackup;
        private boolean closed;

        public Checkpoint(DatabaseManager db,GameSession game) {
            this.db=db;
            board=game.board();
            started=game.started().toString();
        }

        // Caller supplies an isolated value snapshot. Only the serialized worker accesses image.
        public synchronized void save(Properties values) {
            if (closed) return;
            long next = ++revision;
            var copy = new Properties();
            copy.putAll(values);
            String captured = java.time.Instant.now().toString();
            ProfileSync.submit(() -> {
                if (image==null) image=ReplayRepository.boardImage(board);
                byte[] state=xml(copy);
                byte[] hash=digest(image,state);
                db.transaction(c -> {
                    DatabaseManager.update(c,"""
                            INSERT INTO match_checkpoints VALUES(?,?,?,?,?,?,?,?)
                            ON CONFLICT(match_id) DO UPDATE SET revision=excluded.revision,
                            captured=excluded.captured,state=excluded.state,digest=excluded.digest
                            WHERE revision<excluded.revision AND digest<>excluded.digest""",
                            id,next,started,captured,board.difficulty().name(),image,state,hash);
                    return null;
                });
                long now=System.nanoTime();
                if (lastBackup==0 || now-lastBackup>=java.util.concurrent.TimeUnit.MINUTES.toNanos(5)) {
                    lastBackup=now;
                    ProfileSync.snapshot(db);
                }
            });
        }

        public synchronized void close() {
            if (closed) return;
            closed=true;
            ProfileSync.submit(() -> {
                db.transaction(c -> {
                    DatabaseManager.update(c,"DELETE FROM match_checkpoints WHERE match_id=?",id);
                    return null;
                });
                ProfileSync.snapshot(db);
            });
        }
    }
}
