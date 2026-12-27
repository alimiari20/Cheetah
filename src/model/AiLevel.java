package model;

/** Player control and, for computers, strategy strength. Independent of board difficulty. */
public enum AiLevel {
    HUMAN("Player"), EASY("Easy"), MEDIUM("Medium"), HARD("Hard");

    /** The name of the computer player on every screen. The Hebrew name is in HebrewMessages. */
    public static final String COMPUTER = "Robot Cheetah";

    /** Plays for a player who is silent and does not choose a level: neither gives the match away nor wins it for them. */
    public static final AiLevel SUBSTITUTE = MEDIUM;

    private final String label;
    AiLevel(String label) { this.label = label; }
    public boolean automated() { return this != HUMAN; }
    @Override public String toString() { return label(false); }

    /** Against the cheetah, a computer teammate is not called a cheetah too. */
    public String label(boolean againstCheetah) {
        if (!automated()) return label;
        return againstCheetah ? "Computer: " + label : COMPUTER + " • " + label;
    }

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
