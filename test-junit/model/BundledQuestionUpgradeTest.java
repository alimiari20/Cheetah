package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Q040 (TQ-3): the explanation named "the first pair", but answers are shuffled before display.
 * A bank saved by the previous version must be replaced by the corrected one only when nobody edited it.
 */
class BundledQuestionUpgradeTest {
    static final String OLD_ENGLISH = "The first pair makes each decision true once and false once. "
            + "Covering both branches of each decision does not require all four input combinations.";
    static final String OLD_HEBREW = "בזוג הראשון כל תנאי מתקיים פעם אחת ואינו מתקיים פעם אחת. "
            + "כיסוי שני הענפים של כל החלטה אינו מחייב בדיקה של כל ארבעת צירופי הקלט.";

    @TempDir Path directory;

    /** The 40-question bank exactly as the previous version (e5dbafd) saved it on first start. */
    static List<Question> previousBank() throws IOException {
        var bank = new ArrayList<Question>();
        for (Question q : QuestionRepository.readBundledWorkbook()) {
            if (q.id().equals("Q040")) {
                var he = q.hebrew();
                q = new Question(q.id(), q.difficulty(), q.category(), q.text(), q.choices(), q.correctIndex(),
                        OLD_ENGLISH, new QuestionTranslation(he.prompt(), he.choices(), OLD_HEBREW));
            }
            bank.add(q);
        }
        return bank;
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
        assertTrue(q040.hebrew().explanation().startsWith("בזוג (כן, לא) וגם (לא, כן)"), q040.hebrew().explanation());
    }

    @Test
    void anEditedBankFromThePreviousVersionIsKept() throws IOException {
        var edited = previousBank();
        var first = edited.get(0);
        edited.set(0, new Question(first.id(), first.difficulty(), first.category(), first.text() + " (edited)",
                first.choices(), first.correctIndex(), first.explanation(), first.hebrew()));
        var repository = new QuestionRepository(directory.resolve("questions.xlsx"));
        repository.saveAll(edited);
        assertEquals(edited, repository.loadForPlay().questions());
    }
}
