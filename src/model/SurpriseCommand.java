package model;

public interface SurpriseCommand {
    Result execute();

    /** Movement is present for backward moves that can produce a new landing. */
    record Result(java.util.Optional<GameEngine.MoveFeedback> movement, boolean canceledExtraRoll) {
        static Result noMovement() { return turnLoss(false); }
        static Result moved(GameEngine.MoveFeedback movement) {
            return new Result(java.util.Optional.of(movement), false);
        }
        static Result turnLoss(boolean canceledExtraRoll) {
            return new Result(java.util.Optional.empty(), canceledExtraRoll);
        }
    }
}
