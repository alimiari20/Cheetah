package database;

import java.nio.file.*;
import java.util.*;
import model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ProfileRecoveryTest {
    @TempDir Path dir;

    private DatabaseManager start() throws Exception {
        DatabaseManager.start(dir);
        return DatabaseManager.forFile(dir.resolve("history.csv"));
    }

    @Test void rotationSkipsBrokenNewestAndPreservesDamage() throws Exception {
        var db = start();
        var questions = new QuestionRepository(dir.resolve("questions.xlsx")).list();
        for (int i=1; i<=4; i++) {
            String value = Integer.toString(i);
            db.transaction(c -> {
                DatabaseManager.update(c,"INSERT OR REPLACE INTO application_settings VALUES('version',?)",value);
                return null;
            });
            DatabaseBackup.rotate(db);
        }
        DatabaseBackup.rotate(db);
        List<Path> copies;
        try (var files = Files.list(dir)) {
            copies = files.filter(p -> p.getFileName().toString().startsWith("cheetah-auto-")).sorted().toList();
        }
        assertEquals(3,copies.size());
        Files.writeString(copies.get(2),"broken");
        Path live = dir.resolve("cheetah.db");
        Files.delete(live);
        var recovered = start();
        String version = recovered.read(c -> {
            try (var s=c.createStatement(); var r=s.executeQuery("SELECT value FROM application_settings")) {
                assertTrue(r.next());
                return r.getString(1);
            }
        });
        assertEquals("3",version);
        assertEquals("broken",Files.readString(copies.get(2)));
        Files.writeString(live,"corrupted live database");
        start();
        assertEquals(questions,new QuestionRepository(dir.resolve("questions.xlsx")).list());
        try (var files = Files.newDirectoryStream(dir,"cheetah-damaged-*")) {
            assertEquals("corrupted live database",Files.readString(files.iterator().next()));
        }
    }

    @Test void mergeHistoryAndRebuildFromFiles() throws Exception {
        var db = start();
        var bank = new QuestionRepository(dir.resolve("questions.xlsx"));
        var questions = bank.list();
        Path csv = dir.resolve("history.csv");
        String first = "1,easy,10/12/2026; 10:11:12,\"א,ב\",'=B,,,00:01:02\n";
        String second = "2,easy,11/12/2026; 10:11:12,C,D,,,00:01:03\n";
        String header = HistoryRepository.HEADER+"\n";
        Files.writeString(csv,header+first);
        var history = new HistoryRepository(csv);
        history.reconcile();
        Files.delete(csv);
        history.reconcile();
        assertEquals((header+first).replace("\n",System.lineSeparator()),Files.readString(csv));
        Files.writeString(csv,header+second+"bad row\n");
        history.reconcile();
        assertEquals((header+first+second).replace("\n",System.lineSeparator()),Files.readString(csv));
        assertEquals(2,MatchStore.history(db).size());
        Files.delete(dir.resolve("cheetah.db"));
        var rebuilt = start();
        history.reconcile();
        assertEquals(2,MatchStore.history(rebuilt).size());
        assertEquals(questions,bank.list());
        assertEquals(questions,rebuilt.questions());
    }

    @Test void damagedExcelAndMissingDatabaseRecoverTogether() throws Exception {
        var db = start();
        var bank = new QuestionRepository(dir.resolve("questions.xlsx"));
        var expected = bank.list();
        DatabaseBackup.rotate(db);
        Files.delete(dir.resolve("cheetah.db"));
        Files.writeString(bank.workbookPath(),"bad workbook");
        Files.delete(bank.backupPath());
        start();
        assertEquals(expected,bank.list());
        assertEquals(-1,Files.mismatch(bank.workbookPath(),bank.backupPath()));
        try (var files = Files.newDirectoryStream(dir,"questions-corrupt-*.xlsx")) {
            assertEquals("bad workbook",Files.readString(files.iterator().next()));
        }
    }

    @Test void truncatedCsvKeepsCompleteUnimportedRows() throws Exception {
        var db = start();
        Path csv = dir.resolve("history.csv");
        String intact = HistoryRepository.HEADER + "\n1,easy,10/12/2026; 10:11:12,A,B,,,00:01:02\n";
        Files.writeString(csv,intact+"2,easy,\"unfinished");
        new HistoryRepository(csv).reconcile();
        assertEquals(intact.replace("\n",System.lineSeparator()),Files.readString(csv));
        assertEquals(1,MatchStore.history(db).size());
    }

    @Test void orphanJournalBlocksInitialization() throws Exception {
        Files.writeString(dir.resolve("cheetah.db-wal"),"pending");
        assertThrows(java.io.IOException.class,this::start);
        assertFalse(Files.exists(dir.resolve("cheetah.db")));
    }
}
