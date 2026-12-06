package model;

/** Formats existing feedback shared by the game dialog and replay log. */
final class SurpriseFeedbackText {
    private SurpriseFeedbackText() {}

    static String describe(SurpriseOutcome outcome, Piece piece, GameSession session,
                           SurpriseCommand.Result result) {
        return switch (outcome) {
            case DIRECT_FINISH -> "Surprise: Direct finish! Piece " + (piece.number() + 1) + " reached HOME.";
            case RETURN_TO_CASTLE -> "Surprise: Piece " + (piece.number() + 1) + " returned to the castle!";
            case BACKWARD_THREE -> "Surprise: " + Math.abs(result.movement().orElseThrow().steps())
                    + " squares backward.";
            case LOSE_NEXT_TURN -> "Surprise: " + session.findPlayer(piece.color()).name()
                    + (result.canceledExtraRoll() ? " loses a pending extra roll!" : " loses their next regular turn!");
            case ULTRABOOST -> "Surprise: Immediate UltraBoost extra roll granted!";
            case OPPONENT_BACKWARD -> throw new IllegalArgumentException("Opponent Backward uses selection feedback");
        };
    }
}
