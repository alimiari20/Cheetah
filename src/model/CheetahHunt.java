package model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The cheetah of the team mode "everyone against the cheetah". The computer moves it on the shared squares,
 * in either direction, once after every round. Where it will go is decided a round ahead, so the players see it
 * and every one of them has a turn before it runs. A match without this object is an ordinary match.
 */
public final class CheetahHunt {

    private static final int TRAIL_LENGTH = 12;

    /** One run on the board: the squares from start to end (both included) and the heroes caught at its end. */
    public record Run(List<String> route, List<String> caught) {
        public Run {
            route = List.copyOf(route);
            caught = List.copyOf(caught);
        }
    }

    private final Board board;
    private final Random random;
    private final Map<String, Set<String>> neighbours;
    private final Deque<String> trail = new ArrayDeque<>();     // the squares behind it, newest first
    private String square;
    private List<String> plan = List.of();
    private int caught;
    private Run lastRun;

    CheetahHunt(Board board, Random random) {
        this.board = Objects.requireNonNull(board);
        this.random = Objects.requireNonNull(random);
        neighbours = sharedTrack(board);
        square = farthestFromTheStarts();
    }

    /** The square it stands on now. */
    public String square() { return square; }
    /** The squares of its next run, without the one it stands on; empty when it will stay where it is. */
    public List<String> plan() { return plan; }
    /** Where its next run ends, or null when it will stay where it is. */
    public String target() { return plan.isEmpty() ? null : plan.get(plan.size() - 1); }
    public int caught() { return caught; }
    /** The hearts of the whole team at the start: every caught hero costs one. Change them here for each board. */
    public static int lives(Difficulty difficulty) {
        return switch (difficulty) {
            case EASY -> 12;
            case MEDIUM -> 12;
            case HARD -> 8;
        };
    }
    public int lives() { return lives(board.difficulty()); }
    public int livesLeft() { return Math.max(0, lives() - caught); }
    /** The cheetah wins when the team has no heart left. */
    public boolean hasWon() { return livesLeft() == 0; }
    /** The newest run, also a run backward; null before the first one. */
    public Run lastRun() { return lastRun; }

    /** How many squares it runs. The Medium board is crowded, so it is not faster there than on Easy. */
    static int speed(Difficulty difficulty) {
        return switch (difficulty) {
            case EASY -> 2;
            case MEDIUM -> 2;
            case HARD -> 4;
        };
    }

    /** Alone on a square that does not protect: only such a hero can be caught. */
    static boolean isExposed(GameSession session, Piece piece) {
        if (piece.state() != Piece.State.TRACK) return false;
        String at = piece.squareId(session.board());
        return !session.board().isSafe(at) && heroesOn(session, at).size() == 1;
    }

    static List<Piece> heroesOn(GameSession session, String square) {
        List<Piece> heroes = new ArrayList<>();
        for (Player player : session.players()) {
            for (Piece piece : player.pieces()) {
                if (piece.state() == Piece.State.TRACK && square.equals(piece.squareId(session.board()))) heroes.add(piece);
            }
        }
        return heroes;
    }

    /** A hero in danger: {@code target} when it is caught after this round if it stays alone where it is. */
    public record Danger(String pieceId, boolean target) {}

    /** The heroes of one player that the cheetah can catch: alone, not protected, and within one run of it. */
    public List<Danger> dangers(GameSession session, PlayerColor color) {
        Set<String> blocks = GameEngine.opponentDoubleBlocks(session, null);
        List<String> way = beforeBlock(plan, blocks);
        String end = way.isEmpty() ? square : way.get(way.size() - 1);
        Map<String, List<String>> open = routes(blocks);
        List<Danger> found = new ArrayList<>();
        for (Piece piece : session.findPlayer(color).pieces()) {
            if (!isExposed(session, piece)) continue;
            String at = piece.squareId(board);
            List<String> route = open.get(at);
            if (at.equals(end)) found.add(new Danger(piece.id(), true));
            else if (route != null && route.size() <= speed(board.difficulty())) found.add(new Danger(piece.id(), false));
        }
        return found;
    }

    /** Decides the next run from the board as it is now. */
    void planNextRun(GameSession session) {
        plan = List.of();
        Set<String> blocks = GameEngine.opponentDoubleBlocks(session, null);
        int steps = speed(board.difficulty());
        Map<String, List<String>> open = routes(blocks);
        List<Piece> exposed = new ArrayList<>(), others = new ArrayList<>();
        for (Player player : session.players()) for (Piece piece : player.pieces()) {
            if (isExposed(session, piece)) exposed.add(piece);
            else if (piece.state() == Piece.State.TRACK) others.add(piece);
        }
        List<Piece> inReach = exposed.stream().filter(piece -> {
            List<String> route = open.get(piece.squareId(board));
            return route != null && !route.isEmpty() && route.size() <= steps;
        }).toList();
        if (!inReach.isEmpty()) {
            Piece prey = board.difficulty() == Difficulty.EASY ? inReach.get(random.nextInt(inReach.size()))
                    : inReach.stream().max(Comparator.comparingInt(Piece::pathIndex)
                            .thenComparing(Piece::id)).orElseThrow();
            plan = open.get(prey.squareId(board));
            return;
        }
        // Nobody in reach: come closer. A block in the way is reached, but not passed.
        List<String> way = shortest(exposed, open);
        if (way == null) way = shortest(exposed, routes(Set.of()));
        if (way == null) {                                      // everybody is protected: wait next to them
            way = shortest(others, routes(Set.of()));
            if (way != null) way = way.subList(0, Math.max(0, way.size() - 1));
        }
        if (way != null) plan = List.copyOf(beforeBlock(way.subList(0, Math.min(steps, way.size())), blocks));
    }

    private List<String> shortest(List<Piece> heroes, Map<String, List<String>> routes) {
        return heroes.stream().map(piece -> routes.get(piece.squareId(board)))
                .filter(route -> route != null && !route.isEmpty())
                .min(Comparator.<List<String>>comparingInt(List::size)
                        .thenComparing(route -> route.get(route.size() - 1))).orElse(null);
    }

    /** Runs the announced squares, stops before a double block, and sends the hero caught at the end to its castle. */
    Run run(GameSession session) {
        List<String> steps = beforeBlock(plan, GameEngine.opponentDoubleBlocks(session, null));
        List<String> route = new ArrayList<>(List.of(square));
        for (String step : steps) {
            trail.addFirst(square);
            square = step;
            route.add(step);
        }
        while (trail.size() > TRAIL_LENGTH) trail.removeLast();
        List<String> victims = new ArrayList<>();
        for (Piece piece : heroesOn(session, square)) {
            if (!isExposed(session, piece)) continue;
            piece.returnCastle();
            victims.add(piece.id());
            caught++;
        }
        lastRun = new Run(route, victims);
        return lastRun;
    }

    /** Goes back the way it came, without catching anybody, and stops before a double block. */
    int goBack(GameSession session, int steps) {
        Set<String> blocks = GameEngine.opponentDoubleBlocks(session, null);
        List<String> route = new ArrayList<>(List.of(square));
        while (route.size() <= steps && !trail.isEmpty() && !blocks.contains(trail.peekFirst())) {
            square = trail.removeFirst();
            route.add(square);
        }
        lastRun = new Run(route, List.of());
        planNextRun(session);
        return route.size() - 1;
    }


    private static List<String> beforeBlock(List<String> route, Set<String> blocks) {
        for (int i = 0; i < route.size(); i++) if (blocks.contains(route.get(i))) return List.copyOf(route.subList(0, i));
        return List.copyOf(route);
    }

    /** The shortest route from the cheetah to every square it can reach without entering a blocked one. */
    private Map<String, List<String>> routes(Set<String> blocked) {
        Map<String, List<String>> found = new HashMap<>();
        Deque<String> queue = new ArrayDeque<>(List.of(square));
        found.put(square, List.of());
        while (!queue.isEmpty()) {
            String from = queue.removeFirst();
            for (String to : neighbours.get(from)) {
                if (found.containsKey(to) || blocked.contains(to)) continue;
                List<String> route = new ArrayList<>(found.get(from));
                route.add(to);
                found.put(to, List.copyOf(route));
                queue.addLast(to);
            }
        }
        return found;
    }

    /** The shared squares and the ones beside them on any player's path. Home paths belong to their players only. */
    private static Map<String, Set<String>> sharedTrack(Board board) {
        Set<String> homes = new HashSet<>();
        for (PlayerColor color : PlayerColor.values()) homes.addAll(board.home(color));
        Map<String, Set<String>> track = new TreeMap<>();
        for (PlayerColor color : PlayerColor.values()) {
            String before = null;
            for (String at : board.path(color)) {
                if (homes.contains(at)) break;
                track.computeIfAbsent(at, key -> new TreeSet<>());
                if (before != null) {
                    track.get(before).add(at);
                    track.get(at).add(before);
                }
                before = at;
            }
        }
        return track;
    }

    /** Fair for everybody: an ordinary square as far as possible from all the start squares. */
    private String farthestFromTheStarts() {
        Map<String, Integer> distance = new HashMap<>();
        Deque<String> queue = new ArrayDeque<>();
        for (PlayerColor color : PlayerColor.values()) {
            distance.put(board.start(color), 0);
            queue.add(board.start(color));
        }
        while (!queue.isEmpty()) {
            String from = queue.removeFirst();
            for (String to : neighbours.get(from)) {
                if (distance.putIfAbsent(to, distance.get(from) + 1) == null) queue.addLast(to);
            }
        }
        return neighbours.keySet().stream().filter(at -> !board.isSafe(at))
                .max(Comparator.comparingInt(distance::get)).orElseThrow();
    }
}
