package model;

import java.util.*;

public record Question(String id, Difficulty difficulty, String category, String text,
                       List<String> choices, int correctIndex, String explanation, QuestionTranslation hebrew) {
    public Question(String id, Difficulty difficulty, String category, String text,
                    List<String> choices, int correctIndex, String explanation) {
        this(id, difficulty, category, text, choices, correctIndex, explanation, null);
    }
    public Question {
        choices = List.copyOf(choices);
        if (correctIndex < 0 || correctIndex >= choices.size()) throw new IllegalArgumentException("Bad answer index");
        if (hebrew != null && choices.size() != 4) throw new IllegalArgumentException("A bilingual question needs four answers.");
    }

    Question withHebrew(QuestionTranslation translation) {
        return new Question(id, difficulty, category, text, choices, correctIndex, explanation, translation);
    }

    public Question primaryOnly() {
        return hebrew == null ? this : withHebrew(null);
    }

    public String prompt(boolean preferHebrew) { return preferHebrew && hebrew != null ? hebrew.prompt() : text; }
    public List<String> answers(boolean preferHebrew) { return preferHebrew && hebrew != null ? hebrew.choices() : choices; }
    public String rationale(boolean preferHebrew) { return preferHebrew && hebrew != null ? hebrew.explanation() : explanation; }
    public int movementReward() {
        return switch (difficulty) {
            case EASY -> 1;
            case MEDIUM -> 2;
            case HARD -> 3;
        };
    }
}
