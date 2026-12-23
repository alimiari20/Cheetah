package model;

import java.util.*;
import java.util.concurrent.TimeUnit;

/** Captures state at controller action boundaries, after the engine resolves the real outcome. */
public final class ReplayRecorder {
    private final GameSession game;
    private final List<Replay.Participant> players;
    private final List<Replay.Frame> frames = new ArrayList<>();
    private final List<String> messages = new ArrayList<>();
    private final long started = System.nanoTime();

    public ReplayRecorder(GameSession game, Map<PlayerColor,AiLevel> controls) {
        this(game,controls,List.of());
    }

    public ReplayRecorder(GameSession game, Map<PlayerColor,AiLevel> controls, List<String> openingRolls) {
        this.game = game;
        players = game.players().stream().map(p -> new Replay.Participant(p.name(), p.color(),
                controls.getOrDefault(p.color(), AiLevel.HUMAN))).toList();
        messages.addAll(openingRolls);
        messages.add(game.status());
        game.observeReplay(messages::add);
        record(Replay.Kind.START);
    }

    public void record(Replay.Kind kind) { record(kind, game.dice(), null, null, null, 0); }
    public void roll(DiceRoll actual) { record(Replay.Kind.ROLL, actual, null, null, null, 0); }
    /** Everything recorded so far, oldest first. */
    public List<Replay.Frame> frames() { return Collections.unmodifiableList(frames); }
    public void note(String message) { messages.add(message); }

    public void record(Replay.Kind kind, CaptureMove capture, Replay.Answer answer,
                       SurpriseOutcome surprise, int opponentDie) {
        record(kind, game.dice(), capture, answer, surprise, opponentDie);
    }

    private void record(Replay.Kind kind, DiceRoll dice, CaptureMove capture, Replay.Answer answer,
                        SurpriseOutcome surprise, int opponentDie) {
        var positions = piecePositions();
        List<Replay.Motion> motions = buildMotions(positions, capture, surprise);
        var blocks = trackDoubleBlockChanges();
        frames.add(new Replay.Frame(kind, TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started),
                game.turn(), game.currentIndex(), game.phase(), dice, game.pendingExtraRolls(), game.isUltraNextRoll(),
                game.consecutiveSixes(), positions, game.ranking(), List.copyOf(blocks), messages, motions, answer,
                surprise, opponentDie));
        messages.clear();
    }

    /**
     * Path index of every piece (-1 in the castle), player by player and piece by piece.
     * {@link Replay#piece} uses the same order to find a piece from its position in this list.
     */
    private List<Integer> piecePositions() {
        // List.of gives a list that Replay.Frame keeps as it is, instead of copying it once more.
        int count = 0;
        for (Player player : game.players()) count += player.pieces().size();
        Integer[] positions = new Integer[count];
        int next = 0;
        for (Player player : game.players()) {
            for (Piece piece : player.pieces()) positions[next++] = piece.pathIndex();
        }
        return List.of(positions);
    }

    /**
     * Collects every double block on the board, in sorted order, and notes each block that formed or
     * cleared since the previous frame. The notes go into the frame about to be recorded.
     */
    private SortedSet<String> trackDoubleBlockChanges() {
        var blocks = currentDoubleBlocks();
        if (!frames.isEmpty()) {
            var priorBlocks = frames.get(frames.size()-1).doubleBlocks();
            for (String block : blocks) if (!priorBlocks.contains(block)) note("Double Block formed: " + block);
            for (String block : priorBlocks) if (!blocks.contains(block)) note("Double Block cleared: " + block);
        }
        return blocks;
    }

    /**
     * Every square held by a double block of any player, in sorted order. A player's own blocks
     * are the opponent blocks seen by each of the other players.
     */
    private SortedSet<String> currentDoubleBlocks() {
        var blocks = new TreeSet<String>();
        for (var player : game.players()) blocks.addAll(GameEngine.opponentDoubleBlocks(game, player.color()));
        return blocks;
    }

    /**
     * One motion per piece whose position differs from the previous frame, in piece order.
     * The first frame has nothing to compare against, so it has no motions.
     */
    private List<Replay.Motion> buildMotions(List<Integer> positions, CaptureMove capture,
                                             SurpriseOutcome surprise) {
        if (frames.isEmpty()) return List.of();
        List<Replay.Motion> motions = new ArrayList<>();
        List<Integer> before = frames.get(frames.size()-1).positions();
        for (int i=0; i<positions.size(); i++) {
            int from = before.get(i), to = positions.get(i);
            if (from == to) continue;
            Piece piece = Replay.piece(game, i);
            boolean captured = capture != null && capture.victims().contains(piece);
            boolean jump = surprise == SurpriseOutcome.DIRECT_FINISH;
            motions.add(new Replay.Motion(i, route(piece, from, to, jump), captured));
        }
        return motions;
    }

    private List<String> route(Piece piece, int from, int to, boolean jump) {
        if (from < 0 || to < 0 || jump) return endpointsOnly(piece, from, to);
        var path = piece.route(game.board());
        int step = Integer.compare(to, from);
        var result = new ArrayList<String>();
        for (int i=from; ; i+=step) {
            result.add(path.get(i));
            if (i == to) return result;
        }
    }

    /**
     * A move into or out of the castle (position -1), or a direct jump: the animation goes straight
     * from the first square to the last, so the route holds only those two.
     */
    private List<String> endpointsOnly(Piece piece, int from, int to) {
        var board = game.board();
        var path = piece.route(board);
        String castle = board.castleSlot(piece.color(), piece.number());
        return List.of(from < 0 ? castle : path.get(from), to < 0 ? castle : path.get(to));
    }

    public Replay complete() {
        if (game.phase() != GameSession.Phase.FINISHED) throw new IllegalStateException("Game is not complete");
        record(Replay.Kind.FINISH);
        game.observeReplay(null);
        return new Replay(game.board(), players, frames);
    }
}
