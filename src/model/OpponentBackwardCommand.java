package model;

public class OpponentBackwardCommand implements SurpriseCommand {

    private final GameEngine engine;
    private final GameSession session;
    private final Piece opponentPiece;
    private final int die;

    public OpponentBackwardCommand(
            GameEngine engine,
            GameSession session,
            Piece opponentPiece,
            int die) {

        this.engine = engine;
        this.session = session;
        this.opponentPiece = opponentPiece;
        this.die = die;
    }

    @Override
    public Result execute() {
        session.requireSurpriseAuthorization(this);
        return Result.moved(engine.moveBackward(session, opponentPiece, backwardDistance(die)));
    }

    static int backwardDistance(int die) {
        if (die < 1 || die > 6) throw new IllegalArgumentException("Expected a standard die result");
        return (die + 1) / 2;
    }

}
