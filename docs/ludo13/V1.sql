-- Reference for DatabaseMigration.teams, applied automatically inside DatabaseInitializer.
-- Intended for an existing Cheetah v2 profile with the checkpoint extension.
-- Existing versions are checked in Java before executing this migration.
BEGIN IMMEDIATE;
CREATE TABLE IF NOT EXISTS mode_versions(
    mode TEXT PRIMARY KEY,
    version INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS team_matches(
    id TEXT PRIMARY KEY,
    mode TEXT NOT NULL REFERENCES mode_versions(mode),
    started TEXT NOT NULL,
    finished TEXT,
    elapsed INTEGER NOT NULL CHECK(elapsed>=0),
    revision INTEGER NOT NULL CHECK(revision>0),
    winner INTEGER CHECK(winner IN (1,2)),
    CHECK((finished IS NULL)=(winner IS NULL))
);
CREATE TABLE IF NOT EXISTS team_frames(
    match_id TEXT REFERENCES team_matches(id),
    revision INTEGER NOT NULL,
    state BLOB NOT NULL,
    digest BLOB NOT NULL CHECK(length(digest)=32),
    PRIMARY KEY(match_id,revision)
);
INSERT INTO mode_versions VALUES('LUDO13',1) ON CONFLICT(mode) DO NOTHING;
COMMIT;
