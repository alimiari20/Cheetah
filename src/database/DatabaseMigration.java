package database;

import java.sql.*;

final class DatabaseMigration {
    private DatabaseMigration() {}

    static void shop(Statement s) throws SQLException {
        String items = java.util.Arrays.stream(model.ShopItem.values()).map(item -> "'"+item.name()+"'")
                .collect(java.util.stream.Collectors.joining(","));
        s.execute("""
            CREATE TABLE IF NOT EXISTS player_profiles(
                id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, name_key TEXT NOT NULL UNIQUE,
                paws INTEGER NOT NULL DEFAULT 0 CHECK(typeof(paws)='integer' AND paws>=0),
                equipped TEXT, FOREIGN KEY(id,equipped) REFERENCES owned_cosmetics(profile,item))
            """);
        s.execute("""
            CREATE TABLE IF NOT EXISTS shop_pin_credentials(
                profile_id TEXT PRIMARY KEY NOT NULL REFERENCES player_profiles(id) ON DELETE CASCADE,
                pin_hash BLOB NOT NULL CHECK(length(pin_hash)=32),
                salt BLOB NOT NULL CHECK(length(salt)=16),
                iterations INTEGER NOT NULL CHECK(iterations BETWEEN 600000 AND 2000000),
                failed_attempts INTEGER NOT NULL DEFAULT 0 CHECK(failed_attempts BETWEEN 0 AND 4),
                locked_until INTEGER NOT NULL DEFAULT 0)
            """);
        s.execute("""
            CREATE TABLE IF NOT EXISTS shop_recent(
                profile TEXT PRIMARY KEY NOT NULL REFERENCES player_profiles(id) ON DELETE CASCADE,
                sequence INTEGER NOT NULL)
            """);
        s.execute("""
            CREATE TABLE IF NOT EXISTS owned_cosmetics(
                profile TEXT NOT NULL REFERENCES player_profiles(id), item TEXT NOT NULL CHECK(item IN (%s)),
                PRIMARY KEY(profile,item))
            """.formatted(items));
        s.execute("""
            CREATE TABLE IF NOT EXISTS shop_matches(
                match_id TEXT PRIMARY KEY NOT NULL, history_line TEXT NOT NULL UNIQUE,
                paid INTEGER NOT NULL DEFAULT 0 CHECK(paid IN (0,1)))
            """);
        s.execute("""
            CREATE TABLE IF NOT EXISTS match_rewards(
                match_id TEXT NOT NULL REFERENCES shop_matches ON DELETE CASCADE,
                profile TEXT NOT NULL REFERENCES player_profiles(id), amount INTEGER NOT NULL CHECK(amount>=0),
                PRIMARY KEY(match_id,profile))
            """);
    }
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

    // Keep the v2 file contract for existing readers. user_version tracks additive profile extensions.
    static int extension(Statement s) throws SQLException {
        try (var r = s.executeQuery("PRAGMA user_version")) {
            if (!r.next() || r.getInt(1)<0 || r.getInt(1)>1) throw new SQLException("Unsupported profile revision");
            return r.getInt(1);
        }
    }

    static void extend(Statement s) throws SQLException {
        if (extension(s)==1) return;
        s.execute("ALTER TABLE administrators ADD COLUMN email TEXT");
        s.execute("ALTER TABLE administrator_lockouts ADD COLUMN code_failures INTEGER CHECK(code_failures BETWEEN 0 AND 5)");
        s.execute("ALTER TABLE administrator_lockouts ADD COLUMN code_until INTEGER");
        s.execute("ALTER TABLE security_events ADD COLUMN method TEXT");
        s.execute("ALTER TABLE security_events ADD COLUMN success INTEGER CHECK(success IN (0,1))");
        s.execute("ALTER TABLE security_events ADD COLUMN occurrence INTEGER");
        s.execute("CREATE UNIQUE INDEX audit_occurrences ON security_events(occurred,kind,method,success,occurrence)");
        s.execute("ALTER TABLE replays ADD COLUMN hebrew BLOB");
        s.execute("""
                CREATE TABLE profile_content(name TEXT PRIMARY KEY NOT NULL, payload BLOB NOT NULL,
                    digest BLOB NOT NULL CHECK(length(digest)=32))""");
        s.execute("""
                CREATE TABLE match_checkpoints(match_id TEXT PRIMARY KEY NOT NULL, revision INTEGER NOT NULL CHECK(revision>0),
                    started TEXT NOT NULL, captured TEXT NOT NULL, difficulty TEXT NOT NULL, board BLOB NOT NULL,
                    state BLOB NOT NULL, digest BLOB NOT NULL CHECK(length(digest)=32))""");
        s.execute("PRAGMA user_version=1");
    }

    static void install(Connection c) throws SQLException {
        try (var s = c.createStatement()) {
            for (String sql : V1.strip().split(";")) s.execute(sql);
        }
    }

    // The profile and course CSV contracts stay unchanged. Mode schemas evolve independently.
    static void teams(Statement s) throws SQLException {
        s.execute("CREATE TABLE IF NOT EXISTS mode_versions(mode TEXT PRIMARY KEY, version INTEGER NOT NULL)");
        int version=0;
        try(var r=s.executeQuery("SELECT version FROM mode_versions WHERE mode='LUDO13'")){
            if(r.next()){
                version=r.getInt(1);
                if(version<1 || version>2)throw new SQLException("Unknown Ludo 13 version");
            }
        }
        if(version==0) {
        s.execute("""
          CREATE TABLE team_matches(
            id TEXT PRIMARY KEY, mode TEXT NOT NULL REFERENCES mode_versions(mode),
            started TEXT NOT NULL, finished TEXT, elapsed INTEGER NOT NULL CHECK(elapsed>=0),
            revision INTEGER NOT NULL CHECK(revision>0), winner INTEGER CHECK(winner IN (1,2)),
            CHECK((finished IS NULL)=(winner IS NULL)))
          """);
        s.execute("""
          CREATE TABLE team_frames(
            match_id TEXT REFERENCES team_matches(id), revision INTEGER NOT NULL,
            state BLOB NOT NULL, digest BLOB NOT NULL CHECK(length(digest)=32),
            PRIMARY KEY(match_id,revision))
          """);
        s.execute("INSERT INTO mode_versions VALUES('LUDO13',1)");
        }
        if(version<2){
            s.execute("CREATE INDEX IF NOT EXISTS team_results ON team_matches(finished DESC) WHERE winner IS NOT NULL");
            s.execute("""
                CREATE VIEW IF NOT EXISTS completed_matches AS
                  SELECT 'REGULAR' AS mode, CAST(id AS TEXT) AS match_id, seconds*1000 AS elapsed_ms
                    FROM games
                  UNION ALL
                  SELECT mode, id, elapsed FROM team_matches WHERE winner IS NOT NULL
                """);
            s.execute("UPDATE mode_versions SET version=2 WHERE mode='LUDO13'");
        }
    }
}
