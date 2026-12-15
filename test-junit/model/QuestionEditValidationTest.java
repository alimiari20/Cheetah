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
}
