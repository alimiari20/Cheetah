# Cheetah local database

The normal launcher and `--check` open `~/.cheetah-ludo/cheetah.db` before Swing starts.
The administrator provisioning commands remain independent. A failed database startup is
reported by the diagnostic. The desktop logs the error and retains the file repositories.

## Distribution

Run `ant prepare-question-ai` on a connected build machine to populate the existing
asset cache, including Xerial SQLite JDBC 3.49.1.0. Run `ant clean jar` and distribute the
entire dist directory. The JAR manifest resolves the driver from lib. Maven package
also copies runtime dependencies to target/lib. The existing offline semantic model
must still be provisioned alongside the executable. Eclipse uses the Maven classpath.
Use a disposable home and run `java -Duser.home=/path/to/empty/profile -jar dist/CheetahLudo.jar --check`
twice to verify first use and restart. The appearance preferences use the OS preferences service.

## Data ownership and recovery

* DatabaseMigration contains the version 1 DDL. Schema changes and the schema_versions
  entry commit together. A future version is rejected. Foreign keys are enabled per connection.
* Version 2 adds question_checkpoint. On first use the repository imports the authenticated
  local workbook or resolves the existing recovery and factory import paths. Under the
  workbook lock, edits commit normalized rows and a signed workbook image together in
  SQLite before publishing recovery files. On restart, the repository verifies the image
  with the existing external key, repairs divergent rows and republishes missing or damaged
  copies. A matching pending image proves an interrupted publication. A different authenticated
  workbook without that evidence stops loading, as does a failed checkpoint signature. Preserve the key when backing up the profile.
  A cached immutable snapshot can serve Swing reads when the authenticated primary agrees.
* HistoryRepository commits completed matches to the unchanged course CSV first and reads
  it for History. Startup reconciles existing CSV IDs, times, durations, difficulty and ordered
  names. Conflicts stop the transaction and require investigation. Keep CSV and sidecars
  together. Startup restores missing rows from validated SQL rankings under the CSV lock.
  A damaged CSV is copied to an owner-only history-damaged-*.backup before repair.
  Inspect that copy for unsynchronized games. Recovery can be partial.
* game_players stores rank within a game. Validated replay recordings add seat, control and
  color. The replays row owns ordered game_events, which own dice_rolls, piece_movements
  and question_attempts. Attempts preserve the original prompt, selected and correct answer
  independently of changes to the bank. A game without a recording has no inferred events.
  The original Hebrew replay supplement stays on disk. Missing database recordings are
  retried from sidecars during startup. History also discovers SQLite recordings by game ID.
  Playback checks the stored recording against the CSV and restores a missing sidecar.
  A damaged local file is preserved when SQLite playback succeeds.
* The appearance preferences node supplies settings during migration and on changes.
  SQL restores missing keys. Existing preference values win after an interrupted update.

## Security exception

Administrator accounts, protected verifiers, lockouts and security events remain exclusively
in the existing security subsystem. The four corresponding tables are reserved and empty.
No passwords, codes, keys or audit payloads are copied. The database and VACUUM INTO
backups use owner-only file permissions or ACLs. They are not encrypted against the
logged-in user. DatabaseBackup.create makes a database-only snapshot. It does not replace
a secure backup of the profile, authenticated workbooks, CSV, replays or credentials.


## Automatic snapshots and profile protection

The desktop queues verified SQLite snapshots on the existing sync worker after bank
initialization, question commits, game imports and preference synchronization. The
installation check takes a synchronous snapshot. Identical images are skipped. The
three newest verified generations are retained, with invalid candidates left for review.
On database loss or SQLite corruption, startup tries numbered generations newest first.
A damaged database is retained as cheetah-damaged-*.backup. Orphan journals require
offline review. If no compatible snapshot exists, startup can only rebuild data still
present in the authenticated workbooks, CSV, replay sidecars and preferences. Check
the log for partial recovery and conflicts before making further edits.

For a complete profile backup, close all game and administrator processes. Copy the
whole .cheetah-ludo directory, including hidden files, to encrypted storage accessible
only to the profile owner. Preserve permissions and verify the copy byte for byte.
Include questions.xlsx.auth-key and any pending key, both workbooks and pending
files, SQLite and journals, history.csv and its replay directory, admin.credentials,
admin.email, both lockout files and admin-audit.tsv. Keep the profile separate from
the distribution. Restore into an isolated directory for validation first. Never roll
back live credentials, lockouts or audit records from a game snapshot.

## Offline restore

Use `DatabaseBackup.create(db)` after question initialization. Keep the original external
question authentication key separately. With the application closed, preserve the live
database and all its journal files elsewhere before calling
`DatabaseBackup.restore(backup, profileDirectory)`. Restore requires a missing destination
and a filesystem supporting hard links (APFS or NTFS). It checks integrity, foreign keys,
schema version, the signed checkpoint, normalized questions and any existing workbook copies.
A conflicting workbook or missing key stops recovery. The next launch reconciles the CSV.
