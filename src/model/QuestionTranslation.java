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
