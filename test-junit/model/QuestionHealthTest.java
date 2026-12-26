package model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import model.QuestionHealth.Kind;
import model.QuestionHealth.Topic;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The check of the whole question bank: topics, gaps, questions to fix and the score. */
class QuestionHealthTest {
    private static final QuestionTranslation HEBREW =
            new QuestionTranslation("שאלה", List.of("אחת", "שתיים", "שלוש", "ארבע"), "הסבר");
    private static final List<String> SHORT = List.of("one", "two", "three", "four");
    private int next;

    // QH-01
    @ParameterizedTest
    @CsvSource({"Architecture,ARCHITECTURE", "Architecture – external,ARCHITECTURE", "Design patterns,ARCHITECTURE",
            "UML,ARCHITECTURE", "Life cycle,METHODS", "Process models,METHODS", "Scrum,METHODS",
            "Software process,METHODS", "Quality assurance,TESTING", "Software Testing and Persistence,TESTING",
            "' testing ',TESTING", "Requirements,REQUIREMENTS", "Reviews,REVIEWS", "Maintenance,MAINTENANCE"})
    void aCategoryBelongsToOneCourseTopic(String category, Topic topic) {
        assertEquals(topic, Topic.of(category).orElseThrow());
    }

    // QH-02
    @ParameterizedTest
    @CsvSource({"Software Engineering", "Engineering judgment", "Latest news", "''"})
    void anotherCategoryHasNoTopic(String category) {
        assertTrue(Topic.of(category).isEmpty());
    }

    // QH-03
    @Test
    void theNameOfEveryTopicLeadsBackToIt() {
        for (Topic topic : Topic.values()) assertEquals(topic, Topic.of(topic.label()).orElseThrow());
    }

    // QH-04
    @Test
    void aFullBankHasNoProblemsAndTheFullScore() {
        var health = QuestionHealth.of(fullBank());
        assertEquals(100, health.score());
        assertTrue(health.problems().isEmpty());
    }

    // QH-05
    @Test
    void anEmptyBankScoresZeroAndMissesEveryCell() {
        var health = QuestionHealth.of(List.of());
        assertEquals(0, health.score());
        assertEquals(18, health.problems().size());
        assertTrue(health.problems().stream().allMatch(problem -> problem.kind() == Kind.MISSING));
    }

    // QH-06
    @Test
    void removingQuestionsLowersTheScoreAndNamesTheCell() {
        var bank = fullBank();
        bank.removeIf(question -> question.category().equals("Testing") && question.difficulty() == Difficulty.HARD);
        var health = QuestionHealth.of(bank);
        assertTrue(health.score() < 100);
        var only = health.problems().get(0);
        assertEquals(1, health.problems().size());
        assertEquals(Kind.MISSING, only.kind());
        assertEquals(Topic.TESTING, only.topic());
        assertEquals(Difficulty.HARD, only.difficulty());
        bank.add(question("Testing", Difficulty.HARD, SHORT, HEBREW));
        assertEquals(Kind.SINGLE, QuestionHealth.of(bank).problems().get(0).kind());
        assertTrue(QuestionHealth.of(bank).score() > health.score());
    }

    // QH-07
    @Test
    void aMuchLongerCorrectAnswerIsReportedInEitherLanguage() {
        var longFirst = List.of("a correct answer with many more words", "short one", "short two", "short three");
        var longHebrew = new QuestionTranslation("שאלה",
                List.of("תשובה נכונה שיש בה הרבה יותר מילים", "אחת", "שתיים", "שלוש"), "הסבר");
        for (Question giveaway : List.of(question("Testing", Difficulty.EASY, longFirst, HEBREW),
                question("Testing", Difficulty.EASY, SHORT, longHebrew))) {
            var bank = fullBank();
            bank.add(giveaway);
            var problems = QuestionHealth.of(bank).problems();
            assertEquals(1, problems.size());
            assertEquals(Kind.GIVEAWAY, problems.get(0).kind());
            assertEquals(giveaway, problems.get(0).question());
        }
    }

    // QH-08
    @Test
    void aLittleLongerAnswerOrALongWrongOneIsFine() {
        var bank = fullBank();
        bank.add(question("Testing", Difficulty.EASY, List.of("seventeen", "ten", "six", "two"), HEBREW));
        bank.add(question("Testing", Difficulty.EASY,
                List.of("short", "a wrong answer with many more words", "two", "three"), HEBREW));
        assertTrue(QuestionHealth.of(bank).problems().isEmpty());
    }

    // QH-09
    @Test
    void aMissingTranslationAndAnUnknownCategoryAreReported() {
        var bank = fullBank();
        bank.add(question("Engineering judgment", Difficulty.HARD, SHORT, null));
        var health = QuestionHealth.of(bank);
        assertEquals(List.of(Kind.UNKNOWN_TOPIC, Kind.NO_HEBREW),
                health.problems().stream().map(QuestionHealth.Problem::kind).toList());
        assertEquals(1, health.questionsToFix(), "one question with two problems counts once");
    }

    // QH-10
    @Test
    void theMapListsTheQuestionsOfOneCell() {
        var health = QuestionHealth.of(fullBank());
        var cell = health.questions(Topic.REVIEWS, Difficulty.MEDIUM);
        assertEquals(2, cell.size());
        assertTrue(cell.stream().allMatch(question -> question.difficulty() == Difficulty.MEDIUM));
    }

    // QH-11
    @Test
    void theBankOfTheGameIsMeasured() {
        var health = QuestionHealth.of(new QuestionBank(new Random(1)).all());
        int listed = 0;
        for (Topic topic : Topic.values())
            for (Difficulty level : Difficulty.questionLevels()) listed += health.questions(topic, level).size();
        long unknown = health.problems().stream().filter(problem -> problem.kind() == Kind.UNKNOWN_TOPIC).count();
        assertEquals(health.total(), listed + unknown, "every question is on the map or reported");
        assertTrue(health.score() > 0 && health.score() <= 100);
        assertTrue(health.problems().stream().noneMatch(problem -> problem.kind() == Kind.NO_HEBREW));
    }

    /** Two good questions for every topic and level. */
    private List<Question> fullBank() {
        var bank = new ArrayList<Question>();
        for (Topic topic : Topic.values())
            for (Difficulty level : Difficulty.questionLevels())
                for (int i = 0; i < 2; i++) bank.add(question(topic.label(), level, SHORT, HEBREW));
        return bank;
    }

    private Question question(String category, Difficulty level, List<String> answers, QuestionTranslation hebrew) {
        return new Question("t" + next++, level, category, "Question?", answers, 0, "Because.", hebrew);
    }
}
