package database;

import java.sql.*;

final class DatabaseInitializer {
    private DatabaseInitializer() {}
    static Void initialize(Connection c) throws SQLException {
        try (var s = c.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS schema_versions(version INTEGER PRIMARY KEY, applied TEXT DEFAULT CURRENT_TIMESTAMP)");
            int version;
            try (var rows = s.executeQuery("SELECT coalesce(max(version),0) FROM schema_versions")) {
                rows.next();
                version = rows.getInt(1);
            }
            if (version > 2) throw new SQLException("Newer database format");
            if (version == 0) {
                DatabaseMigration.install(c);
                s.executeUpdate("INSERT INTO schema_versions(version) VALUES(1)");
            }
            if (version < 2) {
                s.execute("CREATE TABLE question_checkpoint(id INTEGER PRIMARY KEY CHECK(id=1), "
                        + "sealed BLOB NOT NULL CHECK(length(sealed) BETWEEN 1 AND 16777216))");
                s.executeUpdate("INSERT INTO schema_versions(version) VALUES(2)");
            }
            DatabaseMigration.extend(s);
            DatabaseMigration.teams(s);
            DatabaseMigration.shop(s);
            // SQLite does not create an index on the referencing side of a foreign key.
            s.execute("CREATE INDEX IF NOT EXISTS events_player ON game_events(game,seat)");
            s.execute("CREATE UNIQUE INDEX IF NOT EXISTS player_color ON game_players(game,color) WHERE color IS NOT NULL");
        }
        return null;
    }
}
