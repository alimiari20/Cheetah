package model;

import java.util.List;

/** Mutable state belongs to the model; only GameEngine should make gameplay changes. */
public final class Piece {
    public enum State { CASTLE, TRACK, HOME, FINISHED }
    private final PlayerColor color;
    private final int number;
    private State state = State.CASTLE;
    private int pathIndex = -1;
    private List<String> thunderRoute;
    private boolean shielded;
    // Zero is clear, -1 is pending, and -(turn + 1) is active and rearmed.
    private int frozenTurn;

    Piece(PlayerColor color, int number) { this.color = color; this.number = number; }
    public PlayerColor color() { return color; }
    public int number() { return number; }
    public String id() { return color.name().toLowerCase(java.util.Locale.ROOT) + "-" + number; }
    public State state() { return state; }
    public int pathIndex() { return pathIndex; }
    public List<String> route(Board board) {
        return thunderRoute == null ? board.path(color) : thunderRoute;
    }
    void route(List<String> route) { thunderRoute = route; }
    List<String> selectedRoute() { return thunderRoute; }
    public boolean shielded() { return shielded; }
    void shielded(boolean value) { shielded = value; }
    public int frozenTurn() { return frozenTurn; }
    void frozenTurn(int value) { frozenTurn = value; }
    /** Indicates whether the freeze applies during the given match turn. */
    public boolean frozenDuring(int turn) { return frozenTurn == turn || frozenTurn == -turn - 1; }
    public String squareId(Board board) {
        return switch (state) {
            case CASTLE -> board.castleSlot(color, number);
            case TRACK, HOME -> route(board).get(pathIndex);
            case FINISHED -> board.home(color).get(board.home(color).size() - 1);
        };
    }
    void place(Board board, int index) {
        List<String> path = route(board);
        if (index < 0 || index >= path.size()) throw new IllegalArgumentException("Out of bounds");
        pathIndex = index;
        state = index == path.size() - 1 ? State.FINISHED
                : board.isHome(color, path.get(index)) ? State.HOME : State.TRACK;
        if (state == State.FINISHED) clearThunderEffects();
    }
    void returnCastle() {
        pathIndex = -1;
        state = State.CASTLE;
        thunderRoute = null;
        clearThunderEffects();
    }
    private void clearThunderEffects() { shielded = false; frozenTurn = 0; }
}
