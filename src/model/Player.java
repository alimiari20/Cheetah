package model;

import java.util.*;

public final class Player {
    private final String name;
    private final PlayerColor color;
    private final List<Piece> pieces;
    Player(String name, PlayerColor color) {
        this.name = Objects.requireNonNull(name);
        this.color = color;
        List<Piece> built = new ArrayList<>();
        for (int i = 0; i < 4; i++) built.add(new Piece(color, i));
        pieces = Collections.unmodifiableList(built);
    }
    public String name() { return name; }
    public PlayerColor color() { return color; }
    public List<Piece> pieces() { return pieces; }
    public long finishedCount() { return countInState(Piece.State.FINISHED); }
    public long castleCount() { return countInState(Piece.State.CASTLE); }
    public boolean hasFinished() { return finishedCount() == pieces.size(); }

    /** How many of this player's pieces are in the given state. */
    private long countInState(Piece.State state) {
        return pieces.stream().filter(p -> p.state() == state).count();
    }
}
