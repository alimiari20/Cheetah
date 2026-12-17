package database;

import model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * INT-P2-01 regression. A match checkpoint whose stored digest no longer matches its board and state (bit rot or
 * tampering, with SQLite itself still valid) used to make every later automatic backup fail, at every start, because
 * backup verification refuses it and nothing ever removes the row of a match that was not closed. The next rotation
 * now copies such rows, with the whole profile, to {@code cheetah-quarantine-*.backup} and removes them from the live
 * profile. Intact rows and all other data stay exactly as they were, and verification is as strict as before.
 *
 * <p>Every expected value comes from the test's own reading of the database files with a separate connection.
 */
class CheckpointQuarantineTest {
    @TempDir Path dir;

    record Row(long revision, String state, String digest) {}

    record Saved(ProfileData.Checkpoint checkpoint, GameSession game, String id) {
        Properties state() {
            var controls = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
            for (var p : game.players()) controls.put(p.color(), AiLevel.HUMAN);
            return game.checkpoint(controls, Map.of());
        }
    }

    private DatabaseManager start() throws Exception {
        DatabaseManager.start(dir);
        var db = DatabaseManager.forFile(dir.resolve("history.csv"));
        new QuestionRepository(dir.resolve("questions.xlsx")).list();   // as at startup: questions before a backup
        return db;
    }

    private Path live() { return dir.resolve("cheetah.db"); }

    private static void drain() throws Exception {
        for (int i = 0; i < 2; i++) {
            var done = new CountDownLatch(1);
            ProfileSync.submit(done::countDown);
            assertTrue(done.await(60, TimeUnit.SECONDS), "The profile worker did not finish");
        }
    }

    /** A match that has stored one checkpoint and was not closed (still running, or left by a stopped process). */
    private Saved saved(DatabaseManager db, Difficulty level, String... names) throws Exception {
        var before = rows(live()).keySet();
        var game = new GameEngine(new BoardRepository()).start(level, List.of(names));
        var checkpoint = new ProfileData.Checkpoint(db, game);
        var saved = new Saved(checkpoint, game, null);
        checkpoint.save(saved.state());
        drain();
        var added = new HashSet<>(rows(live()).keySet());
        added.removeAll(before);
        assertEquals(1, added.size(), "The checkpoint was not stored");
        return new Saved(checkpoint, game, added.iterator().next());
    }

    /** One byte of the stored state changes and the stored digest is kept. SQLite itself stays valid. */
    private void damage(String match) throws Exception {
        try (var c = raw(live()); var s = c.prepareStatement("UPDATE match_checkpoints SET state="
                + "CAST(replace(CAST(state AS TEXT),'<entry','<entry ') AS BLOB) WHERE match_id=?")) {
            s.setString(1, match);
            assertEquals(1, s.executeUpdate());
        }
        assertEquals("ok", value(live(), "PRAGMA integrity_check"));
    }

    private static Connection raw(Path file) throws Exception {
        return DriverManager.getConnection("jdbc:sqlite:" + file);
    }

    private static String value(Path file, String sql) throws Exception {
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file.toUri() + "?mode=ro");
             var s = c.createStatement(); var r = s.executeQuery(sql)) {
            assertTrue(r.next());
            return r.getString(1);
        }
    }

    private static void setting(DatabaseManager db, String name, String value) throws Exception {
        db.transaction(c -> {
            DatabaseManager.update(c, "INSERT OR REPLACE INTO application_settings VALUES(?,?)", name, value);
            return null;
        });
    }

    private static Map<String, Row> rows(Path file) throws Exception {
        var rows = new TreeMap<String, Row>();
        if (!Files.exists(file)) return rows;
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file.toUri() + "?mode=ro");
             var s = c.createStatement();
             var r = s.executeQuery("SELECT match_id,revision,state,digest FROM match_checkpoints")) {
            while (r.next()) rows.put(r.getString(1), new Row(r.getLong(2),
                    HexFormat.of().formatHex(r.getBytes(3)), HexFormat.of().formatHex(r.getBytes(4))));
        }
        return rows;
    }

    /** Every row of every table (BLOBs as hex), except the tables named: a field-by-field image of the profile. */
    private static Map<String, List<String>> dump(Path file, String... except) throws Exception {
        var image = new TreeMap<String, List<String>>();
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file.toUri() + "?mode=ro");
             var s = c.createStatement()) {
            var tables = new ArrayList<String>();
            try (var r = s.executeQuery("SELECT name FROM sqlite_schema WHERE type='table' ORDER BY name")) {
                while (r.next()) tables.add(r.getString(1));
            }
            for (var table : tables) {
                if (Arrays.asList(except).contains(table)) continue;
                var rows = new ArrayList<String>();
                try (var r = s.executeQuery("SELECT * FROM \"" + table + "\"")) {
                    int columns = r.getMetaData().getColumnCount();
                    while (r.next()) {
                        var row = new StringBuilder();
                        for (int i = 1; i <= columns; i++) {
                            Object v = r.getObject(i);
                            row.append(v instanceof byte[] bytes ? HexFormat.of().formatHex(bytes) : String.valueOf(v)).append('|');
                        }
                        rows.add(row.toString());
                    }
                }
                Collections.sort(rows);
                image.put(table, rows);
            }
        }
        return image;
    }

    private List<Path> files(String glob) throws Exception {
        var found = new ArrayList<Path>();
        try (var stream = Files.newDirectoryStream(dir, glob)) {
            stream.forEach(found::add);
        }
        Collections.sort(found);
        return found;
    }

    private List<Path> generations() throws Exception { return files("cheetah-auto-*.backup"); }

    private List<Path> quarantines() throws Exception { return files("cheetah-quarantine-*.backup"); }

    private static <K, V> Map<K, V> without(Map<K, V> map, K key) {
        var copy = new TreeMap<>(map);
        copy.remove(key);
        return copy;
    }

    // DB-CQ-01
    @Test void aDamagedCheckpointOfAnAbandonedMatchIsQuarantinedAndBackupsContinue() throws Exception {
        var db = start();
        DatabaseBackup.rotate(db);
        assertEquals(1, generations().size());
        var abandoned = saved(db, Difficulty.HARD, "A", "B");
        damage(abandoned.id());
        setting(db, "after-damage", "1");                    // an ordinary change the next backup must hold
        var before = dump(live());
        var damagedRow = rows(live()).get(abandoned.id());

        assertThrows(java.io.IOException.class, () -> DatabaseBackup.create(db),
                "Verification no longer refuses a damaged checkpoint");
        DatabaseBackup.rotate(db);

        assertEquals(Map.of(), rows(live()), "The damaged row is still in the live profile");
        assertEquals(without(before, "match_checkpoints"), without(dump(live()), "match_checkpoints"),
                "Data other than the damaged checkpoint changed");
        assertEquals(1, quarantines().size());
        assertEquals(before, dump(quarantines().get(0)), "The diagnostic copy is not the profile as it was");
        assertEquals(damagedRow, rows(quarantines().get(0)).get(abandoned.id()));
        assertEquals(2, generations().size(), "No backup was published after the quarantine");
        Path newest = generations().get(1);
        assertEquals(dump(live()), dump(newest));
        assertEquals("1", value(newest, "SELECT value FROM application_settings WHERE name='after-damage'"));
        assertEquals("ok", value(newest, "PRAGMA integrity_check"));

        DatabaseBackup.rotate(db);                           // nothing changed: no copy, no new generation
        assertEquals(1, quarantines().size());
        assertEquals(2, generations().size());
    }

    // DB-CQ-02
    @Test void onlyTheDamagedRowsLeaveWhenSeveralDamagedAndIntactCheckpointsAreStored() throws Exception {
        var db = start();
        var damaged = List.of(saved(db, Difficulty.EASY, "A", "B"), saved(db, Difficulty.MEDIUM, "C", "D", "E"),
                saved(db, Difficulty.HARD, "F", "G", "H", "I"));
        var abandonedIntact = saved(db, Difficulty.MEDIUM, "J", "K");
        var active = saved(db, Difficulty.HARD, "L", "M");
        for (var row : damaged) damage(row.id());
        var before = dump(live());
        var stored = rows(live());

        DatabaseBackup.rotate(db);

        var left = rows(live());
        assertEquals(Set.of(abandonedIntact.id(), active.id()), left.keySet());
        assertEquals(stored.get(abandonedIntact.id()), left.get(abandonedIntact.id()));
        assertEquals(stored.get(active.id()), left.get(active.id()));
        assertEquals(1, quarantines().size());
        assertEquals(before, dump(quarantines().get(0)));
        assertEquals(stored, rows(quarantines().get(0)));
        assertEquals(dump(live()), dump(generations().get(generations().size() - 1)));

        var next = active.state();                           // the running match keeps writing its own row
        next.setProperty("turn", "2");
        active.checkpoint().save(next);
        drain();
        assertEquals(2, rows(live()).get(active.id()).revision());
        DatabaseBackup.rotate(db);
        assertEquals(rows(live()), rows(generations().get(generations().size() - 1)));
        assertEquals(1, quarantines().size());
    }

    // DB-CQ-03
    @Test void theRunningMatchWritesANewRowAfterItsDamagedRowIsQuarantined() throws Exception {
        var db = start();
        var active = saved(db, Difficulty.MEDIUM, "A", "B", "C");
        damage(active.id());
        DatabaseBackup.rotate(db);
        assertEquals(Map.of(), rows(live()));
        assertEquals(1, quarantines().size());

        var state = active.state();
        state.setProperty("turn", "2");
        active.checkpoint().save(state);
        drain();
        var row = rows(live()).get(active.id());
        assertNotNull(row, "The running match lost its checkpoint");
        assertEquals(2, row.revision(), "The revision restarted");
        var stored = new Properties();
        stored.loadFromXML(new java.io.ByteArrayInputStream(HexFormat.of().parseHex(row.state())));
        assertEquals("2", stored.getProperty("turn"));
        DatabaseBackup.rotate(db);
        assertEquals(rows(live()), rows(generations().get(generations().size() - 1)));

        active.checkpoint().close();                         // completion or leaving still deletes it
        drain();
        assertEquals(Map.of(), rows(live()));
    }

    // DB-CQ-04
    @Test void aNewerSaveOfTheSameMatchRepairsItsRowWithoutAQuarantine() throws Exception {
        var db = start();
        var active = saved(db, Difficulty.EASY, "A", "B");
        damage(active.id());
        var next = active.state();                           // a later move: a newer revision with a new digest
        next.setProperty("turn", "2");
        active.checkpoint().save(next);
        drain();
        DatabaseBackup.rotate(db);
        assertEquals(List.of(), quarantines());
        assertEquals(2, rows(live()).get(active.id()).revision());
        assertEquals(rows(live()), rows(generations().get(0)));
    }

    // DB-CQ-05
    @Test void restartingAfterTheDamageDoesNotKeepBackupsBlockedAndRotationKeepsThreeGenerations() throws Exception {
        var db = start();
        DatabaseBackup.rotate(db);
        var abandoned = saved(db, Difficulty.HARD, "A", "B");
        damage(abandoned.id());

        var restarted = start();                              // the next start of the application
        assertEquals(Set.of(abandoned.id()), rows(live()).keySet(), "A start removed data before any backup");
        DatabaseBackup.rotate(restarted);
        assertEquals(Map.of(), rows(live()));
        assertEquals(1, quarantines().size());
        for (int round = 1; round <= 5; round++) {
            setting(restarted, "round", Integer.toString(round));
            DatabaseBackup.rotate(restarted);
            assertEquals(dump(live()), dump(generations().get(generations().size() - 1)), "round " + round);
        }
        assertEquals(1, quarantines().size(), "The quarantine was repeated");
        assertEquals(3, generations().size(), "Rotation did not keep exactly three verified generations");
        assertEquals("5", value(generations().get(2), "SELECT value FROM application_settings WHERE name='round'"));
        assertEquals("4", value(generations().get(1), "SELECT value FROM application_settings WHERE name='round'"));
        assertEquals("3", value(generations().get(0), "SELECT value FROM application_settings WHERE name='round'"));
    }

    // DB-CQ-06
    @Test void aLostDatabaseIsRestoredFromTheBackupTakenAfterTheQuarantine() throws Exception {
        var db = start();
        DatabaseBackup.rotate(db);
        var abandoned = saved(db, Difficulty.MEDIUM, "A", "B");
        var kept = saved(db, Difficulty.EASY, "C", "D");
        damage(abandoned.id());
        setting(db, "language", "he");
        DatabaseBackup.rotate(db);
        var expected = dump(live());
        var newest = generations().get(generations().size() - 1);

        Files.delete(live());
        start();
        assertEquals(expected, dump(live()), "The restored profile is not the newest backup");
        assertEquals(Set.of(kept.id()), rows(live()).keySet());
        assertTrue(Files.exists(newest));
    }

    // DB-CQ-07
    @Test void aNewestBackupWithADamagedCheckpointIsStillRefusedAndTheOlderValidOneIsRestored() throws Exception {
        var db = start();
        saved(db, Difficulty.EASY, "A", "B");
        DatabaseBackup.rotate(db);                                    // generation 1: valid
        setting(db, "second", "yes");
        DatabaseBackup.rotate(db);                                    // generation 2
        var older = generations().get(0);
        var newest = generations().get(1);
        var olderImage = dump(older);
        try (var c = raw(newest); var s = c.createStatement()) {      // damage inside the newest backup file
            s.executeUpdate("UPDATE match_checkpoints SET state=CAST(replace(CAST(state AS TEXT),'<entry','<entry ') AS BLOB)");
        }
        byte[] tampered = Files.readAllBytes(newest);
        Files.writeString(live(), "corrupted live database");

        start();

        assertEquals(olderImage, dump(live()), "Recovery did not fall back to the older valid backup");
        assertArrayEquals(tampered, Files.readAllBytes(newest), "The refused backup was changed");
        assertEquals(List.of(), quarantines(), "Recovery quarantined a backup instead of refusing it");
        assertEquals(1, files("cheetah-damaged-*.backup").size());
    }

    // DB-CQ-08
    @Test void aLockedDatabaseLeavesTheRowsInPlaceAndTheNextRotationQuarantinesThem() throws Exception {
        var db = start();
        DatabaseBackup.rotate(db);
        var abandoned = saved(db, Difficulty.HARD, "A", "B");
        damage(abandoned.id());
        setting(db, "pending", "1");                         // a change only the next backup can hold
        var before = dump(live());
        try (var lock = raw(live()); var s = lock.createStatement()) {
            s.execute("BEGIN IMMEDIATE");                             // another writer holds the database
            var failure = assertThrows(java.io.IOException.class, () -> DatabaseBackup.rotate(db));
            Throwable cause = failure;
            while (cause.getCause() != null) cause = cause.getCause();
            assertTrue(cause instanceof java.sql.SQLException sql && sql.getErrorCode() == 5, "not SQLITE_BUSY: " + cause);
            s.execute("ROLLBACK");
        }
        assertEquals(before, dump(live()), "A failed quarantine changed the profile");
        assertEquals(List.of(), quarantines(), "A failed quarantine left its copy behind");
        assertEquals(1, generations().size());

        DatabaseBackup.rotate(db);
        assertEquals(Map.of(), rows(live()));
        assertEquals(1, quarantines().size());
        assertEquals(before, dump(quarantines().get(0)));
        assertEquals(2, generations().size());
    }

    // DB-CQ-09
    @Test void aProcessStoppedDuringTheQuarantineLeavesAConsistentProfile() throws Exception {
        var db = start();
        DatabaseBackup.rotate(db);
        var abandoned = saved(db, Difficulty.MEDIUM, "A", "B");
        damage(abandoned.id());
        var before = dump(live());
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var child = new ProcessBuilder(java, "-Xmx256m", "-cp", System.getProperty("java.class.path"),
                RotatingProcess.class.getName(), dir.toString()).redirectErrorStream(true).start();
        try {
            var output = new BufferedReader(new InputStreamReader(child.getInputStream(), StandardCharsets.UTF_8));
            String line;
            while ((line = output.readLine()) != null && !line.equals("READY")) { /* JVM notices */ }
            assertEquals("READY", line, "The second process did not open the profile");
            try (var lock = raw(live()); var s = lock.createStatement()) {
                s.execute("BEGIN IMMEDIATE");    // the copy can be written, the removal has to wait
                child.getOutputStream().write('\n');
                child.getOutputStream().flush();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
                while (quarantines().isEmpty() && System.nanoTime() < deadline) Thread.sleep(5);
                assertEquals(1, quarantines().size(), "The second process did not reach the removal");
                child.destroyForcibly();                              // stopped between the copy and the removal
                assertTrue(child.waitFor(30, TimeUnit.SECONDS));
                s.execute("ROLLBACK");
            }
        } finally {
            child.destroyForcibly();
        }
        assertEquals("ok", value(live(), "PRAGMA integrity_check"));
        assertEquals(before, dump(live()), "The stopped process changed the profile");
        assertEquals(before, dump(quarantines().get(0)));

        DatabaseBackup.rotate(db);
        assertEquals(Map.of(), rows(live()));
        assertEquals(2, quarantines().size(), "The rows were not quarantined by the next rotation");
        assertEquals(before, dump(quarantines().get(1)));
        assertEquals(dump(live()), dump(generations().get(generations().size() - 1)));
    }

    /** Second process for DB-CQ-09: opens the profile, reports READY, rotates when told to, and is stopped there. */
    public static final class RotatingProcess {
        public static void main(String[] args) throws Exception {
            Path profile = Path.of(args[0]);
            DatabaseManager.start(profile);
            var db = DatabaseManager.forFile(profile.resolve("history.csv"));
            new QuestionRepository(profile.resolve("questions.xlsx")).list();
            System.out.println("READY");
            System.out.flush();
            new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
            DatabaseBackup.rotate(db);
            System.out.println("ROTATED");
        }
    }

    // DB-CQ-10
    @Test void damagedReferenceDataIsNotQuarantinedAndStillBlocksUntilTheNextStartReinstallsIt() throws Exception {
        var db = start();
        var active = saved(db, Difficulty.EASY, "A", "B");
        try (var c = raw(live()); var s = c.createStatement()) {
            assertEquals(1, s.executeUpdate("UPDATE profile_content SET payload=x'00' WHERE name='tutorial/v1'"));
        }
        var stored = rows(live());
        assertThrows(java.io.IOException.class, () -> DatabaseBackup.rotate(db), "Damaged reference data was accepted");
        assertEquals(List.of(), quarantines());
        assertEquals(List.of(), generations());
        assertEquals(stored, rows(live()), "An intact checkpoint was removed");

        DatabaseBackup.rotate(start());
        assertEquals(1, generations().size());
        assertEquals(stored, rows(generations().get(0)));
        assertEquals(Set.of(active.id()), rows(live()).keySet());
    }

    // DB-CQ-11
    @Test void theDesktopIsToldAboutTheQuarantineAndOnceForEachRunOfFailedBackups() throws Exception {
        ProfileSync.notices(stale -> { });                            // a notice left by an earlier test is not ours
        ProfileSync.notices(null);
        var db = start();
        var notices = Collections.synchronizedList(new ArrayList<String>());
        try {
            var abandoned = saved(db, Difficulty.HARD, "A", "B");
            damage(abandoned.id());
            ProfileSync.startBackups(db);         // the desktop's first backup runs before the window registers
            drain();
            assertEquals(1, quarantines().size());
            ProfileSync.notices(notices::add);
            assertEquals(1, notices.size(), "The notice raised before registration was not delivered");
            assertTrue(notices.get(0).startsWith("A damaged saved-game snapshot was set aside."), notices.get(0));
            assertTrue(notices.get(0).endsWith(quarantines().get(0).getFileName().toString()), notices.get(0));

            var questions = db.questions();
            db.cache(List.of());                                      // every backup now fails
            ProfileSync.snapshot(db);
            drain();
            ProfileSync.snapshot(db);
            drain();
            assertEquals(2, notices.size(), "A run of failed backups was not reported exactly once: " + notices);
            assertTrue(notices.get(1).startsWith("Automatic backups of the game data are not working ("), notices.get(1));

            db.cache(questions);
            setting(db, "works", "again");
            ProfileSync.snapshot(db);
            drain();
            assertEquals(2, notices.size(), "A working backup raised a notice");
            db.cache(List.of());
            ProfileSync.snapshot(db);
            drain();
            assertEquals(3, notices.size(), "A new failure after a working backup was not reported");
            db.cache(questions);
            ProfileSync.snapshot(db);
            drain();
            assertEquals(3, notices.size());
        } finally {
            ProfileSync.notices(null);
        }
    }

    // DB-CQ-12
    @Test void anOfflineRotationReportsThroughItsResultAndNotToTheDesktop() throws Exception {
        ProfileSync.notices(stale -> { });
        ProfileSync.notices(null);
        var db = start();
        var notices = Collections.synchronizedList(new ArrayList<String>());
        try {
            ProfileSync.notices(notices::add);
            var abandoned = saved(db, Difficulty.EASY, "A", "B");
            damage(abandoned.id());
            DatabaseBackup.rotate(db);                    // not the desktop's profile: no window notice
            assertEquals(1, quarantines().size());
            assertEquals(List.of(), notices);
        } finally {
            ProfileSync.notices(null);
        }
    }
}
