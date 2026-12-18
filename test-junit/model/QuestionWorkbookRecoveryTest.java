package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

class QuestionWorkbookRecoveryTest {
    @TempDir Path directory;

    @Test
    void authenticatedMigrationPreservesEditsDeletionLanguagesAndOriginalFiles() throws Exception {
        Path legacy = directory.resolve("questions.tsv");
        var repo = new QuestionRepository(legacy);
        var edited = new ArrayList<>(repo.readExcel());
        Question removed = edited.remove(0);
        var userQuestion = bilingual("legacy-user-entry", "A modified source _x0041_ \r < & prompt");
        edited.add(userQuestion);
        LegacyQuestionFixture.signed(legacy, edited);
        byte[] legacyBytes = Files.readAllBytes(legacy);
        Path legacyKey = directory.resolve("questions.tsv.auth-key");
        byte[] keyBytes = Files.readAllBytes(legacyKey);
        assertEquals(edited, repo.list());
        assertEquals(edited, new QuestionRepository(repo.workbookPath()).list());
        assertArrayEquals(legacyBytes, Files.readAllBytes(legacy));
        assertArrayEquals(keyBytes, Files.readAllBytes(legacyKey));
        assertArrayEquals(Files.readAllBytes(repo.workbookPath()), Files.readAllBytes(repo.backupPath()));
        try (var excel = new ZipFile(repo.workbookPath().toFile())) {
            var sheet = excel.getEntry("xl/worksheets/sheet1.xml");
            assertNotNull(sheet);
            try (var stream = excel.getInputStream(sheet)) {
                String xml = new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                assertTrue(xml.contains(userQuestion.id()));
                assertTrue(xml.contains(userQuestion.hebrew().prompt()));
                assertFalse(xml.contains(">" + removed.id() + "<"));
            }
        }
        var choice = new QuestionBank(new Random(1), repo.loadForPlay().questions(), new Random(4));
        for (int i = 0; i < 20; i++) {
            var display = choice.nextForPlay(Difficulty.EASY).displayed();
            if (!display.id().equals(userQuestion.id())) continue;
            assertEquals(userQuestion.answers(true).get(2), display.answers(true).get(display.correctIndex()));
            return;
        }
        fail("Migrated question was not in the gameplay rotation");
    }

    @Test
    void latestSuccessfulEditAndDeletionSurviveCorruptionAndRestart() throws IOException {
        var repo = repository();
        var initial = repo.list();
        var updated = new ArrayList<>(initial);
        Question deleted = updated.remove(0);
        updated.add(bilingual("local-new", "Latest saved prompt"));
        repo.saveAll(updated);
        var latest = new ArrayList<>(updated);
        latest.set(latest.size() - 1, bilingual("local-new", "Latest *edited* prompt"));
        repo.saveAll(latest);
        byte[] expected = Files.readAllBytes(repo.workbookPath());
        byte[] damage = {1, 2, 3};
        Files.write(repo.workbookPath(), damage);
        var reopened = repository();
        var recovery = reopened.loadForPlay();
        assertTrue(recovery.recovered());
        assertEquals(latest, recovery.questions());
        assertFalse(recovery.questions().contains(deleted));
        assertArrayEquals(expected, Files.readAllBytes(reopened.workbookPath()));
        assertArrayEquals(expected, Files.readAllBytes(reopened.backupPath()));
        try (var files = Files.newDirectoryStream(directory, "questions-corrupt-*.xlsx")) {
            assertArrayEquals(damage, Files.readAllBytes(files.iterator().next()));
        }
    }

    @Test
    void incompleteJournalNeverOverridesAValidPrimaryButCommittedJournalRecovers() throws IOException {
        var repo = repository();
        var first = repo.list();
        var second = new ArrayList<>(first);
        second.add(bilingual("interrupted-edit", "Interrupted"));
        byte[] newBook = QuestionWorkbook.write(repo.workbookPath(), second);
        Path pending = directory.resolve("questions.pending.xlsx");
        Files.write(pending, newBook);
        assertEquals(first, repository().list(), "A prepared save has no effect before backup commit");
        assertFalse(Files.exists(pending));
        Files.write(pending, newBook);
        Files.write(repo.backupPath(), newBook);
        assertTrue(repository().loadForPlay().recovered());
        assertEquals(second, repository().list());
        assertFalse(Files.exists(pending));
        assertArrayEquals(newBook, Files.readAllBytes(repo.workbookPath()));
    }

    @Test
    void missingOrCorruptBackupCannotReplacePrimaryAndBothInvalidFailClosed() throws IOException {
        var repo = repository();
        var baseline = repo.list();
        byte[] primary = Files.readAllBytes(repo.workbookPath());
        Files.delete(repo.backupPath());
        assertEquals(baseline, repository().list());
        assertFalse(Files.exists(repo.backupPath()));
        assertArrayEquals(primary, Files.readAllBytes(repo.workbookPath()));

        repo.saveAll(baseline);
        // A new save can change ZIP timestamps even when the questions are unchanged.
        primary = Files.readAllBytes(repo.workbookPath());
        byte[] corrupt = {4, 5, 6};
        Files.write(repo.backupPath(), corrupt);
        assertEquals(baseline, repository().list());
        // A normal read does not select or rewrite the backup even when it is damaged.
        assertArrayEquals(corrupt, Files.readAllBytes(repo.backupPath()));
        assertArrayEquals(primary, Files.readAllBytes(repo.workbookPath()));
        Files.delete(repo.workbookPath());
        assertThrows(IOException.class, () -> repository().loadForPlay());
        assertArrayEquals(corrupt, Files.readAllBytes(repo.backupPath()));
        assertFalse(Files.exists(repo.workbookPath()));
    }

    @Test
    void deniedCommitPreservesBothCopiesUntilAuthorizedRetry() throws IOException {
        var repo = repository();
        var original = repo.list();
        var saved = Files.readAllBytes(repo.workbookPath());
        var update = new ArrayList<>(original);
        update.add(bilingual("retry", "Retry"));
        assertThrows(SecurityException.class, () -> repo.saveIfUnchanged(original, update,
                () -> { throw new SecurityException("Login expired"); }));
        assertArrayEquals(saved, Files.readAllBytes(repo.workbookPath()));
        assertArrayEquals(saved, Files.readAllBytes(repo.backupPath()));
        assertEquals(original, repository().list());
        assertTrue(repository().saveIfUnchanged(original, update));
        assertEquals(update, repository().list());
    }

    @Test
    void failedWriteLeavesPrimaryIntactAndStaleConcurrentWriterCannotOverwriteWinner() throws Exception {
        var repo = repository();
        var baseline = repo.list();
        byte[] saved = Files.readAllBytes(repo.workbookPath());
        Files.delete(repo.backupPath());
        Files.createDirectory(repo.backupPath());
        assertThrows(IOException.class, () -> repo.saveAll(baseline));
        assertArrayEquals(saved, Files.readAllBytes(repo.workbookPath()));
        Files.delete(repo.backupPath());
        var left = new ArrayList<>(baseline);
        left.add(bilingual("left", "Left"));
        var right = new ArrayList<>(baseline);
        right.add(bilingual("right", "Right"));
        var ready = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var one = executor.submit(() -> { ready.await(); return repository().saveIfUnchanged(baseline, left); });
            var two = executor.submit(() -> { ready.await(); return repository().saveIfUnchanged(baseline, right); });
            ready.countDown();
            assertNotEquals(one.get(), two.get());
        } finally {
            executor.shutdownNow();
        }
        var winner = repository().list();
        assertTrue(winner.equals(left) || winner.equals(right));
        Files.delete(repo.workbookPath());
        assertEquals(winner, repository().list());
    }

    @Test
    void aStrippedWorkbookCannotMigrateAgainOrActAsItsOwnProof() throws IOException {
        var repo = repository();
        repo.list();
        byte[] book = Files.readAllBytes(repo.workbookPath());
        int end = book.length - 22;
        while (end >= 0 && !(book[end] == 0x50 && book[end + 1] == 0x4b && book[end + 2] == 5 && book[end + 3] == 6)) end--;
        assertTrue(end >= 0);
        byte[] unsigned = java.util.Arrays.copyOf(book, end + 22);
        unsigned[end + 20] = 0;
        unsigned[end + 21] = 0;
        Files.write(repo.workbookPath(), unsigned);
        Files.write(repo.backupPath(), unsigned);
        assertThrows(IOException.class, () -> repository().list());
        assertArrayEquals(unsigned, Files.readAllBytes(repo.workbookPath()));
        assertArrayEquals(unsigned, Files.readAllBytes(repo.backupPath()));
    }

    @Test
    void establishedBankCannotSilentlyRemigrateAfterBothCopiesAndKeyAreLost() throws IOException {
        Path legacy = directory.resolve("questions.tsv");
        var repo = repository();
        LegacyQuestionFixture.signed(legacy, repo.readExcel());
        byte[] existing = Files.readAllBytes(legacy);
        repo.list();
        Files.delete(repo.workbookPath());
        Files.delete(repo.backupPath());
        Files.delete(directory.resolve("questions.xlsx.auth-key"));
        assertThrows(IOException.class, () -> repository().list());
        assertFalse(Files.exists(repo.workbookPath()));
        assertFalse(Files.exists(repo.backupPath()));
        assertArrayEquals(existing, Files.readAllBytes(legacy));
    }

    private QuestionRepository repository() { return new QuestionRepository(directory.resolve("questions.xlsx")); }

    private static Question bilingual(String id, String prompt) {
        return new Question(id, Difficulty.EASY, "Fixture", prompt, List.of("A", "B", "C", "D"), 2,
                "Explanation", new QuestionTranslation("שאלה אישית", List.of("א", "ב", "ג", "ד"), "הסבר"));
    }
}
