package model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

/**
 * US7: track length and fixed squares of the Medium and Hard boards (SRS 3.2.2.3.2 - 3.2.2.3.5).
 */
class BoardLayoutTest {

    private final BoardRepository repository = new BoardRepository();

    /** Every square of the shared track, without the home paths. */
    private static Set<String> sharedTrack(Board board) {
        Set<String> track = new LinkedHashSet<>();
        for (PlayerColor color : PlayerColor.values()) {
            for (String square : board.path(color)) {
                if (!board.isHome(color, square)) track.add(square);
            }
        }
        return track;
    }

    /** Easy 52; Medium 52 + 64 = 116; Hard 52 + 64 + 72 = 188 shared squares. */
    @Test
    void sharedTracksHaveTheLengthsOfTheSrs() {
        assertEquals(52, sharedTrack(repository.load(Difficulty.EASY)).size(), "Easy");
        assertEquals(116, sharedTrack(repository.load(Difficulty.MEDIUM)).size(), "Medium");
        assertEquals(188, sharedTrack(repository.load(Difficulty.HARD)).size(), "Hard");
    }

    private static Map<String, String> fixedSquares(Board board) {
        Map<String, String> fixed = new TreeMap<>();
        for (Board.Cell cell : board.cells()) {
            if ("start".equals(cell.symbol()) || "arrow".equals(cell.symbol())) {
                fixed.put(cell.id(), cell.symbol() + ":" + cell.arrow());
            }
        }
        return fixed;
    }

    /** SRS 3.2.2.3.5: starting squares and arrows stay where the course board diagram puts them. */
    @Test
    void startsAndArrowsNeverMoveOnARandomBoard() {
        for (Difficulty difficulty : new Difficulty[]{Difficulty.MEDIUM, Difficulty.HARD}) {
            Map<String, String> template = fixedSquares(repository.load(difficulty));
            BoardFactory factory = BoardFactory.forDifficulty(difficulty, repository);
            for (int seed = 0; seed < 50; seed++) {
                Board board = factory.createBoard(new Random(seed));
                assertEquals(template, fixedSquares(board), difficulty + " seed " + seed);
                for (PlayerColor color : PlayerColor.values()) {
                    assertEquals(repository.load(difficulty).start(color), board.start(color), difficulty + " " + color);
                }
            }
        }
    }
}
