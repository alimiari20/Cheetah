package model;

public final class RewardRules {
    public static final int CORRECT = 5, FINISH = 5;

    private RewardRules() {}

    public static int win(Difficulty difficulty) {
        return switch (difficulty) {
            case EASY -> 10;
            case MEDIUM -> 20;
            case HARD -> 40;
        };
    }

    /** What a player pays for one answer of the computer. */
    public static int answerPrice(Difficulty question) {
        return switch (question) {
            case EASY -> 3;
            case MEDIUM -> 5;
            case HARD -> 10;
        };
    }

    public static long total(int correct, boolean winner, boolean humanAtFinish,
                             Difficulty difficulty, int startingProfiles) {
        if (correct < 0 || startingProfiles<0 || startingProfiles>4) throw new IllegalArgumentException();
        if (startingProfiles==0) return 0;
        long answers=(long)correct*CORRECT;
        return answers + (humanAtFinish && startingProfiles>=2 ? (winner ? win(difficulty) : FINISH) : 0);
    }
}
