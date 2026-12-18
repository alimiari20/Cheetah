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
    void truncatedJournalCannotDuplicateARetriedInsert() throws IOException {
        var file = directory.resolve("questions.xlsx");
        var repo = new QuestionRepository(file);
        var before = repo.list();
        var after = new java.util.ArrayList<>(before);
        var q = before.get(0);
        after.add(new Question("retry", q.difficulty(), q.category(), "A retry?",
                q.choices(), q.correctIndex(), q.explanation()));
        var staged = QuestionWorkbook.write(file, after);
        var pending = directory.resolve("questions.pending.xlsx");
        Files.write(pending, java.util.Arrays.copyOf(staged, staged.length / 2));
        assertEquals(before, new QuestionRepository(file).list());
        assertTrue(repo.saveIfUnchanged(before, after));
        assertFalse(new QuestionRepository(file).saveIfUnchanged(before, after));
        assertEquals(after, new QuestionRepository(file).list());
        assertFalse(Files.exists(pending));
        assertArrayEquals(Files.readAllBytes(file), Files.readAllBytes(repo.backupPath()));
    }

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
