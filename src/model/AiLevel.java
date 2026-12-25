package model;

/** Player control and, for computers, strategy strength. Independent of board difficulty. */
public enum AiLevel {
    HUMAN("Player"), EASY("Computer: Easy"), MEDIUM("Computer: Medium"), HARD("Computer: Hard");

    /** Plays for a player who is silent and does not choose a level: neither gives the match away nor wins it for them. */
    public static final AiLevel SUBSTITUTE = MEDIUM;

    private final String label;
    AiLevel(String label) { this.label = label; }
    public boolean automated() { return this != HUMAN; }
    @Override public String toString() { return label; }

    /** The title behind the name of a player this computer plays for. */
    public String title() {
        return switch (this) {
            case EASY -> "Beginner";
            case MEDIUM -> "Regular";
            case HARD -> "Pro";
            case HUMAN -> throw new IllegalStateException("Not a computer player");
        };
    }
    /** "Dana · Pro": nobody gets an invented name, and it stays clear whose pieces these are. */
    public String standIn(String player) { return player + " · " + title(); }
}
