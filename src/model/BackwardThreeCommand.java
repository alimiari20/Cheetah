package model;

public class BackwardThreeCommand implements SurpriseCommand {

    private final GameEngine engine;
    private final GameSession session;
    private final Piece piece;

    public BackwardThreeCommand(
            GameEngine engine,
            GameSession session,
            Piece piece) {

        this.engine = engine;
        this.session = session;
        this.piece = piece;
    }

    @Override
    public Result execute() {
        session.requireSurpriseAuthorization(this);
        return Result.moved(engine.moveBackward(session, piece, 3));
    }
}
