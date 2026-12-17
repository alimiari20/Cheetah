package model;

import database.DatabaseManager;
import database.QuestionStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class QuestionAnswerVisibilityTest {
    @TempDir Path directory;

    private static Question changed(Question q, String answer, boolean translated, boolean correct) {
        var choices = new ArrayList<>(q.answers(translated));
        choices.set((q.correctIndex() + (correct ? 0 : 1)) % 4, answer);
        if (translated) return q.withHebrew(new QuestionTranslation(q.prompt(true), choices, q.rationale(true)));
        return new Question(q.id(), q.difficulty(), q.category(), q.text(), choices,
                q.correctIndex(), q.explanation(), q.hebrew());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t\n", "\u00a0", "\u200b", "\u202f", "\ufeff", "\u2060",
            "\u200f\u200d", "\u05b0\ufe0f", "\u2800", "\u3164", " \u00a0\t\u200b\n\u202e"})
    void rejectsBlankChoicesInEitherLanguageAndPosition(String answer) throws Exception {
        var rows = new ArrayList<>(QuestionRepository.readBundledWorkbook());
        var original = rows.get(0);
        for (boolean translated : List.of(false, true)) {
            for (boolean correct : List.of(false, true)) {
                assertThrows(IllegalArgumentException.class, () -> {
                    rows.set(0, changed(original, answer, translated, correct));
                    QuestionRepository.validate(rows);
                });
            }
        }
    }

    @Test
    void rejectedWritesLeaveBothCopiesAndSqliteUnchanged() throws Exception {
        DatabaseManager.start(directory);
        var repo = new QuestionRepository(directory.resolve("questions.xlsx"));
        var rows = repo.list();
        var db = DatabaseManager.forFile(repo.workbookPath());
        var before = QuestionStore.load(db);
        byte[] primary = Files.readAllBytes(repo.workbookPath());
        byte[] backup = Files.readAllBytes(repo.backupPath());
        var edited = new ArrayList<>(rows);
        edited.set(0, changed(rows.get(0), "\u00a0", false, false));
        assertThrows(IllegalArgumentException.class, () -> repo.saveAll(edited));
        edited.set(0, changed(rows.get(0), "\u200b", true, true));
        assertThrows(IllegalArgumentException.class, () -> repo.saveIfUnchanged(rows, edited));
        var after = QuestionStore.load(db);
        assertEquals(rows, after.questions());
        assertArrayEquals(before.sealed(), after.sealed());
        assertArrayEquals(primary, Files.readAllBytes(repo.workbookPath()));
        assertArrayEquals(backup, Files.readAllBytes(repo.backupPath()));
        assertEquals(rows, repo.list());
    }

    @Test
    void preservesMixedTextExactlyAfterRestart() throws Exception {
        DatabaseManager.start(directory);
        var repo = new QuestionRepository(directory.resolve("questions.xlsx"));
        var rows = new ArrayList<>(repo.list());
        rows.set(0, changed(changed(rows.get(0), "A\u00a0B\u200b!", false, true),
                "\u200fשָׁלוֹם\u200d?", true, true));
        rows.set(1, changed(rows.get(1), "✓", false, false));
        repo.saveAll(rows);
        DatabaseManager.start(directory);
        assertEquals(rows, new QuestionRepository(repo.workbookPath()).list());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\u00a0", "\u200b", "\u2800", "\u200f\u200d"})
    void rejectsInvisibleTextInEveryOtherField(String hidden) throws Exception {
        var rows = new ArrayList<>(QuestionRepository.readBundledWorkbook());
        var q = rows.get(0);
        var he = q.hebrew();
        var invalid = java.util.Map.of(
                "category", new Question(q.id(), q.difficulty(), hidden, q.text(), q.choices(),
                        q.correctIndex(), q.explanation(), he),
                "prompt", new Question(q.id(), q.difficulty(), q.category(), hidden, q.choices(),
                        q.correctIndex(), q.explanation(), he),
                "explanation", new Question(q.id(), q.difficulty(), q.category(), q.text(), q.choices(),
                        q.correctIndex(), hidden, he),
                "Hebrew prompt", q.withHebrew(new QuestionTranslation(hidden, he.choices(), he.explanation())),
                "Hebrew explanation", q.withHebrew(new QuestionTranslation(he.prompt(), he.choices(), hidden)));
        assertAll(invalid.entrySet().stream().map(field -> () -> {
            var edited = new ArrayList<>(rows);
            edited.set(0, field.getValue());
            assertThrows(IllegalArgumentException.class, () -> QuestionRepository.validate(edited), field.getKey());
        }));
    }

    @ParameterizedTest
    @ValueSource(strings = {"M VC\u200b", "\u200fm vc", "M\u00a0VC", "M V\u2060C"})
    void rejectsAnswersThatLookTheSame(String lookalike) throws Exception {
        var rows = new ArrayList<>(QuestionRepository.readBundledWorkbook());
        var q = rows.get(0);
        for (boolean translated : List.of(false, true)) {
            var edited = new ArrayList<>(rows);
            edited.set(0, changed(changed(q, "M VC", translated, true), lookalike, translated, false));
            assertThrows(IllegalArgumentException.class, () -> QuestionRepository.validate(edited));
        }
    }
}
