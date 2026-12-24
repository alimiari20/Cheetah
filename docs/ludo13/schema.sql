CREATE TABLE schema_versions(version INTEGER PRIMARY KEY, applied TEXT DEFAULT CURRENT_TIMESTAMP);
CREATE TABLE games(id INTEGER PRIMARY KEY CHECK(id>0), played TEXT NOT NULL, difficulty TEXT NOT NULL, seconds INTEGER NOT NULL CHECK(seconds>=0));
CREATE INDEX games_date ON games(played);
CREATE TABLE game_players(game INTEGER REFERENCES games ON DELETE CASCADE, place INTEGER CHECK(place BETWEEN 1 AND 4), name TEXT NOT NULL, seat INTEGER, color TEXT, control TEXT, PRIMARY KEY(game,place), UNIQUE(game,seat));
CREATE TABLE replays(game INTEGER PRIMARY KEY REFERENCES games ON DELETE CASCADE, recording BLOB NOT NULL, hebrew BLOB);
CREATE TABLE game_events(id INTEGER PRIMARY KEY, game INTEGER NOT NULL REFERENCES replays ON DELETE CASCADE, seq INTEGER NOT NULL, kind TEXT NOT NULL, elapsed_ms INTEGER, turn INTEGER, seat INTEGER, surprise TEXT, UNIQUE(game,seq), FOREIGN KEY(game,seat) REFERENCES game_players(game,seat));
CREATE TABLE dice_rolls(event INTEGER PRIMARY KEY REFERENCES game_events ON DELETE CASCADE, regular INTEGER, special INTEGER, multiplier INTEGER, movement INTEGER, opponent INTEGER);
CREATE TABLE piece_movements(event INTEGER REFERENCES game_events ON DELETE CASCADE, ordinal INTEGER, piece INTEGER, route TEXT, captured INTEGER CHECK(captured IN (0,1)), PRIMARY KEY(event,ordinal));
CREATE TABLE questions(id TEXT PRIMARY KEY NOT NULL, ordinal INTEGER UNIQUE NOT NULL, difficulty TEXT NOT NULL, category TEXT, prompt TEXT NOT NULL, correct INTEGER NOT NULL CHECK(correct BETWEEN 0 AND 3), explanation TEXT);
CREATE TABLE question_translations(question TEXT PRIMARY KEY REFERENCES questions ON DELETE CASCADE, prompt TEXT NOT NULL, explanation TEXT NOT NULL);
CREATE TABLE question_answers(question TEXT REFERENCES questions ON DELETE CASCADE, slot INTEGER CHECK(slot BETWEEN 0 AND 3), answer TEXT NOT NULL, hebrew TEXT, PRIMARY KEY(question,slot));
CREATE TABLE question_attempts(event INTEGER PRIMARY KEY REFERENCES game_events ON DELETE CASCADE, source_id TEXT, prompt TEXT, selected INTEGER CHECK(selected BETWEEN -1 AND 3), correct_slot INTEGER CHECK(correct_slot BETWEEN 0 AND 3), selected_text TEXT, correct_text TEXT);
CREATE INDEX attempts_source ON question_attempts(source_id);
CREATE TABLE application_settings(name TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE administrators(id INTEGER PRIMARY KEY, username TEXT UNIQUE NOT NULL, email TEXT);
CREATE TABLE authentication_verifiers(admin INTEGER REFERENCES administrators, purpose TEXT, protected_record BLOB NOT NULL, PRIMARY KEY(admin,purpose));
CREATE TABLE administrator_lockouts(admin INTEGER PRIMARY KEY REFERENCES administrators, failures INTEGER CHECK(failures BETWEEN 0 AND 5), until_time INTEGER, code_failures INTEGER CHECK(code_failures BETWEEN 0 AND 5), code_until INTEGER);
CREATE TABLE security_events(id INTEGER PRIMARY KEY, admin INTEGER REFERENCES administrators, kind TEXT NOT NULL, occurred TEXT NOT NULL, method TEXT, success INTEGER CHECK(success IN (0,1)), occurrence INTEGER);
CREATE TABLE question_checkpoint(id INTEGER PRIMARY KEY CHECK(id=1), sealed BLOB NOT NULL CHECK(length(sealed) BETWEEN 1 AND 16777216));
CREATE UNIQUE INDEX audit_occurrences ON security_events(occurred,kind,method,success,occurrence);
CREATE TABLE profile_content(name TEXT PRIMARY KEY NOT NULL, payload BLOB NOT NULL,
    digest BLOB NOT NULL CHECK(length(digest)=32));
CREATE TABLE match_checkpoints(match_id TEXT PRIMARY KEY NOT NULL, revision INTEGER NOT NULL CHECK(revision>0),
    started TEXT NOT NULL, captured TEXT NOT NULL, difficulty TEXT NOT NULL, board BLOB NOT NULL,
    state BLOB NOT NULL, digest BLOB NOT NULL CHECK(length(digest)=32));
CREATE TABLE mode_versions(mode TEXT PRIMARY KEY, version INTEGER NOT NULL);
CREATE TABLE team_matches(
  id TEXT PRIMARY KEY, mode TEXT NOT NULL REFERENCES mode_versions(mode),
  started TEXT NOT NULL, finished TEXT, elapsed INTEGER NOT NULL CHECK(elapsed>=0),
  revision INTEGER NOT NULL CHECK(revision>0), winner INTEGER CHECK(winner IN (1,2)),
  CHECK((finished IS NULL)=(winner IS NULL)));
CREATE TABLE team_frames(
  match_id TEXT REFERENCES team_matches(id), revision INTEGER NOT NULL,
  state BLOB NOT NULL, digest BLOB NOT NULL CHECK(length(digest)=32),
  PRIMARY KEY(match_id,revision));
CREATE INDEX team_results ON team_matches(finished DESC) WHERE winner IS NOT NULL;
CREATE VIEW completed_matches AS
  SELECT 'REGULAR' AS mode, CAST(id AS TEXT) AS match_id, seconds*1000 AS elapsed_ms
    FROM games
  UNION ALL
  SELECT mode, id, elapsed FROM team_matches WHERE winner IS NOT NULL
/* completed_matches(mode,match_id,elapsed_ms) */;
CREATE INDEX events_player ON game_events(game,seat);
CREATE UNIQUE INDEX player_color ON game_players(game,color) WHERE color IS NOT NULL;
