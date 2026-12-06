package model;

public enum Difficulty {
    EASY("Easy · Classic", 15, 1, 0),
    MEDIUM("Medium · Boost", 17, 3, 1),
    HARD("Hard · UltraBoost", 19, 6, 2);

    private final String label;
    private final int boardSize;
    private final int specialSides;
    private final int extraPlacementRings;

    Difficulty(String label, int boardSize, int specialSides, int extraPlacementRings) {
        this.label = label;
        this.boardSize = boardSize;
        this.specialSides = specialSides;
        this.extraPlacementRings = extraPlacementRings;
    }

    public static java.util.List<Difficulty> questionLevels() { return java.util.List.of(EASY, MEDIUM, HARD); }

    public String label() { return label; }
    public int boardSize() { return boardSize; }
    public int specialSides() { return specialSides; }
    int extraPlacementRings() { return extraPlacementRings; }
    @Override public String toString() { return label; }
}
