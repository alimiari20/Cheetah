package model;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import model.QuestionGenerator.Suggestion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Study material and the questions made from it. */
class QuestionGeneratorTest {
    private static final QuestionGenerator.Similarity DIFFERENT = (a, b) -> a.equals(b) ? 1 : .2;
    private static final QuestionGenerator.Similarity NO_AI = (a, b) -> { throw new IOException("no model"); };
    private static final String FOUR = """
            Alpha | Red paint on wood | Testing
            Bravo | Green grass near water | Testing
            Charlie | Yellow light above town | Testing
            Delta | Cold wind over stone | Testing
            """;
    private final List<Question> bank = new QuestionBank(new Random(1)).all();

    private static List<StudyTerm> terms(String text) { return StudyTerm.read(text).terms(); }

    private static List<StudyTerm> bundled() throws IOException { return terms(StudyTerm.bundled()); }

    private List<Suggestion> make(QuestionGenerator.Similarity ai, List<StudyTerm> terms, int limit) {
        return new QuestionGenerator(ai, new Random(3)).suggest(terms, bank, Set.of(), limit).suggestions();
    }

    // QG-01
    @Test
    void aLineIsReadInOneOrTwoLanguagesAndRemarksAreLeftOut() {
        var read = StudyTerm.read("\uFEFF# remark\r\n\r\nStub |  A   stand-in. | Testing | סטאב | תחליף.\nDriver | Calls it | Testing");
        assertEquals(List.of(new StudyTerm("Stub", "A stand-in", "Testing", "סטאב", "תחליף"),
                new StudyTerm("Driver", "Calls it", "Testing", "", "")), read.terms());
        assertTrue(read.rejected().isEmpty());
    }

    // QG-02
    @ParameterizedTest
    @CsvSource({"Stub, Write: term | meaning | topic", "Stub | A stand-in, Write: term | meaning | topic",
            "Stub | A stand-in | Testing | סטאב, Write: term | meaning | topic", "Stub | | Testing, A part of the line is empty",
            "Stub | A stand-in | Cooking, Not a course topic", "First | Another | Testing, This term appears twice",
            "St\u200Bub | A stand-in | Testing, The line has hidden characters"})
    void aLineThatCannotBeUsedIsReportedWithItsNumberAndReason(String line, String reason) {
        var read = StudyTerm.read("first | The one before | Testing\n" + line);
        assertEquals(1, read.terms().size());
        assertEquals(List.of(new StudyTerm.Rejected(2, reason)), read.rejected());
    }

    // QG-03
    @Test
    void longMaterialIsRefusedOrCut() {
        assertThrows(IllegalArgumentException.class, () -> StudyTerm.read("a".repeat(StudyTerm.LONGEST_TEXT + 1)));
        var lines = new StringBuilder();
        for (int i = 0; i <= StudyTerm.MOST_TERMS; i++) lines.append("Term ").append(i).append(" | Meaning | Testing\n");
        lines.append("Last | ").append("b".repeat(161)).append(" | Testing");
        var read = StudyTerm.read(lines.toString());
        assertEquals(StudyTerm.MOST_TERMS, read.terms().size());
        assertEquals(List.of("Too many terms", "The term or its meaning is too long"),
                read.rejected().stream().map(StudyTerm.Rejected::reason).toList());
    }

    // QG-04
    @Test
    void theMaterialOfTheGameIsCompleteInBothLanguages() throws IOException {
        var read = StudyTerm.read(StudyTerm.bundled());
        assertTrue(read.rejected().isEmpty(), read.rejected().toString());
        assertEquals(20, read.terms().size());
        assertTrue(read.terms().stream().allMatch(StudyTerm::translated));
    }

    // QG-05
    @Test
    void onlyThePairOfTheMaterialIsEverTheRightAnswer() throws IOException {
        var terms = bundled();
        var made = make(DIFFERENT, terms, 200);
        assertTrue(made.size() >= 40, "made " + made.size());
        for (var suggestion : made) {
            var question = suggestion.question();
            var term = suggestion.source();
            var all = new ArrayList<>(bank);
            all.add(question);
            QuestionRepository.validate(all);
            for (int i = 0; i < 4; i++) {
                String answer = question.choices().get(i), hebrew = question.hebrew().choices().get(i);
                boolean right = switch (question.difficulty()) {
                    case EASY -> answer.equals(term.name()) && hebrew.equals(term.hebrewName());
                    case MEDIUM -> answer.equals(term.meaning()) && hebrew.equals(term.hebrewMeaning());
                    case HARD -> terms.stream().anyMatch(one -> answer.equals(one.name() + " – " + one.meaning())
                            || hebrew.equals(one.hebrewName() + " – " + one.hebrewMeaning()));
                };
                assertEquals(i == question.correctIndex(), right, question.toString());
            }
        }
    }

    // QG-06
    @Test
    void aMeaningThatIsTooCloseIsNeverAWrongAnswer() {
        QuestionGenerator.Similarity ai = (a, b) -> Set.of(a, b).equals(Set.of("Red paint on wood", "Cold wind over stone")) ? .9 : .2;
        assertTrue(make(ai, terms(FOUR), 50).stream().noneMatch(one -> Set.of("Alpha", "Delta").contains(one.source().name())));
        var five = make(ai, terms(FOUR + "Echo | Quiet music inside caves | Testing"), 50);
        assertFalse(five.isEmpty());
        for (var one : five) {
            String answers = String.join(" ", one.question().choices());
            if (one.source().name().equals("Alpha")) assertFalse(answers.contains("Delta") || answers.contains("Cold wind"));
        }
    }

    // QG-07
    @Test
    void withoutTheAiWordsAreComparedAndPairsAreLeftOut() throws IOException {
        var result = new QuestionGenerator(NO_AI, new Random(3)).suggest(bundled(), bank, Set.of(), 200);
        assertTrue(result.textOnly());
        assertFalse(result.suggestions().isEmpty());
        assertTrue(result.suggestions().stream().noneMatch(one -> one.question().difficulty() == Difficulty.HARD));
        assertFalse(new QuestionGenerator(DIFFERENT, new Random(3)).suggest(bundled(), bank, Set.of(), 5).textOnly());
    }

    // QG-08
    @Test
    void threeTermsAreNotEnoughForAQuestion() {
        assertTrue(make(DIFFERENT, terms(FOUR).subList(0, 3), 10).isEmpty());
        assertTrue(make(DIFFERENT, List.of(), 10).isEmpty());
        assertFalse(make(DIFFERENT, terms(FOUR), 10).isEmpty());
    }

    // QG-09
    @Test
    void theNextRoundGivesOtherQuestions() throws IOException {
        var generator = new QuestionGenerator(DIFFERENT, new Random(3));
        var seen = new HashSet<String>();
        for (int round = 0; round < 3; round++) {
            var made = generator.suggest(bundled(), bank, seen, 10).suggestions();
            assertEquals(10, made.size());
            for (var one : made) assertTrue(seen.add(one.question().text()));
        }
    }

    // QG-10
    @Test
    void theFirstQuestionsComeFromDifferentTerms() throws IOException {
        var made = make(DIFFERENT, bundled(), 20);
        assertEquals(20, made.stream().map(Suggestion::source).distinct().count());
    }

    // QG-11
    @Test
    void aTermThatTheBankAlreadyAsksForIsNotAskedForAgain() throws IOException {
        // Q030 of the bank: which testing checks that old behavior still works? Regression testing.
        assertTrue(make(DIFFERENT, bundled(), 200).stream().noneMatch(one -> one.source().name().equals("Regression testing")
                && one.question().difficulty() == Difficulty.EASY));
    }

    // QG-12
    @Test
    void aWordThatGivesTheAnswerAwayIsNotUsed() {
        var made = make(DIFFERENT, terms(FOUR + "Paint testing | Paint gets checked twice daily | Testing"), 50);
        assertTrue(made.stream().noneMatch(one -> one.source().name().equals("Paint testing")
                && one.question().difficulty() != Difficulty.MEDIUM));
        // The same in Hebrew only: בדיקה in the meaning, בדיקות in the term.
        String hebrew = """
                Alpha | Red paint on wood | Testing | אלפא | צבע אדום ישן
                Bravo | Green grass near water | Testing | בראבו | דשא ירוק רטוב
                Charlie | Yellow light above town | Testing | צארלי | אור צהוב חזק
                Delta | Cold wind over stone | Testing | פיתוח בדיקות | כתיבת בדיקה קטנה
                """;
        assertTrue(make(DIFFERENT, terms(hebrew), 50).stream().noneMatch(one -> one.source().name().equals("Delta")));
    }

    // QG-13
    @Test
    void theRightAnswerDoesNotStandOutByItsLength() throws IOException {
        var made = make(DIFFERENT, bundled(), 200).stream().map(Suggestion::question).toList();
        assertTrue(QuestionHealth.of(made).problems().stream().noneMatch(problem -> problem.kind() == QuestionHealth.Kind.GIVEAWAY));
    }

    // QG-14
    @Test
    void englishMaterialGivesAnEnglishQuestion() {
        assertTrue(make(DIFFERENT, terms(FOUR), 50).stream().allMatch(one -> one.question().hebrew() == null));
    }

    // QG-15
    @Test
    void onlyAShortTextFileCanBeOpened(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("terms.txt");
        Files.writeString(file, "Stub | תחליף");
        assertEquals("Stub | תחליף", StudyTerm.open(file));
        Files.write(file, new byte[] {'P', 'K', 3, 4, (byte) 0xff, (byte) 0xfe});
        assertEquals("This is not a text file (UTF-8).", assertThrows(IOException.class, () -> StudyTerm.open(file)).getMessage());
        Files.write(file, new byte[] {'a', 0, 'b'});
        assertThrows(IOException.class, () -> StudyTerm.open(file));
        for (int size : new int[] {StudyTerm.LONGEST_TEXT + 1, StudyTerm.LONGEST_TEXT * 4 + 9}) {
            Files.write(file, "a".repeat(size).getBytes(StandardCharsets.UTF_8));
            assertTrue(assertThrows(IOException.class, () -> StudyTerm.open(file)).getMessage().contains("too long"));
        }
        assertThrows(IOException.class, () -> StudyTerm.open(folder));
    }
}
