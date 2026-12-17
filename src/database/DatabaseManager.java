package database;

import java.nio.file.*;
import java.io.IOException;
import java.sql.*;
import model.QuestionFileProtection;

public final class DatabaseManager {
    private final Path file;
    private static volatile DatabaseManager active;
    final java.util.Set<Integer> recordings = java.util.concurrent.ConcurrentHashMap.newKeySet();
    final java.util.concurrent.atomic.AtomicInteger highestGame = new java.util.concurrent.atomic.AtomicInteger();

    final java.util.Set<Integer> translated = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public boolean hasTranslation(int id) { return translated.contains(id); }
    public boolean hasReplay(int id) { return recordings.contains(id); }
    public int highestGameId() { return highestGame.get(); }
    private volatile java.util.List<model.Question> questions = java.util.List.of();

    public java.util.List<model.Question> questions() { return questions; }
    public void cache(java.util.List<model.Question> verified) { questions = verified; }

    public DatabaseManager(Path directory) throws IOException {
        directory = directory.toAbsolutePath().normalize();
        Files.createDirectories(directory);
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Unsafe profile directory");
        file = directory.resolve("cheetah.db");
        try { DriverManager.getDriver("jdbc:sqlite:" + file); }
        catch (SQLException missing) { throw new DatabaseException(missing); }
        try { Files.createFile(file); } catch (FileAlreadyExistsException existing) {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Unsafe database path");
        }
        QuestionFileProtection.protectDatabase(file);
        transaction(DatabaseInitializer::initialize);
        read(c -> {
            try (var s = c.createStatement(); var r = s.executeQuery("SELECT max(id) FROM games")) {
                if (r.next()) highestGame.set(r.getInt(1));
            }
            try (var s = c.createStatement(); var r = s.executeQuery("SELECT game,hebrew IS NOT NULL FROM replays")) {
                while (r.next()) {
                    recordings.add(r.getInt(1));
                    if (r.getBoolean(2)) translated.add(r.getInt(1));
                }
            }
            return null;
        });
    }

    public static void start(Path directory) throws IOException {
        var db = DatabaseBackup.openProfile(directory.toAbsolutePath().normalize());
        active = db;
        ProfileData.install(db);
        security.SecurityProjection.sync(db,db.directory());
    }

    public static DatabaseManager forFile(Path path) {
        var db = active;
        return db != null && db.file.getParent().equals(path.toAbsolutePath().normalize().getParent()) ? db : null;
    }

    Path directory() { return file.getParent(); }
    Connection open() throws SQLException { return open(false); }

    private Connection open(boolean reading) throws SQLException {
        var config = new java.util.Properties();
        config.setProperty("foreign_keys", "true");
        config.setProperty("busy_timeout", "5000");
        config.setProperty("transaction_mode", reading ? "DEFERRED" : "IMMEDIATE");
        config.setProperty("open_mode", "2"); // READWRITE, never recreate a vanished database
        var c = DriverManager.getConnection("jdbc:sqlite:" + file, config);
        try (var s = c.createStatement()) {
            s.execute("PRAGMA trusted_schema=OFF");
            return c;
        } catch (SQLException failure) {
            c.close();
            throw failure;
        }
    }

    public <T> T transaction(DatabaseTransaction<T> work) throws DatabaseException {
        return run(work, false);
    }

    <T> T read(DatabaseTransaction<T> work) throws DatabaseException {
        return run(work, true);
    }

    private <T> T run(DatabaseTransaction<T> work, boolean reading) throws DatabaseException {
        try (var c = open(reading)) {
            if (reading) try (var s = c.createStatement()) { s.execute("PRAGMA query_only=ON"); }
            c.setAutoCommit(false);
            try {
                T value = work.execute(c);
                c.commit();
                return value;
            } catch (SQLException | RuntimeException failure) {
                try { c.rollback(); } catch (SQLException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
        } catch (SQLException ex) { throw new DatabaseException(ex); }
    }

    static void update(Connection c, String sql, Object... values) throws SQLException {
        try (var s = c.prepareStatement(sql)) {
            update(s, values);
        }
    }

    static void update(PreparedStatement s, Object... values) throws SQLException {
        for (int i = 0; i < values.length; i++) s.setObject(i + 1, values[i]);
        s.executeUpdate();
    }
}
