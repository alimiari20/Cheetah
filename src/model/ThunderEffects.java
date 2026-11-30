package model;

import java.util.Random;

/** Landing effects and turn state used exclusively by Thunder games. */
public final class ThunderEffects {
    public record Teleport(String source, String target) {}

    private ThunderEffects() {}

    static Piece shieldGuard(GameSession game, Piece attacker, String target) {
        if (game.board().isSafe(target)) return null;
        Piece shield = null;
        for (Player player : game.players()) {
            if (player.color() == attacker.color()) continue;
            int occupants = 0;
            Piece candidate = null;
            for (Piece piece : player.pieces()) {
                if (piece.state() == Piece.State.TRACK && target.equals(piece.squareId(game.board()))) {
                    occupants++;
                    if (piece.shielded()) candidate = piece;
                }
            }
            if (occupants > 1) return null;
            if (candidate != null) shield = candidate;
        }
        return shield;
    }

    static boolean breakShield(GameSession game, Piece attacker, String target) {
        Piece shield = shieldGuard(game, attacker, target);
        if (shield == null) return false;
        shield.shielded(false);
        game.record("Thunder shield blocked the capture.");
        return true;
    }

    static void startTurn(GameSession game) {
        for (Piece piece : game.current().pieces()) {
            if (piece.frozenTurn() == -1) piece.frozenTurn(game.turn());
        }
    }

    static void endTurn(GameSession game) {
        for (Piece piece : game.current().pieces()) {
            if (piece.frozenDuring(game.turn())) {
                piece.frozenTurn(piece.frozenTurn() < -1 ? -1 : 0);
                game.record("Thunder trap expired.");
            }
        }
    }

    /** Resolve exactly one landing. The teleport destination does not re-enter this method. */
    public static Teleport land(GameEngine engine, GameSession game, String pieceId, Random random) {
        if (game.difficulty() != Difficulty.THUNDER) return null;
        Piece piece = game.findPiece(pieceId);
        if (piece.state() != Piece.State.TRACK) return null;
        String source = piece.squareId(game.board());
        switch (game.board().cell(source).symbol()) {
            case "trap" -> {
                piece.frozenTurn(piece.frozenDuring(game.turn()) ? -game.turn() - 1 : -1);
                game.record("Thunder trap froze the piece for its next turn.");
            }
            case "shield" -> {
                if (!piece.shielded()) {
                    piece.shielded(true);
                    game.record("Thunder energy shield acquired.");
                }
            }
            case "portal" -> {
                var blocked = GameEngine.opponentDoubleBlocks(game, piece.color());
                var route = piece.route(game.board());
                var destinations = route.stream().map(game.board()::cell)
                        .filter(cell -> "portal".equals(cell.symbol()) && "track".equals(cell.type()))
                        .map(Board.Cell::id)
                        .filter(id -> !id.equals(source) && !blocked.contains(id)
                                && !game.board().isHome(piece.color(), id))
                        .distinct().toList();
                if (destinations.isEmpty()) {
                    game.record("Thunder portal has no legal destination.");
                    return null;
                }
                String target = destinations.get(random.nextInt(destinations.size()));
                if (breakShield(game, piece, target)) return null;
                piece.place(game.board(), route.indexOf(target));
                var captures = engine.captureOpponents(game, piece);
                game.record("Thunder portal: " + source + " → " + target);
                if (!captures.isEmpty()) game.record("Thunder portal captured " + String.join(", ", captures) + ".");
                return new Teleport(source, target);
            }
            default -> { }
        }
        return null;
    }
}
