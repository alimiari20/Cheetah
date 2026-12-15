package database;

import java.sql.*;

final class DatabaseMigration {
    private DatabaseMigration() {}
    private static final String V1 = """
        CREATE TABLE games(id INTEGER PRIMARY KEY CHECK(id>0), played TEXT NOT NULL, difficulty TEXT NOT NULL, seconds INTEGER NOT NULL CHECK(seconds>=0));
        CREATE INDEX games_date ON games(played);
        CREATE TABLE game_players(game INTEGER REFERENCES games ON DELETE CASCADE, place INTEGER CHECK(place BETWEEN 1 AND 4), name TEXT NOT NULL, seat INTEGER, color TEXT, control TEXT, PRIMARY KEY(game,place), UNIQUE(game,seat));
        CREATE TABLE replays(game INTEGER PRIMARY KEY REFERENCES games ON DELETE CASCADE, recording BLOB NOT NULL);
        CREATE TABLE game_events(id INTEGER PRIMARY KEY, game INTEGER NOT NULL REFERENCES replays ON DELETE CASCADE, seq INTEGER NOT NULL, kind TEXT NOT NULL, elapsed_ms INTEGER, turn INTEGER, seat INTEGER, surprise TEXT, UNIQUE(game,seq), FOREIGN KEY(game,seat) REFERENCES game_players(game,seat));
        CREATE TABLE dice_rolls(event INTEGER PRIMARY KEY REFERENCES game_events ON DELETE CASCADE, regular INTEGER, special INTEGER, multiplier INTEGER, movement INTEGER, opponent INTEGER);
        CREATE TABLE piece_movements(event INTEGER REFERENCES game_events ON DELETE CASCADE, ordinal INTEGER, piece INTEGER, route TEXT, captured INTEGER CHECK(captured IN (0,1)), PRIMARY KEY(event,ordinal));
        CREATE TABLE questions(id TEXT PRIMARY KEY NOT NULL, ordinal INTEGER UNIQUE NOT NULL, difficulty TEXT NOT NULL, category TEXT, prompt TEXT NOT NULL, correct INTEGER NOT NULL CHECK(correct BETWEEN 0 AND 3), explanation TEXT);
        CREATE TABLE question_translations(question TEXT PRIMARY KEY REFERENCES questions ON DELETE CASCADE, prompt TEXT NOT NULL, explanation TEXT NOT NULL);
        CREATE TABLE question_answers(question TEXT REFERENCES questions ON DELETE CASCADE, slot INTEGER CHECK(slot BETWEEN 0 AND 3), answer TEXT NOT NULL, hebrew TEXT, PRIMARY KEY(question,slot));
        CREATE TABLE question_attempts(event INTEGER PRIMARY KEY REFERENCES game_events ON DELETE CASCADE, source_id TEXT, prompt TEXT, selected INTEGER CHECK(selected BETWEEN -1 AND 3), correct_slot INTEGER CHECK(correct_slot BETWEEN 0 AND 3), selected_text TEXT, correct_text TEXT);
        CREATE INDEX attempts_source ON question_attempts(source_id);
        CREATE TABLE application_settings(name TEXT PRIMARY KEY, value TEXT NOT NULL);
        CREATE TABLE administrators(id INTEGER PRIMARY KEY, username TEXT UNIQUE NOT NULL);
        CREATE TABLE authentication_verifiers(admin INTEGER REFERENCES administrators, purpose TEXT, protected_record BLOB NOT NULL, PRIMARY KEY(admin,purpose));
        CREATE TABLE administrator_lockouts(admin INTEGER PRIMARY KEY REFERENCES administrators, failures INTEGER CHECK(failures BETWEEN 0 AND 5), until_time INTEGER);
        CREATE TABLE security_events(id INTEGER PRIMARY KEY, admin INTEGER REFERENCES administrators, kind TEXT NOT NULL, occurred TEXT NOT NULL);
        """;

    static void install(Connection c) throws SQLException {
        try (var s = c.createStatement()) {
            for (String sql : V1.strip().split(";")) s.execute(sql);
        }
    }
}
