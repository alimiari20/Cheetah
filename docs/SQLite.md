# Cheetah local database

The normal launcher and `--check` open `~/.cheetah-ludo/cheetah.db` before Swing starts.
The administrator provisioning commands remain independent. A failed database startup is
reported by the diagnostic. The desktop logs the error and retains the file repositories.

## Distribution

Run `ant prepare-question-ai` on a connected build machine to populate the existing
asset cache, including Xerial SQLite JDBC 3.49.1.0. Run `ant clean jar` and distribute the
entire dist directory. The Ant JAR embeds SQLite. Its manifest locates the optional analysis libraries under lib. Maven package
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
  The recording includes randomized board geometry, dice, blocks, rankings, moves,
  captures, player controls and question outcomes. The Hebrew replay supplement stays
  on disk and is mirrored in replays.hebrew after checking its recording fingerprint.
  Playback can restore a missing supplement and preserves damaged files. Missing database recordings are
  retried from sidecars during startup. History also discovers SQLite recordings by game ID.
  Playback checks the stored recording against the CSV and restores a missing sidecar.
  A damaged local file is preserved when SQLite playback succeeds.
* The appearance preferences node supplies settings during migration and on changes.
  SQL restores missing keys. Existing preference values win after an interrupted update.

## Additive profile revision

The base contract remains schema_versions 2. PRAGMA user_version tracks additional
profile data. Revision 0 upgrades to 1 in the same transaction as initialization.
Older database backups are accepted and migrated on open. Future revisions are rejected.

| Storage | Scope and recovery |
| --- | --- |
| profile_content | Three board templates encoded by the replay board writer and the bilingual tutorial storyboard in XML. Rebuilt from shipped content. |
| match_checkpoints | Per-match UUID, revision, timestamps, randomized board, difficulty, and an XML snapshot of the latest settled action. Includes seats, AI, pieces, ranks, turn and effect stacks, skipped turns, legal moves, dice, question rotation, events and timing. |
| application_settings | The appearance node includes theme, language and accessibility. Native preferences remain compatible. |
| Recovery metadata | Checkpoint sequence numbers and SHA-256 digests, signed workbook image, stable CSV IDs, replay fingerprints, audit occurrence keys and numbered backup files. |

Checkpoints are copied on the owner thread and written on the existing profile worker.
A checkpoint can trigger a snapshot on first save, after five minutes of play or on
close. Explicit abandonment and successful completion queue checkpoint removal.
An interrupted process can leave a checkpoint behind. It remains historical evidence
and never creates a history row or a resume action. Uncommitted actions, random
generator internals, live dialogs and animation state are outside this snapshot.
The board and checkpoint digests detect damage. They do not authenticate the player.
A backup still refuses a damaged checkpoint. Before the backup, rows whose digest no
longer matches are copied with the whole profile to cheetah-quarantine-*.backup and
then removed, so later backups continue. Intact rows and other data stay. The desktop
tells the player, and once per run of failed automatic backups.

Only processed data belongs in the profile. Executable rules, UI resources, graphics,
the ONNX model, tokenizer and native library cache remain installation assets.
Statistics are derived from rankings, events and audit rows. Exports are independent copies.

## Security ownership

Protected files remain the authority for authentication. The four security tables
mirror the single local admin, email, password and code verifiers, independent
lockout counters and deadlines, and typed audit events. The verifier format is the
existing 16-byte salt followed by the 32-byte PBKDF2-HMAC-SHA256 result at 600,000
iterations. No password, code, live session or authentication key is stored.
Treat SQLite snapshots as sensitive because they now include salted verifiers.

The desktop queues projection after file writes. Startup reads the files again under
a SQLite writer transaction, including after restoring an older backup. Duplicate
audit records are distinguished by occurrence within the same typed timestamp.
No SQL record can provision an account, grant a session, clear a lockout or replace
an audit file. Offline provisioning is imported on the next profile startup. Missing
security files require independently protected recovery. The database and VACUUM INTO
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
A conflicting authenticated workbook or missing key prevents that snapshot from being restored. The next launch reconciles the CSV.

## Team matches

DatabaseInitializer calls DatabaseMigration.teams inside the existing profile transaction. The LUDO13 entry in mode_versions tracks this additive schema independently of the base profile. See the [mode v1](ludo13/V1.sql), [mode v2](ludo13/V2.sql), [full SQL schema](ludo13/schema.sql) and the [team ERD and state format](ludo13/README.md#storage). Opening the application performs the upgrade automatically.
