package model;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Forward edges for the Thunder board overlay, derived from the playable routes. */
public final class ThunderDirections {
    public record Arrow(Board.Position from, Board.Position to, PlayerColor color,
                        boolean transition, boolean branch, boolean shortcut, boolean outer) {}

    private record Edge(Board.Position from, Board.Position to) {}

    private ThunderDirections() {}

    public static List<Arrow> arrows(Board board) {
        if (board.difficulty() != Difficulty.THUNDER) return List.of();
        Map<Edge, EnumSet<PlayerColor>> routes = new LinkedHashMap<>();
        Map<Edge, Boolean> branches = new LinkedHashMap<>();
        for (PlayerColor color : PlayerColor.values()) {
            var path = board.path(color);
            for (int i = 0; i + 1 < path.size(); i++) {
                String square = path.get(i);
                Edge edge = edge(square, path.get(i + 1));
                if (Math.min(ring(board, edge.from()), ring(board, edge.to())) < 2) {
                    routes.computeIfAbsent(edge, ignored -> EnumSet.noneOf(PlayerColor.class)).add(color);
                }
                if ("crossroad".equals(board.cell(square).symbol())) {
                    var options = ThunderRoutes.branches(square);
                    String rejoin = options.get(0).get(3);
                    if (!path.subList(i + 2, path.size()).contains(rejoin)) continue;
                    for (int option = 0; option < options.size(); option++) {
                        String from = square;
                        for (String to : options.get(option)) {
                            Edge turn = edge(from, to);
                            routes.computeIfAbsent(turn, ignored -> EnumSet.noneOf(PlayerColor.class)).add(color);
                            branches.put(turn, option == 1);
                            from = to;
                        }
                    }
                }
            }
        }
        return routes.entrySet().stream().map(entry -> {
            Edge edge = entry.getKey();
            var colors = entry.getValue();
            return new Arrow(edge.from(), edge.to(), colors.size() == 1 ? colors.iterator().next() : null,
                    ring(board, edge.from()) != ring(board, edge.to()) && !branches.containsKey(edge),
                    branches.containsKey(edge), Boolean.TRUE.equals(branches.get(edge)),
                    Math.min(ring(board, edge.from()), ring(board, edge.to())) == 0);
        }).toList();
    }

    private static Edge edge(String from, String to) {
        return new Edge(Board.Position.parse(from), Board.Position.parse(to));
    }

    private static int ring(Board board, Board.Position p) {
        return Math.min(Math.min(p.row() - 1, board.size() - p.row()),
                Math.min(p.column() - 1, board.size() - p.column()));
    }
}
