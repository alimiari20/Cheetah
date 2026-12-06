package model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class EasyBoardIntegrationTest {
    @ParameterizedTest
    @CsvSource({"RED,0", "GREEN,1", "YELLOW,2", "BLUE,3"})
    void followsTheExpectedOrderAtEveryEasyBoardCorner(PlayerColor color, int quarterTurns) {
        // Trace the Easy cross from the red start to the square before the green start.
        // The other three arms are rotations about R8-C8, independent of loaded PATH rows.
        int[][] firstQuarter = {
                {14, 7}, {13, 7}, {12, 7}, {11, 7}, {10, 7},
                {9, 6}, {9, 5}, {9, 4}, {9, 3}, {9, 2}, {9, 1}, {8, 1}, {7, 1}
        };
        var expected = new java.util.ArrayList<String>();
        for (int arm = 0; arm < 4; arm++) {
            for (int[] square : firstQuarter) {
                expected.add(rotatedSquare(square[0], square[1], (quarterTurns + arm) % 4));
            }
        }
        // The matching arrow branches into home before the square immediately before the start.
        expected.remove(expected.size() - 1);
        for (int row = 14; row >= 9; row--) {
            expected.add(rotatedSquare(row, 8, quarterTurns));
        }
        assertEquals(expected, new BoardRepository().load(Difficulty.EASY).path(color));
    }

    private static String rotatedSquare(int row, int column, int quarterTurns) {
        for (int i = 0; i < quarterTurns; i++) {
            int nextColumn = 16 - row;
            row = column;
            column = nextColumn;
        }
        return "R" + row + "-C" + column;
    }

    @ParameterizedTest
    @CsvSource({
            "RED,    R14-C7, R15-C8, R14-C8, R9-C8, R11-C2, R11-C4, R13-C2, R13-C4",
            "GREEN,  R7-C2,  R8-C1,  R8-C2,  R8-C7, R2-C2,  R2-C4,  R4-C2,  R4-C4",
            "YELLOW, R2-C9,  R1-C8,  R2-C8,  R7-C8, R2-C11, R2-C13, R4-C11, R4-C13",
            "BLUE,   R9-C14, R8-C15, R8-C14, R8-C9, R11-C11,R11-C13,R13-C11,R13-C13"
    })
    void eachColorStartsInItsOwnCastleAndFollowsTheEasyTrackIntoItsHome(
            PlayerColor color, String start, String entranceArrow, String firstHome, String finish,
            String castle0, String castle1, String castle2, String castle3) {
        var engine = new GameEngine(new BoardRepository());
        var opponent = color == PlayerColor.RED ? PlayerColor.BLUE : PlayerColor.RED;
        var game = engine.start(Difficulty.EASY, List.of("Mover", "Opponent"), 0, List.of(color, opponent));
        var board = game.board();
        List<String> route = board.path(color);
        List<Piece> pieces = game.current().pieces();
        assertEquals(List.of(castle0, castle1, castle2, castle3), pieces.stream()
                .map(piece -> piece.squareId(board)).toList());
        assertTrue(pieces.stream().allMatch(piece -> piece.color() == color && piece.state() == Piece.State.CASTLE));
        assertEquals(start, route.get(0));
        assertEquals(57, route.size());
        assertEquals(route.size(), new HashSet<>(route).size());
        assertEquals(entranceArrow, route.get(50));
        assertEquals(firstHome, route.get(51));
        assertEquals(finish, route.get(route.size() - 1));
        assertEquals(board.home(color), route.subList(51, 57));
        for (int i = 1; i < route.size(); i++) {
            Board.Cell previous = board.cell(route.get(i - 1));
            Board.Cell current = board.cell(route.get(i));
            assertEquals(1, Math.max(Math.abs(previous.row() - current.row()), Math.abs(previous.column() - current.column())),
                    () -> "Non-adjacent squares: " + previous.id() + " and " + current.id());
        }

        Piece mover = pieces.get(0);
        mover.place(board, 50);
        engine.roll(game, new Random() {
            @Override public int nextInt(int bound) { return 0; }
        });
        assertEquals(Set.of(mover.id()), game.legalPieceIds());
        var result = engine.move(game, mover.id());
        assertEquals(1, result.steps());
        assertEquals(firstHome, result.squareId());
        assertEquals(Piece.State.HOME, mover.state());
        assertEquals(51, mover.pathIndex());
    }
}
