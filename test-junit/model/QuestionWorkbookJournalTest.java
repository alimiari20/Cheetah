package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class QuestionWorkbookJournalTest {
    @TempDir Path directory;

    @Test
    void matchingJournalAndBackupStillRequireAValidProof() throws IOException {
        Path file = directory.resolve("questions.xlsx");
        Path pending = directory.resolve("questions.pending.xlsx");
        var repo = new QuestionRepository(file);
        var original = repo.list();
        byte[] primary = Files.readAllBytes(file);
        byte[] invalid = primary.clone();
        int last = invalid.length - 1;
        invalid[last] = (byte) (invalid[last] == '0' ? '1' : '0');
        Files.write(pending, invalid);
        Files.write(repo.backupPath(), invalid);

        var result = new QuestionRepository(file).loadForPlay();

        assertFalse(result.recovered());
        assertEquals(original, result.questions());
        assertArrayEquals(primary, Files.readAllBytes(file));
        assertArrayEquals(invalid, Files.readAllBytes(repo.backupPath()));
        assertFalse(Files.exists(pending));
    }

    @Test
    void validButUncommittedJournalCannotSupersedeBackupDuringRecovery() throws IOException {
        Path file = directory.resolve("questions.xlsx");
        Path pending = directory.resolve("questions.pending.xlsx");
        var repo = new QuestionRepository(file);
        var committed = repo.list();
        byte[] backup = Files.readAllBytes(repo.backupPath());
        var uncommitted = committed.subList(1, committed.size());
        QuestionRepository.validate(uncommitted);
        byte[] staged = QuestionWorkbook.write(file, uncommitted);
        QuestionWorkbook.verify(file, staged);
        Files.write(pending, staged);
        Files.delete(file);

        var result = new QuestionRepository(file).loadForPlay();

        assertTrue(result.recovered());
        assertEquals(committed, result.questions());
        assertArrayEquals(backup, Files.readAllBytes(file));
        assertArrayEquals(backup, Files.readAllBytes(repo.backupPath()));
        assertFalse(Files.exists(pending));
    }
}
