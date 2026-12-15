package database;

import java.io.IOException;
import java.nio.file.*;
import java.sql.SQLException;
import model.QuestionFileProtection;

public final class DatabaseBackup {
    private DatabaseBackup() {}

    /** Publish a consistent snapshot alongside the database without replacing a previous backup. */
    public static Path create(DatabaseManager db) throws IOException {
        Path copy = Files.createTempFile(db.directory(), "cheetah-", ".backup");
        try {
            QuestionFileProtection.restrictToOwner(copy);
            try (var c = db.open(); var s = c.prepareStatement("VACUUM INTO ?")) {
                s.setString(1, copy.toString());
                s.execute();
            }
            return copy;
        } catch (IOException | SQLException failure) {
            Files.deleteIfExists(copy);
            throw new IOException("Backup failed", failure);
        }
    }
}
