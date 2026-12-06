package model;

public class ReturnToCastleCommand implements SurpriseCommand {

    private final GameSession session;
    private final Piece piece;

    public ReturnToCastleCommand(GameSession session, Piece piece) {
        this.session = session;
        this.piece = piece;
    }

    @Override
    public Result execute() {
        session.requireSurpriseAuthorization(this);
        piece.returnCastle();
        return Result.noMovement();
    }
}
