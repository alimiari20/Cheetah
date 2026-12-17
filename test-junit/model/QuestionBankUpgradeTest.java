package model;

import database.DatabaseManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Raghad Tarabeh / Iteration 3: a computer that played an older version gets the new questions. */
class QuestionBankUpgradeTest {
    /** The bank that the Iteration 2 game saved on the first start, with 36 questions. */
    private static final Path ITERATION_2 = Path.of("test-junit", "model", "questions-iteration2.tsv");

    @TempDir Path directory;
    private QuestionRepository repository;
    private List<Question> oldBank;
    private List<Question> newBank;

    @BeforeEach
    void setUp() throws IOException {
        repository = new QuestionRepository(directory.resolve("questions.xlsx"));
        newBank = repository.readExcel();
        try (var reader = Files.newBufferedReader(ITERATION_2, StandardCharsets.UTF_8)) {
            oldBank = QuestionRepository.readTsv(reader);
        }
    }

    // UT-RT-150
    @Test
    void anUnchangedOldBankIsReplacedByTheNewQuestions() throws IOException {
        repository.saveAll(oldBank);
        assertEquals(newBank, repository.loadForPlay().questions());
    }

    // UT-RT-151
    @Test
    void theNewQuestionsAreStillThereAfterARestart() throws IOException {
        repository.saveAll(oldBank);
        repository.loadForPlay();
        assertEquals(newBank, new QuestionRepository(repository.workbookPath()).list());
        assertArrayEquals(Files.readAllBytes(repository.workbookPath()), Files.readAllBytes(repository.backupPath()));
    }

    // UT-RT-152
    @Test
    void theDatabaseAlsoGetsTheNewQuestions() throws IOException {
        repository.saveAll(oldBank);
        DatabaseManager.start(directory);
        repository.loadForPlay();
        assertEquals(newBank, DatabaseManager.forFile(repository.workbookPath()).questions());
    }

    // UT-RT-153
    @Test
    void anOldBankWithoutHebrewIsAlsoReplaced() throws IOException {
        repository.saveAll(oldBank.stream().map(Question::primaryOnly).toList());
        assertEquals(newBank, repository.loadForPlay().questions());
    }

    // UT-RT-154
    @Test
    void anOldBankWithAnEditedQuestionIsKept() throws IOException {
        var edited = new ArrayList<>(oldBank);
        Question first = edited.get(0);
        edited.set(0, new Question(first.id(), first.difficulty(), first.category(), first.text(),
                first.choices(), first.correctIndex(), "Changed by the administrator.", first.hebrew()));
        repository.saveAll(edited);
        assertEquals(edited, repository.loadForPlay().questions());
    }

    // UT-RT-155
    @Test
    void anOldBankWithOnlyAHebrewChangeIsKept() throws IOException {
        var edited = new ArrayList<>(oldBank);
        QuestionTranslation hebrew = edited.get(0).hebrew();
        edited.set(0, edited.get(0).withHebrew(
                new QuestionTranslation(hebrew.prompt(), hebrew.choices(), "הסבר חדש")));
        repository.saveAll(edited);
        assertEquals(edited, repository.loadForPlay().questions());
    }

    // UT-RT-156
    @Test
    void anOldBankWithADeletedQuestionIsKept() throws IOException {
        var shorter = new ArrayList<>(oldBank);
        shorter.remove(shorter.size() - 1);
        repository.saveAll(shorter);
        assertEquals(shorter, repository.loadForPlay().questions());
    }

    // UT-RT-157
    @Test
    void replacingTheOldBankIsNotShownAsARecovery() throws IOException {
        repository.saveAll(oldBank);
        assertFalse(repository.loadForPlay().recovered());
    }
}
