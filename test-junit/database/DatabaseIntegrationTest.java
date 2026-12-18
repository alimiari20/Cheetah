package database;

import model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DatabaseIntegrationTest {
    @TempDir Path dir;

    private int count(DatabaseManager db, String table) throws Exception {
        return db.transaction(c -> {
            try (var s = c.createStatement(); var r = s.executeQuery("SELECT count(*) FROM " + table)) {
                r.next();
                return r.getInt(1);
            }
        });
    }

    @Test void migrationRollbackForeignKeysAndBackup() throws Exception {
        var db = new DatabaseManager(dir);
        assertEquals(2,count(new DatabaseManager(dir),"schema_versions"));
        assertThrows(DatabaseException.class, () -> db.transaction(c -> {
            DatabaseManager.update(c,"INSERT INTO application_settings VALUES('language','he')");
            DatabaseManager.update(c,"INSERT INTO game_players(game,place,name) VALUES(1,1,'A')");
            return null;
        }));
        assertEquals(0,count(db,"application_settings"));
        assertTrue(Files.size(DatabaseBackup.create(db)) > 0);
        db.transaction(c -> {
            DatabaseManager.update(c,"INSERT INTO schema_versions(version) VALUES(3)");
            return null;
        });
        assertThrows(DatabaseException.class, () -> new DatabaseManager(dir));
    }

    @Test void workbookImportRestartAndConcurrentEdit() throws Exception {
        var repo = new QuestionRepository(dir.resolve("questions.xlsx"));
        var initial = repo.list();
        assertEquals(40,initial.size());
        var edited = new ArrayList<>(initial);
        Collections.swap(edited,0,1);
        repo.saveAll(edited);
        DatabaseManager.start(dir);
        var db = DatabaseManager.forFile(repo.workbookPath());
        assertEquals(edited,repo.list());
        assertEquals(160,count(db,"question_answers"));
        assertEquals(40,count(db,"question_translations"));
        assertFalse(repo.saveIfUnchanged(initial,edited));
        assertTrue(repo.saveIfUnchanged(edited,initial));
        DatabaseManager.start(dir);
        assertEquals(initial,new QuestionRepository(repo.workbookPath()).list());
        assertEquals(40,count(db,"questions"));
        assertEquals(0,count(db,"authentication_verifiers"));
    }

    @Test void crudRecoveryAndFailedCommit() throws Exception {
        DatabaseManager.start(dir);
        var repo = new QuestionRepository(dir.resolve("questions.xlsx"));
        var initial = repo.list();
        var db = DatabaseManager.forFile(repo.workbookPath());
        var updated = new ArrayList<>(initial);
        var q = initial.get(0);
        updated.add(new Question("extra",q.difficulty(),q.category(),"An additional prompt?",
                q.choices(),q.correctIndex(),q.explanation()));
        assertTrue(repo.saveIfUnchanged(initial,updated));
        assertEquals(41,count(db,"questions"));
        var edited = new ArrayList<>(updated);
        edited.set(40,new Question("extra",q.difficulty(),q.category(),"Changed prompt?",
                q.choices(),q.correctIndex(),q.explanation()));
        assertTrue(repo.saveIfUnchanged(updated,edited));
        Files.writeString(repo.workbookPath(),"damaged");
        Files.delete(repo.backupPath());
        DatabaseManager.start(dir);
        assertEquals(edited,repo.list());
        assertTrue(Files.isRegularFile(repo.backupPath()));
        db.transaction(c -> {
            DatabaseManager.update(c,"CREATE TRIGGER stop BEFORE DELETE ON questions BEGIN SELECT RAISE(ABORT,'failed'); END");
            return null;
        });
        assertThrows(DatabaseException.class, () -> repo.saveIfUnchanged(edited,initial));
        assertEquals(edited,repo.list());
        db.transaction(c -> { DatabaseManager.update(c,"DROP TRIGGER stop"); return null; });
        assertTrue(repo.saveIfUnchanged(edited,initial));
        assertEquals(40,count(db,"questions"));
        assertEquals(160,count(db,"question_answers"));
    }

    @Test void csvRetryAfterFailureAndConflictingRankings() throws Exception {
        var csv = dir.resolve("history.csv");
        var original = HistoryRepository.HEADER + "\n1,easy,10/12/2026; 10:11:12,A,B,,,00:01:02\n";
        Files.writeString(csv,original);
        DatabaseManager.start(dir);
        var db = DatabaseManager.forFile(csv);
        var history = new HistoryRepository(csv);
        db.transaction(c -> {
            DatabaseManager.update(c,"CREATE TRIGGER stop BEFORE INSERT ON game_players BEGIN SELECT RAISE(ABORT,'failed'); END");
            return null;
        });
        assertThrows(DatabaseException.class,history::reconcile);
        assertEquals(0,count(db,"games"));
        db.transaction(c -> { DatabaseManager.update(c,"DROP TRIGGER stop"); return null; });
        history.reconcile();
        history.reconcile();
        assertEquals(1,count(db,"games"));
        assertEquals(2,count(db,"game_players"));
        assertEquals(original,Files.readString(csv));
        Files.writeString(csv,original.replace(",A,B,",",B,A,"));
        assertThrows(DatabaseException.class,history::reconcile);
    }

    @Test void sqliteReplaySurvivesRestartAndDamagedSidecar() throws Exception {
        Path csv = dir.resolve("history.csv");
        Files.writeString(csv, HistoryRepository.HEADER + "\n1,easy,10/12/2026; 10:11:12,A,B,,,00:01:02\n");
        DatabaseManager.start(dir);
        var history = new HistoryRepository(csv);
        var entry = history.readEntries().get(0);
        var repo = new ReplayRepository(history);
        var players = List.of(new Replay.Participant("A",PlayerColor.RED,AiLevel.HUMAN),
                new Replay.Participant("B",PlayerColor.BLUE,AiLevel.HARD));
        var positions = Collections.nCopies(8,-1);
        var start = new Replay.Frame(Replay.Kind.START,0,1,0,GameSession.Phase.ROLL,null,0,false,0,
                positions,List.of(),List.of(),List.of(),List.of(),null,null,0);
        var finish = new Replay.Frame(Replay.Kind.FINISH,62000,2,0,GameSession.Phase.FINISHED,null,0,false,0,
                positions,List.of(PlayerColor.RED,PlayerColor.BLUE),List.of(),List.of(),List.of(),null,null,0);
        var replay = new Replay(new BoardRepository().load(Difficulty.EASY),players,List.of(start,finish));
        repo.save(entry,replay);
        var drained = new java.util.concurrent.CountDownLatch(1);
        ProfileSync.submit(drained::countDown);
        assertTrue(drained.await(10,java.util.concurrent.TimeUnit.SECONDS));
        Path sidecar = dir.resolve("history.csv.replays/1.replay.gz");
        var original = Files.readAllBytes(sidecar);
        Files.delete(sidecar);
        DatabaseManager.start(dir);
        var db = DatabaseManager.forFile(csv);
        history.reconcile();
        assertEquals(Set.of(1),repo.available(history.readEntries()));
        assertEquals(replay.frames(),repo.load(entry).orElseThrow().frames());
        assertArrayEquals(original,Files.readAllBytes(sidecar));
        MatchStore.record(db,entry,replay,original);
        assertEquals(2,count(db,"game_events"));
        assertThrows(DatabaseException.class, () -> MatchStore.record(db,entry,replay,new byte[]{1}));
        Files.writeString(sidecar,"corrupt");
        assertTrue(repo.load(entry).isPresent());
        assertEquals("corrupt",Files.readString(sidecar));
        db.transaction(c -> { DatabaseManager.update(c,"UPDATE replays SET recording=x'00'"); return null; });
        Files.delete(sidecar);
        assertTrue(repo.load(entry).isEmpty());
        assertFalse(Files.exists(sidecar));
    }

    @Test void verifiedRestoreRequiresOriginalKeyAndNoNewerWorkbook() throws Exception {
        DatabaseManager.start(dir);
        var bank = new QuestionRepository(dir.resolve("questions.xlsx"));
        var questions = bank.list();
        var db = DatabaseManager.forFile(bank.workbookPath());
        var backup = DatabaseBackup.create(db);
        Path live = dir.resolve("cheetah.db");
        if (Files.getFileStore(dir).supportsFileAttributeView("posix")) {
            for (Path path : List.of(live,backup))
                assertEquals("rw-------",java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(path)));
        }
        assertThrows(java.io.IOException.class, () -> DatabaseBackup.restore(backup,dir));
        var different = Files.createDirectory(dir.resolve("different profile"));
        new QuestionRepository(different.resolve("questions.xlsx")).list();
        assertThrows(java.io.IOException.class, () -> DatabaseBackup.restore(backup,different));
        assertFalse(Files.exists(different.resolve("cheetah.db")));
        var updated = new ArrayList<>(questions);
        Collections.swap(updated,0,1);
        bank.saveAll(updated);
        var latest = DatabaseBackup.create(db);
        Files.move(live,dir.resolve("original.db"));
        assertThrows(java.io.IOException.class, () -> DatabaseBackup.restore(backup,dir));
        assertFalse(Files.exists(live));
        Path bad = Files.writeString(dir.resolve("invalid.backup"),"broken");
        assertThrows(java.io.IOException.class, () -> DatabaseBackup.restore(bad,dir));
        DatabaseBackup.restore(latest,dir);
        DatabaseManager.start(dir);
        assertEquals(updated,bank.list());
    }

    @Test void invalidRowsRecoverOnlyFromAuthenticatedCheckpoint() throws Exception {
        DatabaseManager.start(dir);
        var bank = new QuestionRepository(dir.resolve("questions.xlsx"));
        var expected = bank.list();
        var db = DatabaseManager.forFile(bank.workbookPath());
        db.transaction(c -> { DatabaseManager.update(c,"DELETE FROM question_answers WHERE slot=2"); return null; });
        assertEquals(expected,bank.list());
        assertEquals(160,count(db,"question_answers"));
        var before = Files.readAllBytes(bank.workbookPath());
        db.transaction(c -> { DatabaseManager.update(c,"UPDATE question_checkpoint SET sealed=x'00'"); return null; });
        assertThrows(java.io.IOException.class,bank::list);
        assertThrows(java.io.IOException.class,() -> DatabaseBackup.create(db));
        assertArrayEquals(before,Files.readAllBytes(bank.workbookPath()));
    }

    @Test void interruptedPublicationAndConflictingWorkbook() throws Exception {
        DatabaseManager.start(dir);
        var bank = new QuestionRepository(dir.resolve("questions.xlsx"));
        var list = new ArrayList<>(bank.list());
        var old = Files.readAllBytes(bank.workbookPath());
        Collections.swap(list,0,1);
        bank.saveAll(list);
        var current = Files.readAllBytes(bank.workbookPath());
        Files.write(bank.workbookPath(),old);
        assertThrows(java.io.IOException.class, bank::list);
        assertArrayEquals(old, Files.readAllBytes(bank.workbookPath()));
        Files.write(dir.resolve("questions.pending.xlsx"),current);
        DatabaseManager.start(dir);
        assertEquals(list,bank.list());
        assertArrayEquals(current, Files.readAllBytes(bank.workbookPath()));
    }

    @Test void committedSqliteEditRecoversBeforeEitherWorkbookRename() throws Exception {
        DatabaseManager.start(dir);
        var bank = new QuestionRepository(dir.resolve("questions.xlsx"));
        var initial = bank.list();
        var previous = Files.readAllBytes(bank.workbookPath());
        var edited = new ArrayList<>(initial);
        edited.remove(0);
        assertTrue(bank.saveIfUnchanged(initial, edited));
        var committed = Files.readAllBytes(bank.workbookPath());
        var journal = dir.resolve("questions.pending.xlsx");
        Files.write(journal, committed);
        Files.write(bank.workbookPath(), previous);
        Files.write(bank.backupPath(), previous);
        for (int restart = 0; restart < 2; restart++) {
            DatabaseManager.start(dir);
            assertEquals(edited, new QuestionRepository(bank.workbookPath()).list());
            assertArrayEquals(committed, Files.readAllBytes(bank.workbookPath()));
            assertArrayEquals(committed, Files.readAllBytes(bank.backupPath()));
            assertFalse(Files.exists(journal));
        }
    }

    @Test void multiRowReconciliationRejectsConflictWithoutPartialImport() throws Exception {
        DatabaseManager.start(dir);
        var csv = dir.resolve("history.csv");
        var db = DatabaseManager.forFile(csv);
        var history = new HistoryRepository(csv);
        String row = ",easy,10/12/2026; 10:11:12,A,B,,,00:01:02\n";
        String valid = HistoryRepository.HEADER + "\n1" + row + "2" + row;
        Files.writeString(csv,valid);
        history.reconcile();
        history.reconcile();
        Files.writeString(csv,valid.replace(",A,B,",",B,A,") + "3" + row);
        assertThrows(DatabaseException.class,history::reconcile);
        assertEquals(2,count(db,"games"));
        Files.writeString(csv,valid + "3" + row);
        history.reconcile();
        assertEquals(6,count(db,"game_players"));
    }

    @Test void waitingWriterRechecksAuthorizationAndLeavesEdtResponsive() throws Exception {
        DatabaseManager.start(dir);
        var bank = new QuestionRepository(dir.resolve("questions.xlsx"));
        var original = bank.list();
        var updated = new ArrayList<>(original);
        Collections.swap(updated,0,1);
        var db = DatabaseManager.forFile(bank.workbookPath());
        var authorized = new java.util.concurrent.atomic.AtomicBoolean(true);
        var done = new java.util.concurrent.CompletableFuture<Throwable>();
        var dispatched = new java.util.concurrent.CountDownLatch(1);
        try (var blocker = db.open()) {
            blocker.setAutoCommit(false);
            javax.swing.SwingUtilities.invokeLater(() -> {
                javax.swing.SwingUtilities.invokeLater(() -> {
                    authorized.set(false);
                    dispatched.countDown();
                });
                try {
                    bank.saveIfUnchanged(original,updated,() -> {
                        if (!authorized.get()) throw new SecurityException("Signed out");
                    });
                    done.complete(null);
                } catch (Throwable denied) { done.complete(denied); }
            });
            assertTrue(dispatched.await(4,java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(original,QuestionStore.load(db).questions());
            blocker.rollback();
        }
        assertInstanceOf(SecurityException.class,done.get(10,java.util.concurrent.TimeUnit.SECONDS));
        assertEquals(original,bank.list());
        assertTrue(bank.saveIfUnchanged(original,updated));
    }

    @Test void legacyBankMigrationAndMissingCheckpointConflict() throws Exception {
        DatabaseManager.start(dir);
        var bank = new QuestionRepository(dir.resolve("questions.xlsx"));
        var expected = bank.list();
        var db = DatabaseManager.forFile(bank.workbookPath());
        db.transaction(c -> {
            DatabaseManager.update(c,"DROP TABLE question_checkpoint");
            DatabaseManager.update(c,"DELETE FROM schema_versions WHERE version=2");
            return null;
        });
        DatabaseManager.start(dir);
        assertEquals(expected,bank.list());
        assertEquals(1,count(db,"question_checkpoint"));
        db.transaction(c -> {
            DatabaseManager.update(c,"DELETE FROM question_checkpoint");
            DatabaseManager.update(c,"UPDATE questions SET prompt='different' WHERE ordinal=0");
            return null;
        });
        assertThrows(java.io.IOException.class,bank::list);
        assertEquals(0,count(db,"question_checkpoint"));
    }
}
