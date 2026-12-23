package database;

import java.io.IOException;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import model.QuestionFileProtection;
import model.QuestionRepository;

public final class DatabaseBackup {
    private DatabaseBackup() {}

    private static final System.Logger LOG = System.getLogger(DatabaseBackup.class.getName());

    private static List<Path> generations(Path directory) throws IOException {
        try (var files = Files.list(directory)) {
            return files.filter(p -> p.getFileName().toString().matches("cheetah-auto-[0-9]{19}[.]backup"))
                    .sorted(Comparator.reverseOrder()).toList();
        }
    }

    private static java.nio.channels.FileChannel lockChannel(Path directory) throws IOException {
        return java.nio.channels.FileChannel.open(directory.resolve("cheetah-backup.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
    }

    public static synchronized void rotate(DatabaseManager db) throws IOException {
        Path dir = db.directory();
        try (var channel = lockChannel(dir); var lock = channel.lock()) {
            var copies = generations(dir);
            long next = 1;
            if (!copies.isEmpty()) {
                String name = copies.get(0).getFileName().toString();
                try {
                    next = Math.incrementExact(Long.parseLong(name.substring("cheetah-auto-".length(),name.indexOf('.'))));
                } catch (ArithmeticException | NumberFormatException invalid) {
                    throw new IOException("Invalid backup generation " + name,invalid);
                }
            }
            if (db.questions().isEmpty()) throw new IOException("Initialize questions before rotation");
            Path quarantined = quarantineDamagedCheckpoints(db);
            if (quarantined != null) ProfileSync.notice(db, "A damaged saved-game snapshot was set aside. "
                    + "Automatic backups continue. A copy was kept for diagnosis: " + quarantined.getFileName());
            Path stage = create(db);
            try {
                if (!copies.isEmpty() && Files.isRegularFile(copies.get(0), LinkOption.NOFOLLOW_LINKS)
                        && Files.mismatch(stage, copies.get(0)) == -1) return;
                Files.move(stage,dir.resolve(String.format(Locale.ROOT,"cheetah-auto-%019d.backup", next)),
                        StandardCopyOption.ATOMIC_MOVE);
            } finally { Files.deleteIfExists(stage); }
            int valid = 1;
            for (Path old : copies) {
                try { verify(old,dir,false); }
                catch (SQLException | IOException invalid) {
                    LOG.log(System.Logger.Level.WARNING, "Unverified snapshot retained " + old, invalid);
                    continue;
                }
                if (++valid > 3) Files.delete(old);
            }
        }
    }

    static synchronized DatabaseManager openProfile(Path dir) throws IOException {
        try { DriverManager.getDriver("jdbc:sqlite:" + dir.resolve("cheetah.db")); }
        catch (SQLException missing) { throw new DatabaseException(missing); }
        Files.createDirectories(dir);
        if (!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)) throw new IOException("Unsafe profile");
        try (var channel = lockChannel(dir); var lock = channel.lock()) {
            Path live = dir.resolve("cheetah.db");
            boolean damaged = false;
            if (!Files.notExists(live, LinkOption.NOFOLLOW_LINKS)) {
                QuestionFileProtection.protectDatabase(live);
                if (Files.size(live) > 0) {
                    try { return new DatabaseManager(dir); }
                    catch (DatabaseException failure) {
                        if (!(failure.getCause() instanceof SQLException sql)
                                || (sql.getErrorCode()!=11 && sql.getErrorCode()!=26)) throw failure;
                    }
                }
                damaged = true;
            }
            for (String suffix : List.of("-wal","-shm","-journal"))
                if (!Files.notExists(dir.resolve("cheetah.db"+suffix), LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Orphaned database journal requires offline recovery");
            var copies = generations(dir);
            if (damaged) {
                Path saved = dir.resolve("cheetah-damaged-" + UUID.randomUUID() + ".backup");
                Files.move(live,saved,StandardCopyOption.ATOMIC_MOVE);
                LOG.log(System.Logger.Level.WARNING,"Damaged database preserved at " + saved);
            }
            for (Path candidate : copies) {
                // Reject invalid candidates before publication. A staging or disk failure
                // must abort recovery, never select an older generation.
                try { verify(candidate,dir,true); }
                catch (FileSystemException unavailable) { throw unavailable; }
                catch (SQLException | IOException invalid) {
                    LOG.log(System.Logger.Level.WARNING,"Cannot restore " + candidate,invalid);
                    if (!Files.notExists(live,LinkOption.NOFOLLOW_LINKS)) throw new IOException("Database appeared during recovery",invalid);
                    continue;
                }
                restore(candidate,dir);
                LOG.log(System.Logger.Level.WARNING,"Restored " + candidate + ". Later changes may require reconciliation.");
                return new DatabaseManager(dir);
            }
            if (damaged || !copies.isEmpty() || Files.exists(dir.resolve("history.csv"))
                    || Files.exists(dir.resolve("questions.xlsx.auth-key")))
                LOG.log(System.Logger.Level.WARNING,"Partial recovery only. Rebuilding from available profile files.");
            return new DatabaseManager(dir);
        }
    }

    /**
     * A match checkpoint whose digest no longer matches its board and state fails verification, so no backup holding
     * it can be published, and nothing else ever removes the row of a match that was not closed. Such rows are copied,
     * with the whole profile, to cheetah-quarantine-*.backup for diagnosis and then removed from the live profile in one
     * transaction, only while they are unchanged and still damaged. Intact checkpoints and all other data stay as they
     * are, and verification itself is unchanged. Returns the diagnostic copy, or null when every checkpoint is intact.
     */
    static Path quarantineDamagedCheckpoints(DatabaseManager db) throws IOException {
        var damaged = db.read(ProfileData::damagedCheckpoints);
        if (damaged.isEmpty()) return null;
        Path dir = db.directory();
        Path stage = Files.createTempFile(dir, "cheetah-", ".backup");
        Path kept = dir.resolve("cheetah-quarantine-" + UUID.randomUUID() + ".backup");
        try {
            QuestionFileProtection.protectDatabase(stage);
            try (var c = db.open(); var s = c.prepareStatement("VACUUM INTO ?")) {
                s.setString(1, stage.toString());
                s.execute();
            }
            try (var channel = java.nio.channels.FileChannel.open(stage,StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(stage, kept, StandardCopyOption.ATOMIC_MOVE);
            int removed = db.transaction(c -> ProfileData.removeDamagedCheckpoints(c, damaged));
            if (removed == 0) {
                Files.deleteIfExists(kept);
                return null;
            }
            LOG.log(System.Logger.Level.WARNING, "Quarantined " + removed + " damaged match checkpoint(s) "
                    + damaged.stream().map(ProfileData.DamagedCheckpoint::match).toList() + ". Copy kept at " + kept);
            return kept;
        } catch (IOException | SQLException | RuntimeException failure) {
            // The rows are still in the live profile, so the diagnostic copy is not needed.
            Files.deleteIfExists(kept);
            if (failure instanceof IOException io) throw io;
            throw new IOException("Damaged match checkpoint could not be quarantined", failure);
        } finally {
            Files.deleteIfExists(stage);
        }
    }

    public static Path create(DatabaseManager db) throws IOException {
        Path copy = Files.createTempFile(db.directory(), "cheetah-", ".backup");
        try {
            QuestionFileProtection.protectDatabase(copy);
            try (var c = db.open(); var s = c.prepareStatement("VACUUM INTO ?")) {
                s.setString(1, copy.toString());
                s.execute();
            }
            try (var channel = java.nio.channels.FileChannel.open(copy,StandardOpenOption.WRITE)) {
                channel.force(true);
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
            try (var channel = java.nio.channels.FileChannel.open(stage,StandardOpenOption.WRITE)) {
                channel.force(true);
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
            try (var r = s.executeQuery("""
                    SELECT count(*) FROM sqlite_schema WHERE type='table' AND name IN
                    ('schema_versions','question_checkpoint','games','game_players','replays','game_events',
                     'dice_rolls','piece_movements','questions','question_translations','question_answers',
                     'question_attempts','application_settings','administrators','authentication_verifiers',
                     'administrator_lockouts','security_events')
                    """)) {
                if (!r.next() || r.getInt(1)!=17) throw new SQLException("Incomplete database schema");
            }
            if (DatabaseMigration.extension(s)==1) {
                try (var r = s.executeQuery("SELECT a.email,l.code_failures,l.code_until,e.method,e.success,e.occurrence,r.hebrew "
                        + "FROM administrators a, administrator_lockouts l, security_events e, replays r LIMIT 0")) {
                    // Preparing this statement checks the extension columns even in an empty profile.
                }
                ProfileData.verify(s);
                boolean teams;
                try(var tables=s.executeQuery("SELECT 1 FROM sqlite_master WHERE name='mode_versions'")){
                    teams=tables.next();
                }
                if(teams)try(var frames=s.executeQuery("SELECT state,digest FROM team_frames")){
                    while(frames.next())if(!java.security.MessageDigest.isEqual(ProfileData.digest(frames.getBytes(1)),frames.getBytes(2)))
                        throw new SQLException("Damaged team replay");
                }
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
