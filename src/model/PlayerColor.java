package model;

/** Game player colors in clockwise board order. */
public enum PlayerColor {
    RED, GREEN, YELLOW, BLUE;

    public String label() {
        return name().substring(0, 1) + name().substring(1).toLowerCase(java.util.Locale.ROOT);
    }
}
