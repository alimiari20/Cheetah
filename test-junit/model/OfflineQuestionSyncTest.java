package model;

import database.DatabaseManager;
import database.QuestionStore;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class OfflineQuestionSyncTest {
    @TempDir Path dir;

    private Path journal() { return dir.resolve("questions.offline-sync"); }
    private QuestionRepository bank() { return new QuestionRepository(dir.resolve("questions.xlsx")); }
    private DatabaseManager online() throws IOException {
        DatabaseManager.start(dir);
        return DatabaseManager.forFile(bank().workbookPath());
    }
    private void offline() throws IOException {
        // No active database for this profile, just as on an Excel-only launch.
        DatabaseManager.start(dir.resolve("other"));
        assertNull(DatabaseManager.forFile(bank().workbookPath()));
    }
    private Question item(String id, String prompt) {
        return new Question(id, Difficulty.EASY, "Colors", prompt,
                List.of("red","green","blue","yellow"), 2, "Blue is third.",
                new QuestionTranslation("איזה צבע?", List.of("אדום","ירוק","כחול","צהוב"), "כחול הוא השלישי."));
    }

    @Test void multipleOfflineSavesSurviveRestartsWithoutReinsertingDeletedRows() throws Exception {
        online();
        var original = bank().list();
        offline();
        var rows = new ArrayList<>(original);
        rows.add(item("local", "New color?"));
        assertTrue(bank().saveIfUnchanged(original, rows));
        offline();
        assertEquals(rows, bank().list());
        rows.set(0, item(original.get(0).id(), "Edited color?"));
        bank().saveAll(rows);
        offline();
        rows.remove(1);
        bank().saveAll(rows);
        assertFalse(bank().saveIfUnchanged(original, original));
        assertThrows(IllegalArgumentException.class, () -> bank().saveAll(rows.subList(0,29)));
        var duplicate = new ArrayList<>(rows);
        duplicate.add(rows.get(0));
        assertThrows(IllegalArgumentException.class, () -> bank().saveAll(duplicate));
        for (int i=0; i<3; i++) {
            var db = online();
            assertEquals(rows, bank().loadForPlay().questions());
            var stored = QuestionStore.load(db);
            assertEquals(rows, stored.questions());
            assertArrayEquals(stored.sealed(), Files.readAllBytes(bank().workbookPath()));
            assertArrayEquals(stored.sealed(), Files.readAllBytes(bank().backupPath()));
            assertFalse(Files.exists(journal()));
            var edited = stored.questions().get(0);
            assertEquals("blue", edited.answers(false).get(edited.correctIndex()));
            assertEquals("כחול", edited.answers(true).get(edited.correctIndex()));
        }
    }

    @Test void divergentAuthenticatedVersionsAndStaleSqlWriterAreRejected() throws Exception {
        var db = online();
        var base = bank().list();
        var snapshot = QuestionStore.load(db);
        offline();
        var local = base.subList(1,base.size());
        bank().saveAll(local);
        byte[] image = Files.readAllBytes(bank().workbookPath());
        var remote = base.subList(0,base.size()-1);
        var other = QuestionWorkbook.write(bank().workbookPath(),remote);
        QuestionStore.commit(db,remote,other);
        assertThrows(IOException.class, () -> QuestionStore.synchronizeOffline(db,snapshot,local,image));
        for (int i=0;i<2;i++) {
            var reopened = online();
            assertThrows(IOException.class, () -> bank().list());
            assertEquals(remote, QuestionStore.load(reopened).questions());
            assertArrayEquals(image, Files.readAllBytes(bank().workbookPath()));
            assertArrayEquals(image, Files.readAllBytes(bank().backupPath()));
            assertTrue(Files.exists(journal()));
        }
    }

    @Test void transactionFailureRollsBackAndRetryIsIdempotent() throws Exception {
        online();
        var base = bank().list();
        offline();
        var local = base.subList(1, base.size());
        bank().saveAll(local);
        var db = online();
        db.transaction(c -> {
            try (var s=c.createStatement()) {
                s.execute("CREATE TRIGGER reject_sync BEFORE INSERT ON question_answers BEGIN SELECT RAISE(ABORT,'stop'); END");
            }
            return null;
        });
        for (int i=0;i<2;i++) {
            assertThrows(IOException.class, () -> bank().list());
            assertEquals(base, QuestionStore.load(db).questions());
            assertTrue(Files.exists(journal()));
        }
        db.transaction(c -> { try (var s=c.createStatement()) { s.execute("DROP TRIGGER reject_sync"); } return null; });
        byte[] receipt = Files.readAllBytes(journal());
        assertEquals(local, bank().list());
        // Crash after SQL commit, before removing the signed intent.
        Files.write(journal(), receipt);
        var reopened = online();
        assertEquals(local, bank().list());
        assertEquals(local, QuestionStore.load(reopened).questions());
        assertFalse(Files.exists(journal()));
    }

    @Test void backupRenameDecidesInterruptedOfflinePublication() throws Exception {
        online();
        var base = bank().list();
        offline();
        var local = base.subList(1,base.size());
        Path primary = bank().workbookPath();
        byte[] old = Files.readAllBytes(primary);
        byte[] next = QuestionWorkbook.write(primary,local);
        String hash = OfflineQuestionEdit.digest(old);
        var edit = new OfflineQuestionEdit(hash,hash,OfflineQuestionEdit.digest(next));
        for (boolean committed : List.of(false,true)) {
            Files.write(journal(),edit.signed(primary));
            Files.write(dir.resolve("questions.pending.xlsx"),next);
            if (committed) Files.write(bank().backupPath(),next);
            var db = online();
            assertEquals(committed ? local : base,bank().list());
            assertEquals(committed ? local : base,QuestionStore.load(db).questions());
            assertFalse(Files.exists(dir.resolve("questions.pending.xlsx")));
            assertFalse(Files.exists(journal()));
        }
    }

    @Test void replacingBothCopiesWithAnOlderSignedPairCannotUndoADeletion() throws Exception {
        online();
        var base = bank().list();
        var old = Files.readAllBytes(bank().workbookPath());
        offline();
        bank().saveAll(base.subList(1,base.size()));
        var latest = Files.readAllBytes(bank().workbookPath());
        Files.write(bank().workbookPath(),old);
        Files.write(bank().backupPath(),old);
        var db = online();
        assertThrows(IOException.class, () -> bank().list());
        assertTrue(Files.exists(journal()));
        assertEquals(base, QuestionStore.load(db).questions());
        Files.write(bank().workbookPath(),latest);
        Files.write(bank().backupPath(),latest);
        assertEquals(base.subList(1,base.size()),bank().list());
    }

    @Test void unsignedOrUnrelatedBackupIsNeverSilentlyChosenOverOfflineChanges() throws Exception {
        online();
        var base = bank().list();
        offline();
        byte[] prior = Files.readAllBytes(bank().workbookPath());
        var local = base.subList(1,base.size());
        bank().saveAll(local);
        byte[] saved = Files.readAllBytes(bank().backupPath());
        Files.write(bank().backupPath(),prior);
        var db = online();
        assertThrows(IOException.class, () -> bank().list());
        assertArrayEquals(prior,Files.readAllBytes(bank().backupPath()));
        Files.writeString(bank().backupPath(),"corrupt");
        assertEquals(local,bank().list());
        assertArrayEquals(saved, Files.readAllBytes(bank().backupPath()));
        assertEquals(local,QuestionStore.load(db).questions());
    }

    @Test void tamperingFailsClosedAndDamagedPrimaryRecoversFromTheLatestBackup() throws Exception {
        online();
        var base = bank().list();
        offline();
        var local = base.subList(1,base.size());
        bank().saveAll(local);
        byte[] receipt = Files.readAllBytes(journal());
        byte[] damaged = receipt.clone();
        damaged[30] ^= 1;
        Files.write(journal(),damaged);
        var db = online();
        assertThrows(IOException.class, () -> bank().list());
        assertEquals(base,QuestionStore.load(db).questions());
        Files.write(journal(),receipt);
        Files.writeString(bank().workbookPath(),"damaged");
        assertTrue(bank().loadForPlay().recovered());
        assertEquals(local,QuestionStore.load(db).questions());
    }
}
