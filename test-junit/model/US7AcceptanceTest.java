package model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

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
        return engine.startNewGame(difficulty, List.of("Raghad", "Lana", "Ali", "Kabya"), 0,
                List.of(PlayerColor.values()), new Random());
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

    @Test
    void everyQuestionLevelAppearsOnTheBoard() {
        // SRS 3.2.2.3.9: green = Easy, yellow = Medium, red = Hard question squares.
        for (Difficulty difficulty : List.of(Difficulty.MEDIUM, Difficulty.HARD)) {
            Map<String, Long> colours = newGame(difficulty).board().cells().stream()
                    .filter(cell -> "question".equals(cell.symbol()))
                    .collect(Collectors.groupingBy(Board.Cell::specialColor, Collectors.counting()));
            long perLevel = difficulty == Difficulty.MEDIUM ? 2 : 3;
            assertEquals(Map.of("green", perLevel, "yellow", perLevel, "red", perLevel), colours, difficulty.name());
        }
    }

    @Test
    void twoGamesInARowHaveDifferentLayouts() {
        // SRS 3.2.2.3.6: special squares are placed randomly at the start of each game.
        boolean different = false;
        Board first = newGame(Difficulty.HARD).board();
        for (int i = 0; i < 5 && !different; i++) {
            different = !first.cells().equals(newGame(Difficulty.HARD).board().cells());
        }
        assertTrue(different, "five new games all had the same layout");
    }
}
