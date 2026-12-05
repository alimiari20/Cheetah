package model;

public class UltraBoostCommand implements SurpriseCommand {

    private final GameSession session;

    public UltraBoostCommand(GameSession session) {
        this.session = session;
    }

    @Override
    public Result execute() {
        session.requireSurpriseAuthorization(this);
        session.scheduleUltraBoost();
        return Result.noMovement();
    }
}
