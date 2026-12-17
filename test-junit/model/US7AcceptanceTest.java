package model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * US7 acceptance test (Iteration 2) - for Product Owner review.
 * "As a player, I want Medium and Hard boards with their required configurations
 *  so that I can experience different challenges."
 * Acceptance criteria: SRS 3.2.2.3.3, 3.2.2.3.4 and 3.2.2.3.6.
 */
class US7AcceptanceTest {

    private final GameEngine engine = new GameEngine(new BoardRepository());

    /** A real match: the controller calls startNewGame, which builds a new random board. */
    private GameSession newGame(Difficulty difficulty) {
        return newGame(difficulty, 11);
    }

    private GameSession newGame(Difficulty difficulty, long seed) {
        return engine.startNewGame(difficulty, List.of("Raghad", "Lana", "Ali", "Kabya"), 0,
                List.of(PlayerColor.values()), new Random(seed));
    }

    private static Map<String, Long> specialSquares(Board board) {
        return board.symbolCounts();
    }

    @Test
    void playerStartsAMediumGameAndGetsTheMediumBoard() {
        // Given a player chooses Medium, when the game starts,
        Board board = newGame(Difficulty.MEDIUM).board();
        // then the board has the Medium layout of the course diagram.
        assertEquals(17, board.size());
        Map<String, Long> counts = specialSquares(board);
        assertEquals(8L, counts.get("star"), "protection squares");
        assertEquals(6L, counts.get("question"), "question squares");
        assertEquals(2L, counts.get("surprise"), "surprise squares (course board diagram)");
        assertEquals(4L, counts.get("start"), "starting squares");
    }

    @Test
    void playerStartsAHardGameAndGetsTheHardBoard() {
        Board board = newGame(Difficulty.HARD).board();
        assertEquals(19, board.size());
        Map<String, Long> counts = specialSquares(board);
        assertEquals(12L, counts.get("star"), "protection squares");
        assertEquals(9L, counts.get("question"), "question squares");
        assertEquals(3L, counts.get("surprise"), "surprise squares");
        assertEquals(4L, counts.get("start"), "starting squares");
    }

    @ParameterizedTest
    @CsvSource({"MEDIUM, 2", "HARD, 3"})
    void everyQuestionLevelAppearsOnTheBoard(Difficulty difficulty, long perLevel) {
        // SRS 3.2.2.3.9: green = Easy, yellow = Medium, red = Hard question squares.
        Map<String, Long> colours = newGame(difficulty).board().cells().stream()
                .filter(cell -> "question".equals(cell.symbol()))
                .collect(Collectors.groupingBy(Board.Cell::specialColor, Collectors.counting()));
        assertEquals(Map.of("green", perLevel, "yellow", perLevel, "red", perLevel), colours);
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void twoGamesInARowHaveDifferentLayouts(Difficulty difficulty) {
        // Distinct layouts for these controlled inputs, not a claim that random layouts cannot repeat.
        assertNotEquals(layout(newGame(difficulty, 11).board()), layout(newGame(difficulty, 37).board()));
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void aNewLayoutKeepsThePathsAndStartingSquares(Difficulty difficulty) {
        Board first = newGame(difficulty, 11).board();
        Board second = newGame(difficulty, 37).board();
        assertEquals(first.size(), second.size());
        for (PlayerColor color : PlayerColor.values()) {
            assertEquals(first.path(color), second.path(color), color + " path");
            assertEquals(first.home(color), second.home(color), color + " home");
            assertEquals(first.start(color), second.start(color), color + " start");
        }
    }

    @Test
    void identicalAssignmentsInIndependentBoardsCompareEqual() {
        Board first = newGame(Difficulty.HARD, 11).board();
        Board second = newGame(Difficulty.HARD, 11).board();
        assertNotSame(first, second);
        assertNotSame(first.cells(), second.cells());
        assertEquals(layout(first), layout(second));
    }

    @Test
    void changingOneSpecialAssignmentChangesTheStructuralLayout() {
        Board original = newGame(Difficulty.HARD).board();
        var cells = original.cells().stream().collect(Collectors.toMap(Board.Cell::id, c -> c));
        var question = original.cells().stream().filter(c -> c.symbol().equals("question")).findFirst().orElseThrow();
        String color = question.specialColor().equals("red") ? "green" : "red";
        cells.put(question.id(), new Board.Cell(question.row(), question.column(), question.type(),
                question.color(), question.symbol(), question.arrow(), color));
        Board changed = original.withCells(cells);
        assertEquals(layout(original).keySet(), layout(changed).keySet());
        assertNotEquals(layout(original), layout(changed));
    }

    private record Assignment(String symbol, String color) {}

    private static Map<String, Assignment> layout(Board board) {
        return board.cells().stream()
                .filter(c -> switch (c.symbol()) {
                    case "star", "question", "surprise" -> true;
                    default -> false;
                })
                .collect(Collectors.toMap(Board.Cell::id, c -> new Assignment(c.symbol(), c.specialColor())));
    }
}
