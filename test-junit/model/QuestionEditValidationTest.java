package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class QuestionEditValidationTest {
    @TempDir Path directory;

    private static final List<String> OPTIONS = List.of("Unit", "System", "Acceptance", "Integration");

    private static Stream<Question> invalidEdits() {
        return Stream.of(
                edit(null, "Testing", "Which level?", OPTIONS, "Reason"),
                edit(Difficulty.EASY, "  ", "Which level?", OPTIONS, "Reason"),
                edit(Difficulty.EASY, "Testing", "\t", OPTIONS, "Reason"),
                edit(Difficulty.EASY, "Testing", "Which level?", OPTIONS, "\n"),
                edit(Difficulty.EASY, "Testing", "Which level?", List.of("A", "B", " ", "D"), "Reason"),
                edit(Difficulty.EASY, "Testing", "Which level?", List.of("A", "B", "C"), "Reason"),
                edit(Difficulty.EASY, "Testing", "Which level?", List.of("A", "B", "C", "D", "E"), "Reason"));
    }

    private static Question edit(Difficulty level, String category, String prompt,
                                 List<String> choices, String explanation) {
        return new Question("target", level, category, prompt, choices, 0, explanation);
    }

    @ParameterizedTest
    @MethodSource("invalidEdits")
    void invalidEditPreservesBothAuthenticatedCopies(Question invalid) throws IOException {
        var repo = new QuestionRepository(directory.resolve("questions.xlsx"));
        var baseline = new ArrayList<>(repo.list());
        baseline.set(0, edit(baseline.get(0).difficulty(), "Testing", "Which test isolates one method?",
                OPTIONS, "A unit test can isolate one method."));
        repo.saveAll(baseline);
        byte[] primary = Files.readAllBytes(repo.workbookPath());
        byte[] backup = Files.readAllBytes(repo.backupPath());
        var proposed = new ArrayList<>(baseline);
        proposed.set(0, invalid);

        assertThrows(IllegalArgumentException.class, () -> repo.saveIfUnchanged(baseline, proposed));

        assertArrayEquals(primary, Files.readAllBytes(repo.workbookPath()));
        assertArrayEquals(backup, Files.readAllBytes(repo.backupPath()));
        assertEquals(baseline, new QuestionRepository(repo.workbookPath()).list());
    }

    @Test
    void editingAtThirtyPersistsAllChangedFieldsAndKeepsOtherRows() throws IOException {
        var repo = new QuestionRepository(directory.resolve("questions.xlsx"));
        var baseline = minimumBank();
        repo.saveAll(baseline);
        var proposed = new ArrayList<>(baseline);
        var old = baseline.get(0);
        proposed.set(0, new Question(old.id(), Difficulty.MEDIUM, "Boundary analysis",
                "Which value is just outside the valid range 1 to 10?", List.of("1", "5", "10", "11"),
                3, "11 exceeds the upper bound by one."));

        assertTrue(repo.saveIfUnchanged(baseline, proposed));

        var reopened = new QuestionRepository(repo.workbookPath()).loadForPlay();
        assertFalse(reopened.recovered());
        assertEquals(proposed, reopened.questions());
        assertArrayEquals(Files.readAllBytes(repo.workbookPath()), Files.readAllBytes(repo.backupPath()));
    }

    @Test
    void movingTheOnlyHardQuestionToEasyCannotEmptyTheHardPool() throws IOException {
        var repo = new QuestionRepository(directory.resolve("questions.xlsx"));
        var baseline = minimumBank();
        repo.saveAll(baseline);
        var proposed = new ArrayList<>(baseline);
        var hard = baseline.get(29);
        proposed.set(29, new Question(hard.id(), Difficulty.EASY, hard.category(), hard.text(),
                hard.choices(), hard.correctIndex(), hard.explanation()));

        assertThrows(IllegalArgumentException.class, () -> repo.saveIfUnchanged(baseline, proposed));

        assertEquals(baseline, new QuestionRepository(repo.workbookPath()).list());
    }

    private static List<Question> minimumBank() {
        var bank = new ArrayList<Question>();
        for (int i = 0; i < 30; i++) {
            var level = i == 29 ? Difficulty.HARD : i < 15 ? Difficulty.EASY : Difficulty.MEDIUM;
            bank.add(new Question("q" + i, level, "Testing", "Which test isolates method " + i + "?",
                    OPTIONS, 0, "Unit tests isolate methods."));
        }
        return bank;
    }
}
