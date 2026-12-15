package database;

import java.io.IOException;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import model.QuestionFileProtection;
import model.QuestionRepository;

public final class DatabaseBackup {
    private DatabaseBackup() {}

    public static Path create(DatabaseManager db) throws IOException {
        Path copy = Files.createTempFile(db.directory(), "cheetah-", ".backup");
        try {
            QuestionFileProtection.protectDatabase(copy);
            try (var c = db.open(); var s = c.prepareStatement("VACUUM INTO ?")) {
                s.setString(1, copy.toString());
                s.execute();
            }
            verify(copy, db.directory(), false);
            return copy;
        } catch (IOException | SQLException failure) {
            Files.deleteIfExists(copy);
            throw new IOException("Backup failed", failure);
        }
    }

    /** Offline recovery only. The caller must retain the profile's original external key. */
    public static void restore(Path backup, Path directory) throws IOException {
        directory = directory.toAbsolutePath().normalize();
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                || !Files.isRegularFile(backup, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Unsafe recovery path");
        Path target = directory.resolve("cheetah.db");
        for (String suffix : List.of("", "-journal", "-wal", "-shm")) {
            if (!Files.notExists(directory.resolve("cheetah.db" + suffix), LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Existing database or journal must be preserved");
        }
        Path stage = Files.createTempFile(directory, "cheetah-restore-", ".tmp");
        try {
            QuestionFileProtection.protectDatabase(stage);
            try (var input = Files.newInputStream(backup, LinkOption.NOFOLLOW_LINKS);
                 var output = Files.newOutputStream(stage, LinkOption.NOFOLLOW_LINKS)) {
                input.transferTo(output);
            }
            verify(stage, directory, true);
            // Atomic, no-clobber publication on APFS and NTFS.
            Files.createLink(target, stage);
        } catch (SQLException invalid) {
            throw new IOException("Invalid database backup", invalid);
        } finally {
            Files.deleteIfExists(stage);
        }
    }

    private static void verify(Path copy, Path directory, boolean restoring) throws SQLException, IOException {
        QuestionFileProtection.protectDatabase(copy);
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + copy.toUri() + "?mode=ro");
             var s = c.createStatement()) {
            s.execute("PRAGMA trusted_schema=OFF");
            try (var r = s.executeQuery("PRAGMA integrity_check")) {
                if (!r.next() || !"ok".equals(r.getString(1))) throw new SQLException("Integrity check failed");
            }
            try (var r = s.executeQuery("PRAGMA foreign_key_check")) {
                if (r.next()) throw new SQLException("Foreign key violation");
            }
            try (var r = s.executeQuery("SELECT max(version) FROM schema_versions")) {
                if (!r.next() || r.getInt(1) != 2) throw new SQLException("Unsupported backup version");
            }
            byte[] sealed;
            try (var r = s.executeQuery("SELECT sealed FROM question_checkpoint WHERE id=1")) {
                sealed = r.next() ? r.getBytes(1) : null;
            }
            if (sealed == null) {
                try (var r = s.executeQuery("SELECT 1 FROM questions LIMIT 1")) {
                    if (restoring || r.next()) throw new SQLException("Missing authenticated question checkpoint");
                }
            } else {
                QuestionRepository.verifyBackup(directory, sealed, QuestionStore.read(c), restoring);
            }
        }
    }
}
