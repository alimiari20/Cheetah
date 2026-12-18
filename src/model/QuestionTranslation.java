package model;

import java.util.List;
import java.util.Locale;

/** Localized wording in the same logical answer order as the original question. */
public record QuestionTranslation(String prompt, List<String> choices, String explanation) {
    private static final int MAX_TEXT_LENGTH = 8_192;

    public QuestionTranslation {
        requireText(prompt);
        requireText(explanation);
        choices = List.copyOf(choices);
        if (choices.size() != 4) {
            throw new IllegalArgumentException("A translation requires four answers.");
        }
        choices.forEach(QuestionTranslation::requireText);
        requireDistinct(choices);
    }

    QuestionTranslation inOrder(List<Integer> order) {
        return new QuestionTranslation(prompt, order.stream().map(choices::get).toList(), explanation);
    }

    public record Alignment(Question proposed, boolean needsReview) {}

    /** Use prior answer identities only. New wording always needs human interpretation. */
    public static Alignment alignEdit(Question before, Question draft) {
        if (before.hebrew() == null || draft.hebrew() == null) return new Alignment(draft, false);
        var english = positions(before.choices(), draft.choices());
        var hebrew = positions(before.hebrew().choices(), draft.hebrew().choices());
        var unchanged = List.of(0, 1, 2, 3);
        boolean permutation = !english.contains(-1) && !english.equals(unchanged);
        var translation = draft.hebrew();
        if (permutation && hebrew.equals(unchanged)) {
            translation = translation.inOrder(english);
        } else {
            for (int i = 0; i < 4; i++) {
                if (english.get(i) >= 0 && hebrew.get(i) >= 0 && !english.get(i).equals(hebrew.get(i))) {
                    throw new IllegalArgumentException("The English and Hebrew answers have different orders. "
                            + "Match each answer with its translation before saving.");
                }
            }
        }
        int correct = draft.correctIndex();
        if (permutation && correct == before.correctIndex()) correct = english.indexOf(before.correctIndex());
        var proposed = new Question(draft.id(), draft.difficulty(), draft.category(), draft.text(),
                draft.choices(), correct, draft.explanation(), translation);
        boolean review = !english.equals(unchanged) || !hebrew.equals(unchanged);
        return new Alignment(proposed, review);
    }

    private static List<Integer> positions(List<String> before, List<String> after) {
        var keys = before.stream().map(QuestionTranslation::key).toList();
        return after.stream().map(QuestionTranslation::key).map(keys::indexOf).toList();
    }

    private static String key(String text) {
        return text.strip().toLowerCase(Locale.ROOT);
    }

    /** No two answers may be the same, ignoring case and surrounding whitespace. */
    private static void requireDistinct(List<String> choices) {
        if (choices.stream().map(String::strip).map(value -> value.toLowerCase(Locale.ROOT))
                .distinct().count() != choices.size()) {
            throw new IllegalArgumentException("A translation requires four distinct answers.");
        }
    }

    private static void requireText(String value) {
        if (value == null || value.isBlank() || value.length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException("Translated text must contain 1 to 8192 characters.");
        }
    }
}
