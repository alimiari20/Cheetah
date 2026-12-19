package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Q040 (TQ-3): the explanation named "the first pair", but answers are shuffled before display.
 * A bank saved by the previous version must be replaced by the corrected one only when nobody edited it.
 */
class BundledQuestionUpgradeTest {
    @TempDir Path directory;

    private static List<Question> previousBank() throws IOException {
        // Keep the historical English and Hebrew content independent of later workbook edits.
        var fixture = Path.of("test-junit", "model", "questions-before-q040.tsv");
        try (var reader = Files.newBufferedReader(fixture)) {
            var bank = QuestionRepository.readTsv(reader);
            assertEquals("c02ef7e36f3cdcc1e7db2c4b2cf437dcd52a8f3052c0e82ec6dd0a495293593b",
                    BundledQuestionVersions.fingerprint(bank));
            return bank;
        }
    }

    @Test
    void explanationsDoNotPointAtAShuffledPosition() throws IOException {
        for (Question q : QuestionRepository.readBundledWorkbook()) {
            assertFalse(q.explanation().matches("(?is).*\\b(first|second|third|fourth|last)\\s+(pair|option|answer|choice)\\b.*"),
                    q.id() + ": " + q.explanation());
        }
        assertTrue(BundledQuestionTranslationsTest.questions().allMatch(q -> BundledQuestionTranslations.find(q).isPresent()),
                "every bundled question still finds its Hebrew translation");
    }

    @Test
    void anUnchangedBankFromThePreviousVersionIsUpdated() throws IOException {
        var repository = new QuestionRepository(directory.resolve("questions.xlsx"));
        repository.saveAll(previousBank());
        assertTrue(BundledQuestionVersions.isOlderVersion(previousBank()));
        assertFalse(BundledQuestionVersions.isOlderVersion(QuestionRepository.readBundledWorkbook()));
        var played = repository.loadForPlay().questions();
        assertEquals(QuestionRepository.readBundledWorkbook(), played);
        var q040 = played.stream().filter(q -> q.id().equals("Q040")).findFirst().orElseThrow();
        assertTrue(q040.explanation().startsWith("The pair (Yes, No) and (No, Yes)"), q040.explanation());
        assertTrue(q040.hebrew().explanation().startsWith("הזוג (כן, לא) ו־(לא, כן)"), q040.hebrew().explanation());
    }

    @Test
    void anEditedBankFromThePreviousVersionIsKept() throws IOException {
        var edited = new ArrayList<>(previousBank());
        var first = edited.get(0);
        edited.set(0, new Question(first.id(), first.difficulty(), first.category(), first.text() + " (edited)",
                first.choices(), first.correctIndex(), first.explanation(), first.hebrew()));
        var repository = new QuestionRepository(directory.resolve("questions.xlsx"));
        repository.saveAll(edited);
        assertEquals(edited, repository.loadForPlay().questions());
    }
}
