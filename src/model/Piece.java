package model;

import java.util.List;

/** Mutable state belongs to the model; only GameEngine should make gameplay changes. */
public final class Piece {
    public enum State { CASTLE, TRACK, HOME, FINISHED }
    private final PlayerColor color;
    private final int number;
    private State state = State.CASTLE;
    private int pathIndex = -1;

    Piece(PlayerColor color, int number) { this.color = color; this.number = number; }
    public PlayerColor color() { return color; }
    public int number() { return number; }
    public String id() { return color.name().toLowerCase(java.util.Locale.ROOT) + "-" + number; }
    public State state() { return state; }
    public int pathIndex() { return pathIndex; }
    public List<String> route(Board board) {
        return board.path(color);
    }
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
    }
    void returnCastle() {
        pathIndex = -1;
        state = State.CASTLE;
    }
}
