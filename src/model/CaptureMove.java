package model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Visual description of one resolved move, including its actual forward or backward path. */
public record CaptureMove(Piece attacker, List<Board.Position> route, List<Piece> victims) {
    public CaptureMove {
        route = List.copyOf(route);
        victims = List.copyOf(victims);
    }

    /** Observe a model operation without changing its rules or relying on its log text. */
    public static Before observe(GameSession session, String attackerId) {
        Piece attacker = session.findPiece(attackerId);
        Map<Piece, String> occupied = new LinkedHashMap<>();
        for (Player player : session.players()) {
            if (player.color() == attacker.color()) continue;
            for (Piece piece : player.pieces()) {
                if (piece.state() == Piece.State.TRACK || piece.state() == Piece.State.HOME)
                    occupied.put(piece, piece.squareId(session.board()));
            }
        }
        return new Before(session.board(), attacker, attacker.pathIndex(), occupied);
    }

    public record Before(Board board, Piece attacker, int origin, Map<Piece, String> occupied) {
        public Before {
            occupied = Map.copyOf(occupied);
        }

        public CaptureMove resolved() {
            return resolved(false);
        }

        public CaptureMove resolved(boolean relocation) {
            if (attacker.state() != Piece.State.TRACK || origin < 0) return null;
            List<Piece> victims = capturedOn(attacker.squareId(board));
            if (victims.isEmpty()) return null;
            return new CaptureMove(attacker, movementRoute(relocation), victims);
        }

        /**
         * Squares the attacker crossed from {@code origin} to where it stands now, both included, forward or backward.
         * A relocation jumps, so its route holds only the two ends.
         */
        private List<Board.Position> movementRoute(boolean relocation) {
            List<String> path = attacker.route(board);
            int end = attacker.pathIndex();
            if (relocation) {
                return List.of(Board.Position.parse(path.get(origin)), Board.Position.parse(path.get(end)));
            }
            List<Board.Position> route = new ArrayList<>();
            for (int i = origin; ; i += Integer.compare(end, origin)) {
                route.add(Board.Position.parse(path.get(i)));
                if (i == end) break;
            }
            return route;
        }

        /** Opponent pieces that stood on {@code landing} before the move and are now back in their castle, by ID. */
        private List<Piece> capturedOn(String landing) {
            return occupied.entrySet().stream()
                    .filter(e -> e.getKey().state() == Piece.State.CASTLE && landing.equals(e.getValue()))
                    .map(Map.Entry::getKey).sorted(java.util.Comparator.comparing(Piece::id)).toList();
        }
    }
}
