package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.*;

class QuestionWorkbookIntegrityTest {
    @TempDir Path directory;

    @Test
    void editedWorkbookWithOriginalProofIsQuarantinedAndRecovered() throws IOException {
        Path file = directory.resolve("questions.xlsx");
        var repo = new QuestionRepository(file);
        var original = repo.list();
        byte[] saved = Files.readAllBytes(file);
        var edited = new ArrayList<>(original);
        Question q = edited.get(0);
        edited.set(0, new Question(q.id(), q.difficulty(), q.category(), q.text(),
                q.choices(), (q.correctIndex() + 1) % 4, q.explanation(), q.hebrew()));

        // Keep a readable XLSX but attach the previous workbook's 64-character HMAC.
        byte[] changed = QuestionWorkbook.write(file, edited);
        System.arraycopy(saved, saved.length - 64, changed, changed.length - 64, 64);
        Files.write(file, changed);
        try (var input = Files.newInputStream(file)) {
            assertEquals(edited, QuestionRepository.readWorkbook(input, false));
        }
        assertThrows(IOException.class, () -> QuestionWorkbook.verify(file, changed));

        var result = new QuestionRepository(file).loadForPlay();

        assertTrue(result.recovered());
        assertEquals(original, result.questions());
        assertArrayEquals(saved, Files.readAllBytes(file));
        assertArrayEquals(saved, Files.readAllBytes(repo.backupPath()));
        try (var copies = Files.newDirectoryStream(directory, "questions-corrupt-*.xlsx")) {
            assertArrayEquals(changed, Files.readAllBytes(copies.iterator().next()));
        }
    }

    @Test
    void backupSignedByAnotherBankCannotRestoreAMissingPrimary() throws IOException {
        Path file = directory.resolve("questions.xlsx");
        var local = new QuestionRepository(file);
        var other = new QuestionRepository(directory.resolve("other.xlsx"));
        assertEquals(local.list(), other.list());
        byte[] foreign = Files.readAllBytes(other.backupPath());
        QuestionWorkbook.verify(other.workbookPath(), foreign);
        Path key = directory.resolve("questions.xlsx.auth-key");
        byte[] originalKey = Files.readAllBytes(key);
        Files.write(local.backupPath(), foreign);
        Files.delete(file);

        assertThrows(IOException.class, () -> new QuestionRepository(file).loadForPlay());

        assertFalse(Files.exists(file));
        assertArrayEquals(foreign, Files.readAllBytes(local.backupPath()));
        assertArrayEquals(originalKey, Files.readAllBytes(key));
    }
}
