package database;

import java.nio.file.*;
import java.io.IOException;
import java.sql.*;
import model.QuestionFileProtection;

public final class DatabaseManager {
    private final Path file;
    private static volatile DatabaseManager active;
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
        QuestionFileProtection.restrictToOwner(file);
        transaction(DatabaseInitializer::initialize);
    }

    public static void start(Path directory) throws IOException {
        active = new DatabaseManager(directory);
    }

    public static DatabaseManager forFile(Path path) {
        var db = active;
        return db != null && db.file.getParent().equals(path.toAbsolutePath().normalize().getParent()) ? db : null;
    }

    Path directory() { return file.getParent(); }
    Connection open() throws SQLException {
        var config = new java.util.Properties();
        config.setProperty("foreign_keys", "true");
        config.setProperty("busy_timeout", "5000");
        config.setProperty("transaction_mode", "IMMEDIATE");
        return DriverManager.getConnection("jdbc:sqlite:" + file, config);
    }

    public <T> T transaction(DatabaseTransaction<T> work) throws DatabaseException {
        try (var c = open()) {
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
            for (int i = 0; i < values.length; i++) s.setObject(i + 1, values[i]);
            s.executeUpdate();
        }
    }
}
