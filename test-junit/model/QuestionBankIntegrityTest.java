package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class QuestionBankIntegrityTest {
    @TempDir Path directory;

    @Test
    void defaultBankMatchesWorkbookAndPreservesLegacyFixture() throws IOException {
        var repository = new QuestionRepository(directory.resolve("questions.tsv"));
        var tsv = LegacyQuestionFixture.read();
        var workbook = repository.readExcel();
        assertEquals(32, tsv.size());
        assertEquals(40, workbook.size());
        var bank = new QuestionBank(new Random(1));
        assertEquals(workbook.size(), bank.total());
        assertEquals(new java.util.HashSet<>(workbook), new java.util.HashSet<>(bank.all()));
        assertEquals(workbook, repository.loadForPlay().questions());
        for (Difficulty level : Difficulty.questionLevels()) {
            assertTrue(tsv.stream().anyMatch(q -> q.difficulty() == level));
            assertTrue(workbook.stream().anyMatch(q -> q.difficulty() == level));
        }
    }

    @Test
    void minimumAndDifficultyCoverageAreBothRequiredAtTheTsvBoundary() throws IOException {
        var repository = new QuestionRepository(directory.resolve("questions.tsv"));
        var questions = repository.readExcel();
        var rows = LegacyQuestionFixture.rows(questions);
        var balanced = new ArrayList<String>();
        for (String level : List.of("easy", "medium", "hard")) {
            rows.stream().filter(row -> row.split("\t")[2].equals(level)).limit(10).forEach(balanced::add);
        }
        assertEquals(30, parse(balanced).size());
        assertTrue(assertThrows(IOException.class, () -> parse(balanced.subList(0, 29)))
                .getMessage().contains("30 questions"));

        var missingHard = new ArrayList<String>();
        for (int i = 0; i < balanced.size(); i++) {
            String[] fields = balanced.get(i).split("\t", -1);
            if (fields[2].equals("hard")) fields[2] = "easy";
            missingHard.add(String.join("\t", fields));
        }
        assertTrue(assertThrows(IOException.class, () -> parse(missingHard)).getMessage().contains("HARD"));
    }

    @Test
    void rejectsDuplicateIdsBlankFieldsBadEncodingAndRecordDelimiters() throws IOException {
        Path file = directory.resolve("questions.tsv");
        var repository = new QuestionRepository(file);
        var questions = repository.readExcel();
        repository.saveAll(questions);
        var rows = new ArrayList<>(LegacyQuestionFixture.rows(questions));
        String original = rows.get(0);
        rows.set(0, rows.get(1));
        assertThrows(IOException.class, () -> parse(rows));

        for (String invalidPrompt : List.of("", "?", "/w==")) {
            var fields = original.split("\t", -1);
            fields[5] = invalidPrompt;
            rows.set(0, String.join("\t", fields));
            assertThrows(IOException.class, () -> parse(rows));
        }

        var badId = new ArrayList<>(questions);
        var q = badId.get(0);
        badId.set(0, new Question("split\nrecord", q.difficulty(), q.category(), q.text(),
                q.choices(), q.correctIndex(), q.explanation()));
        byte[] saved = Files.readAllBytes(repository.workbookPath());
        assertThrows(IllegalArgumentException.class, () -> repository.saveAll(badId));
        assertArrayEquals(saved, Files.readAllBytes(repository.workbookPath()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Alpha", " Alpha ", "aLPHa", "\t ALPHA \t"})
    void rejectsDuplicateAnswersOnSaveAndLoad(String duplicate) throws IOException {
        Path file = directory.resolve("questions.tsv");
        var repository = new QuestionRepository(file);
        var questions = new ArrayList<>(repository.readExcel());
        var question = questions.get(0);
        var distinct = new Question(question.id(), question.difficulty(), question.category(),
                question.text(), List.of("Alpha", "Beta", "Gamma", "Delta"), 0, question.explanation());
        questions.set(0, distinct);
        repository.saveAll(questions);
        assertEquals(questions, repository.list());
        byte[] saved = Files.readAllBytes(repository.workbookPath());

        var invalid = new Question(question.id(), question.difficulty(), question.category(),
                question.text(), List.of("Alpha", duplicate, "Gamma", "Delta"), 0, question.explanation());
        questions.set(0, invalid);
        assertTrue(assertThrows(IllegalArgumentException.class, () -> repository.saveAll(questions))
                .getMessage().contains("four distinct answers"));
        assertArrayEquals(saved, Files.readAllBytes(repository.workbookPath()));
        Path newFile = directory.resolve("new.tsv");
        assertThrows(IllegalArgumentException.class, () -> new QuestionRepository(newFile).saveAll(questions));
        assertFalse(Files.exists(newFile));

        var rows = new ArrayList<>(LegacyQuestionFixture.rows(List.of(distinct)));
        rows.addAll(LegacyQuestionFixture.rows(questions.subList(1, questions.size())));
        var fields = rows.get(0).split("\t", -1);
        fields[8] = java.util.Base64.getEncoder().encodeToString(duplicate.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        rows.set(0, String.join("\t", fields));
        Files.write(newFile, rows);
        var legacy = new QuestionRepository(newFile);
        assertTrue(assertThrows(IOException.class, legacy::list).getMessage().contains("four distinct answers"));
        assertThrows(IOException.class, legacy::loadForPlay);
    }

    @Test
    void reportsDeletionOfAPreviouslyAuthenticatedBankAndCanSaveAgain() throws IOException {
        Path file = directory.resolve("questions.tsv");
        var repository = new QuestionRepository(file);
        var questions = repository.readExcel();
        repository.saveAll(questions);
        Files.delete(repository.workbookPath());
        var fallback = repository.loadForPlay();
        assertTrue(fallback.recovered());
        assertEquals(questions, fallback.questions());
        assertTrue(Files.exists(repository.workbookPath()));
        repository.saveAll(questions);
        assertFalse(repository.loadForPlay().recovered());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n"})
    void legacyFilesRemainReadableAndLegitimateEditsRefreshTheChecksum(String lineEnding) throws IOException {
        Path file = directory.resolve("questions.tsv");
        var repository = new QuestionRepository(file);
        var questions = repository.readExcel();
        String legacy = String.join(lineEnding, LegacyQuestionFixture.rows(questions)) + lineEnding;
        Files.writeString(file, legacy);
        assertEquals(questions, repository.list());
        assertFalse(repository.loadForPlay().recovered());

        var edited = new ArrayList<>(questions);
        var q = edited.get(0);
        edited.set(0, new Question(q.id(), q.difficulty(), q.category(), q.text(), q.choices(),
                (q.correctIndex() + 1) % 4, q.explanation()));
        repository.saveAll(edited);
        assertEquals(legacy, Files.readString(file));
        assertArrayEquals(Files.readAllBytes(repository.backupPath()), Files.readAllBytes(repository.workbookPath()));
        assertEquals(edited, new QuestionRepository(file).list());
        repository.saveAll(questions);
        assertEquals(questions, new QuestionRepository(file).list());
    }

    @Test
    void detectsAValidExternalAnswerEditAndLeavesTheChangedFileIntact() throws IOException {
        Path file = directory.resolve("questions.tsv");
        var repository = new QuestionRepository(file);
        var questions = repository.readExcel();
        LegacyQuestionFixture.signed(file, questions);
        var content = new ArrayList<>(Files.readAllLines(file));
        int row = 2;
        var fields = content.get(row).split("\t", -1);
        fields[3] = Integer.toString((Integer.parseInt(fields[3]) + 1) % 4);
        content.set(row, String.join("\t", fields));
        Files.writeString(file, String.join("\n", content) + "\n");

        var reopened = new QuestionRepository(file);
        String changed = Files.readString(file);
        assertTrue(assertThrows(IOException.class, reopened::list).getMessage().contains("checksum"));
        assertThrows(IOException.class, reopened::loadForPlay);
        assertThrows(IOException.class, () -> reopened.saveAll(questions));
        assertEquals(changed, Files.readString(file));
    }

    @Test
    void aCorruptPrimaryUsesAuthenticatedBackupAndPreservesTheDamagedCopy() throws IOException {
        Path file = directory.resolve("questions.xlsx");
        var repository = new QuestionRepository(file);
        var pristine = repository.loadForPlay();
        assertFalse(pristine.recovered());
        assertEquals(repository.readExcel(), pristine.questions());
        assertTrue(Files.exists(file));

        byte[] broken = {(byte) 0xc3, 0x28};
        Files.write(file, broken);
        var backup = repository.loadForPlay();
        assertTrue(backup.recovered());
        assertEquals(pristine.questions(), backup.questions());
        try (var files = Files.newDirectoryStream(directory, "questions-corrupt-*.xlsx")) {
            assertArrayEquals(broken, Files.readAllBytes(files.iterator().next()));
        }
        Files.write(file, broken);
        Files.write(repository.backupPath(), broken);
        assertThrows(IOException.class, repository::list);
        assertThrows(IOException.class, () -> repository.saveAll(backup.questions()));
        assertArrayEquals(broken, Files.readAllBytes(file));
        assertArrayEquals(broken, Files.readAllBytes(repository.backupPath()));
    }

    private static List<Question> parse(List<String> rows) throws IOException {
        try (var reader = new BufferedReader(new StringReader(String.join("\n", rows)))) {
            return QuestionRepository.readTsv(reader);
        }
    }
}
