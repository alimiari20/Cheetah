package model;

/** Composition point for the commands used by the surprise workflow. */
final class SurpriseCommands {
    private SurpriseCommands() {}

    static SurpriseCommand immediate(GameEngine engine, GameSession session, Piece piece, SurpriseOutcome outcome) {
        return switch (outcome) {
            case DIRECT_FINISH -> new DirectFinishCommand(engine, session, piece);
            case RETURN_TO_CASTLE -> new ReturnToCastleCommand(session, piece);
            case BACKWARD_THREE -> new BackwardThreeCommand(engine, session, piece);
            case LOSE_NEXT_TURN -> new LoseNextTurnCommand(session, piece.color());
            case ULTRABOOST -> new UltraBoostCommand(session);
            case OPPONENT_BACKWARD -> throw new IllegalStateException("Opponent Backward requires a pending selection");
        };
    }

    static SurpriseCommand opponentBackward(GameEngine engine, GameSession session, Piece target, int die) {
        return new OpponentBackwardCommand(engine, session, target, die);
    }
}
