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
}
