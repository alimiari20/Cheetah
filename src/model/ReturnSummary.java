package model;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What happened to one player while the computer played for them. It is read from the frames the match recorder
 * already keeps, so it always agrees with the replay of the match.
 */
public record ReturnSummary(String player, PlayerColor color, AiLevel substitute, int turns, int moves,
                            int correctAnswers, int wrongAnswers, Map<SurpriseOutcome, Integer> surprises,
                            int piecesLost, int pushedBack, int piecesCaptured, int opponentsPushed, int reachedHome,
                            int homeNow, int castleNow, int place) {

    public ReturnSummary {
        surprises = java.util.Collections.unmodifiableMap(surprises.isEmpty()
                ? new EnumMap<>(SurpriseOutcome.class) : new EnumMap<>(surprises));
    }

    /** False when the player came back before anything touched them: the summary then says that nothing changed. */
    public boolean hasNews() {
        return turns + moves + correctAnswers + wrongAnswers + piecesLost + pushedBack + piecesCaptured
                + opponentsPushed + reachedHome > 0
                || !surprises.isEmpty();
    }

    /**
     * @param frames every frame of the match so far
     * @param from   how many frames there were when the player left (at least 1: the start frame)
     */
    public static ReturnSummary of(GameSession game, PlayerColor color, AiLevel substitute,
                                   List<Replay.Frame> frames, int from) {
        Player player = game.findPlayer(color);
        int seat = game.players().indexOf(player);
        int moves = 0, correct = 0, wrong = 0, lost = 0, pushed = 0, captured = 0, opponentsPushed = 0;
        var surprises = new EnumMap<SurpriseOutcome, Integer>(SurpriseOutcome.class);
        Set<Integer> turns = new HashSet<>();

        for (int i = from; i < frames.size(); i++) {
            var frame = frames.get(i);
            boolean own = frame.currentPlayer() == seat;
            switch (frame.kind()) {
                // A third six cancels the roll and passes the turn at once, so that frame shows the next player.
                case ROLL -> {
                    if (own && frame.phase() != GameSession.Phase.ROLL && ownsTurn(frames, i, seat)) turns.add(frame.turn());
                }
                case MOVE -> { if (own) moves++; }
                case QUESTION -> {
                    if (own && frame.answer() != null) { if (frame.answer().correct()) correct++; else wrong++; }
                }
                case SURPRISE -> { if (own && frame.surprise() != null) surprises.merge(frame.surprise(), 1, Integer::sum); }
                default -> { }
            }
            for (var motion : frame.motions()) {
                boolean mine = motion.piece() / 4 == seat;
                boolean pushedByEffect = frame.kind() == Replay.Kind.OPPONENT;   // its current player only chose the piece
                if (motion.captured()) {
                    if (mine) lost++;
                    else if (own && !pushedByEffect) captured++;
                } else if (pushedByEffect) {
                    if (mine) pushed++;
                    else if (own) opponentsPushed++;
                }
            }
        }

        var before = frames.get(from - 1).positions();
        int last = game.board().path(color).size() - 1, home = 0;
        for (Piece piece : player.pieces()) {
            if (piece.state() == Piece.State.FINISHED && before.get(seat * 4 + piece.number()) != last) home++;
        }
        return new ReturnSummary(player.name(), color, substitute, turns.size(), moves, correct, wrong, surprises,
                lost, pushed, captured, opponentsPushed, home, (int) player.finishedCount(), (int) player.castleCount(),
                game.ranking().indexOf(color) + 1);
    }

    /** The first frame of a turn shows whose turn it is; later ones can show a player inside a surprise effect. */
    private static boolean ownsTurn(List<Replay.Frame> frames, int index, int seat) {
        int turn = frames.get(index).turn(), first = index;
        while (first > 0 && frames.get(first - 1).turn() == turn) first--;
        return frames.get(first).currentPlayer() == seat;
    }
}
