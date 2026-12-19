package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class BundledQuestionTranslationsTest {
    static Stream<Question> questions() throws IOException {
        return Stream.concat(QuestionRepository.readBundledWorkbook().stream(),
                LegacyQuestionFixture.read().stream());
    }

    @Test
    void auditsEveryQuestionFromBothOriginalSources() throws IOException {
        assertEquals(40, QuestionRepository.readBundledWorkbook().size());
        assertEquals(32, LegacyQuestionFixture.read().size());
        assertEquals(72, questions().map(Question::id).distinct().count());
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("questions")
    void hebrewChoicesFollowEveryDisplayPermutation(Question english) {
        var hebrew = BundledQuestionTranslations.find(english).orElseThrow(
                () -> new AssertionError("Missing or stale translation for " + english.id()));
        assertTrue(hasHebrew(hebrew.prompt()));
        assertTrue(hasHebrew(hebrew.explanation()));
        assertEquals(4, hebrew.choices().stream().distinct().count());
        var orders = permutations(List.of(0, 1, 2, 3));
        assertEquals(24, orders.size());
        for (List<Integer> order : orders) {
            var display = hebrew.inOrder(order);
            assertEquals(hebrew.prompt(), display.prompt());
            assertEquals(hebrew.explanation(), display.explanation());
            for (int i = 0; i < order.size(); i++) {
                assertEquals(hebrew.choices().get(order.get(i)), display.choices().get(i));
            }
            assertEquals(hebrew.choices().get(english.correctIndex()),
                    display.choices().get(order.indexOf(english.correctIndex())));
        }
    }

    // Translation quality (TQ-2): an English gloss in parentheses must not mark only the correct Hebrew answer.
    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("questions")
    void anEnglishGlossDoesNotRevealTheCorrectHebrewAnswer(Question english) {
        var hebrew = BundledQuestionTranslations.find(english).orElseThrow();
        var glossed = java.util.stream.IntStream.range(0, 4)
                .filter(i -> hebrew.choices().get(i).matches(".*\\([A-Za-z].*")).boxed().toList();
        assertNotEquals(List.of(english.correctIndex()), glossed,
                english.id() + ": only the correct answer carries an English gloss " + hebrew.choices());
    }

    // Translation quality (TQ-3): answers are shuffled before display, so an explanation cannot name a position.
    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("questions")
    void hebrewExplanationDoesNotPointAtAShuffledPosition(Question english) {
        var hebrew = BundledQuestionTranslations.find(english).orElseThrow();
        assertFalse(hebrew.explanation().matches(
                        ".*(זוג|תשובה|אפשרות|בחירה)\\s*ה?(ראשון|ראשונה|שני|שנייה|שלישי|שלישית|רביעי|רביעית|אחרון|אחרונה).*"),
                english.id() + ": " + hebrew.explanation());
    }

    @Test
    void doesNotApplyAnOldTranslationToAnEditedOrUnknownQuestion() throws IOException {
        var original = QuestionRepository.readBundledWorkbook().get(0);
        assertTrue(BundledQuestionTranslations.find(original).isPresent());
        var changedKey = new Question(original.id(), original.difficulty(), original.category(), original.text(),
                original.choices(), (original.correctIndex() + 1) % 4, original.explanation());
        var changedText = new Question(original.id(), original.difficulty(), original.category(), "Edited prompt",
                original.choices(), original.correctIndex(), original.explanation());
        var unknown = new Question("personal-draft", original.difficulty(), original.category(), original.text(),
                original.choices(), original.correctIndex(), original.explanation());
        Stream.of(changedKey, changedText, unknown).forEach(question ->
                assertTrue(BundledQuestionTranslations.find(question).isEmpty()));
    }

    @Test
    void rejectsIncompleteAndDuplicateTranslatedChoices() {
        assertThrows(IllegalArgumentException.class,
                () -> new QuestionTranslation("שאלה", List.of("א", "ב", "ג"), "הסבר"));
        assertThrows(IllegalArgumentException.class,
                () -> new QuestionTranslation("שאלה", List.of("א", "ב", " א ", "ד"), "הסבר"));
        assertThrows(IllegalArgumentException.class,
                () -> new QuestionTranslation("שאלה", List.of("א", "ב", "ג", "ד"), " "));
        assertThrows(IllegalArgumentException.class,
                () -> new QuestionTranslation("א".repeat(8193), List.of("א", "ב", "ג", "ד"), "הסבר"));
    }

    private static boolean hasHebrew(String value) {
        return value.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HEBREW);
    }

    private static List<List<Integer>> permutations(List<Integer> choices) {
        if (choices.isEmpty()) return List.of(List.of());
        var result = new ArrayList<List<Integer>>();
        for (int first : choices) {
            var rest = new ArrayList<>(choices);
            rest.remove(Integer.valueOf(first));
            for (var tail : permutations(rest)) {
                var order = new ArrayList<>(List.of(first));
                order.addAll(tail);
                result.add(order);
            }
        }
        return result;
    }
}
