package model;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Plans Thunder moves without mutating a piece or consuming random numbers. */
final class ThunderRoutes {
    record Move(List<String> path, int steps, boolean full, List<GameEngine.RouteChoice> branches) {}

    private ThunderRoutes() {}

    static List<Move> moves(Board board, Piece piece, int steps, Set<String> blocks) {
        return moves(board, piece, steps, blocks, false);
    }

    static List<Move> moves(Board board, Piece piece, int steps, Set<String> blocks, boolean clampFinish) {
        if (steps <= 0) return List.of();
        List<Move> moves = new ArrayList<>();
        search(board, piece.route(board), piece.pathIndex(), piece.pathIndex(), steps,
                blocks, List.of(), moves, clampFinish);
        List<Move> full = moves.stream().filter(Move::full).toList();
        return full.isEmpty() ? List.copyOf(moves) : full;
    }

    private static void search(Board board, List<String> path, int start, int index, int left,
                               Set<String> blocks, List<GameEngine.RouteChoice> branches,
                               List<Move> moves, boolean clampFinish) {
        if (left == 0 || (clampFinish && index == path.size() - 1)) {
            moves.add(new Move(path, index - start, true, branches));
            return;
        }
        if (index + 1 >= path.size()) return;
        Board.Cell square = board.cell(path.get(index));
        if ("crossroad".equals(square.symbol())) {
            var alternatives = branches(square.id());
            String end = alternatives.get(0).get(3);
            int rejoin = path.subList(index + 1, path.size()).indexOf(end) + index + 1;
            if (rejoin > index + 1) {
                boolean entered = false;
                for (int option = 0; option < alternatives.size(); option++) {
                    List<String> branch = alternatives.get(option);
                    if (blocks.contains(branch.get(0))) continue;
                    entered = true;
                    List<String> route = new ArrayList<>(path.subList(0, index + 1));
                    route.addAll(branch);
                    route.addAll(path.subList(rejoin + 1, path.size()));
                    List<GameEngine.RouteChoice> selected = new ArrayList<>(branches);
                    selected.add(new GameEngine.RouteChoice(square.id(), branch, option == 1));
                    search(board, List.copyOf(route), start, index + 1, left - 1,
                            blocks, List.copyOf(selected), moves, clampFinish);
                }
                if (!entered && index > start && (clampFinish || left <= path.size() - 1 - index)) {
                    moves.add(new Move(path, index - start, false, branches));
                }
                return;
            }
        }
        if (blocks.contains(path.get(index + 1))) {
            if (index > start && (clampFinish || left <= path.size() - 1 - index)) {
                moves.add(new Move(path, index - start, false, branches));
            }
            return;
        }
        search(board, path, start, index + 1, left - 1, blocks, branches, moves, clampFinish);
    }

    static List<List<String>> branches(String square) {
        var corner = Board.Position.parse(square);
        int dr = corner.row() == 3 ? -1 : corner.row() == 21 ? 1 : 0;
        int dc = corner.column() == 3 ? -1 : corner.column() == 21 ? 1 : 0;
        int r = corner.row() + 2 * dr, c = corner.column() + 2 * dc;
        int rr = r == 1 ? 1 : r == 23 ? -1 : 0;
        int cc = c == 1 ? 1 : c == 23 ? -1 : 0;
        // The route travels clockwise around the outside of the board.
        int alongRow = dc, alongCol = -dr;
        String end = id(r + 2 * alongRow, c + 2 * alongCol);
        List<String> longer = List.of(id(r - dr, c - dc), id(r, c),
                id(r + alongRow, c + alongCol), end);
        List<String> shorter = List.of(id(r + rr, c + cc), end);
        return List.of(longer, shorter);
    }

    private static String id(int row, int column) { return "R" + row + "-C" + column; }
}
