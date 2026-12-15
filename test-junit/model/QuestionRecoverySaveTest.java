package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class QuestionRecoverySaveTest {
    @TempDir Path directory;

    @Test
    void staleEditorCannotOverwriteTheNewerBankRestoredDuringSave() throws IOException {
        Path file = directory.resolve("questions.xlsx");
        var editor = new QuestionRepository(file);
        var baseline = editor.list();
        var newer = baseline.subList(1, baseline.size());
        new QuestionRepository(file).saveAll(newer);
        byte[] committed = Files.readAllBytes(editor.backupPath());
        Files.delete(file);

        var staleEdit = baseline.subList(0, baseline.size() - 1);
        assertFalse(editor.saveIfUnchanged(baseline, staleEdit));

        assertArrayEquals(committed, Files.readAllBytes(file));
        assertArrayEquals(committed, Files.readAllBytes(editor.backupPath()));
        assertEquals(newer, new QuestionRepository(file).list());
    }

    @Test
    void editAfterRecoveryBecomesTheNextAuthenticatedRecoveryPoint() throws IOException {
        Path file = directory.resolve("questions.xlsx");
        var repo = new QuestionRepository(file);
        var initial = repo.list();
        Files.delete(file);
        var restored = repo.loadForPlay();
        assertTrue(restored.recovered());
        assertEquals(initial, restored.questions());

        var edited = initial.subList(1, initial.size());
        assertTrue(repo.saveIfUnchanged(restored.questions(), edited));
        byte[] saved = Files.readAllBytes(file);
        assertArrayEquals(saved, Files.readAllBytes(repo.backupPath()));
        Files.delete(file);

        var reopened = new QuestionRepository(file);
        var second = reopened.loadForPlay();
        assertTrue(second.recovered());
        assertEquals(edited, second.questions());
        assertArrayEquals(saved, Files.readAllBytes(file));
        assertFalse(reopened.loadForPlay().recovered());
    }
}
