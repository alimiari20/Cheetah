package model;

import java.util.Objects;

/** What the players agree on before the match for a player who is away: see the setup screen. */
public record AwayRules(WhenIdle whenIdle, AiLevel substitute) {

    /** What the game does when the player whose turn it is does not react. */
    public enum WhenIdle {
        /** Show a question: wait for the player, or let the computer play. */
        ASK("Ask: wait or AI"),
        /** Show the same question with a countdown; without an answer the computer plays. */
        TAKE_OVER("AI takes over"),
        /** Never ask. The normal turn time still applies. */
        WAIT("Always wait");

        private final String label;
        WhenIdle(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public static final AwayRules STANDARD = new AwayRules(WhenIdle.ASK, AiLevel.MEDIUM);

    public AwayRules {
        Objects.requireNonNull(whenIdle);
        if (!substitute.automated()) throw new IllegalArgumentException("A substitute must be a computer player");
    }
}
