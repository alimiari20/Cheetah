package model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The computer plays whole matches of "everyone vs the cheetah" by itself, 120 for every board and team size.
 * After every action the rules are checked again from the positions of the heroes, without asking the cheetah
 * code for its opinion. A failure names the seed, so the same match can be played again.
 */
class CheetahSimulationTest {
    /** The mutation test repeats this class for every change, so it asks for fewer matches. */
    private static final int MATCHES = Integer.getInteger("cheetah.simulation.matches", 120);
    private static final int ACTION_LIMIT = 60_000;
    private static final Map<String, Long> TOTALS = Collections.synchronizedMap(new java.util.TreeMap<>());

    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest(name = "{0}, {1} players")
    @CsvSource({"EASY,2", "EASY,3", "EASY,4", "MEDIUM,2", "MEDIUM,3", "MEDIUM,4", "HARD,2", "HARD,3", "HARD,4"})
    void everyMatchFollowsTheRulesAndEnds(Difficulty difficulty, int players) {
        for (int trial = 0; trial < MATCHES; trial++) {
            long seed = 140_000L + difficulty.ordinal() * 10_000L + players * 1_000L + trial;
            new Match(difficulty, players, trial, seed).play();
        }
    }

    @AfterAll
    static void report() {
        System.out.println("Cheetah simulation: " + TOTALS);
        if (MATCHES < 120) return;
        for (String seen : List.of("caught", "team wins", "cheetah wins", "protected at the end of a run",
                "stopped by a block", "went back", "questions", "surprises", "skipped turns")) {
            assertTrue(TOTALS.getOrDefault(seen, 0L) > 0, "never happened: " + seen);
        }
    }

    private static void count(String what, long amount) { TOTALS.merge(what, amount, Long::sum); }

    /** Where a hero stands; index -1 is the castle. */
    private record Spot(PlayerColor color, int index, String square, Piece.State state) {}

    private final class Match {
        private final long seed;
        private final Random random;
        private final GameSession game;
        private final Board board;
        private final CheetahHunt cheetah;
        private final int speed;
        private final int hearts;
        private final List<AiLevel> levels = new ArrayList<>();
        private final Set<String> homes = new HashSet<>();
        private final Set<PlayerColor> hadATurn = EnumSet.noneOf(PlayerColor.class);
        private int catches;

        Match(Difficulty difficulty, int players, int trial, long seed) {
            this.seed = seed;
            random = new Random(seed);
            List<PlayerColor> colors = new ArrayList<>(List.of(PlayerColor.values()));
            Collections.shuffle(colors, random);
            game = engine.startNewGame(difficulty, List.of("A", "B", "C", "D").subList(0, players),
                    trial % players, colors.subList(0, players), random);
            GameEngine.releaseCheetah(game, new Random(seed + 1));
            board = game.board();
            cheetah = game.cheetah();
            // The published rules: 2 squares on Easy and Medium, 4 on Hard; 12, 12 and 8 hearts.
            speed = difficulty == Difficulty.HARD ? 4 : 2;
            hearts = difficulty == Difficulty.HARD ? 8 : 12;
            for (PlayerColor color : PlayerColor.values()) homes.addAll(board.home(color));
            List<AiLevel> all = List.of(AiLevel.EASY, AiLevel.MEDIUM, AiLevel.HARD);
            for (int i = 0; i < players; i++) levels.add(all.get(trial % 4 == 3 ? i % 3 : trial % 4));
        }

        void play() {
            int actions = 0;
            while (game.phase() != GameSession.Phase.FINISHED) {
                check(++actions < ACTION_LIMIT, "the match does not end");
                if (game.phase() == GameSession.Phase.ROLL) {
                    hadATurn.add(game.current().color());
                    observe(() -> engine.roll(game, random), null);
                    count("rolls", 1);
                } else if (game.legalPieceIds().isEmpty()) observe(() -> engine.pass(game), null);
                else move();
            }
            boolean allHome = game.players().stream().flatMap(p -> p.pieces().stream())
                    .allMatch(piece -> piece.state() == Piece.State.FINISHED);
            check(allHome != (catches >= hearts), "a match has one result: everybody Home, or no heart left");
            check(cheetah.hasWon() == !allHome, "the announced winner is wrong");
            check(game.legalPieceIds().isEmpty() && game.pendingExtraRolls() == 0, "something is left to do after the end");
            count(allHome ? "team wins" : "cheetah wins", 1);
            count("matches", 1);
        }

        private void move() {
            Set<String> legal = Set.copyOf(game.legalPieceIds());
            String id = AiMoveStrategy.forLevel(levels.get(game.currentIndex())).choose(engine, game, random);
            check(legal.contains(id), "the computer chose an illegal hero");
            check(game.findPiece(id).color() == game.current().color(), "the computer moved a teammate's hero");
            observe(() -> assertEquals(List.of(), engine.move(game, id).captures()), id);
            count("moves", 1);
            Piece piece = game.findPiece(id);
            for (String last = null; game.phase() != GameSession.Phase.FINISHED && piece.state() == Piece.State.TRACK;) {
                String square = piece.squareId(board);
                if (square.equals(last)) break;
                last = square;
                String symbol = String.valueOf(board.cell(square).symbol());
                if (symbol.equals("question")) question(id);
                else if (symbol.equals("surprise")) {
                    count("surprises", 1);
                    SurpriseOutcome outcome = SurpriseOutcome.draw(random);
                    if (outcome == SurpriseOutcome.OPPONENT_BACKWARD) { goBack(id); break; }
                    observe(() -> engine.applySurprise(game, id, outcome, random), id);
                } else break;
            }
            if (game.phase() != GameSession.Phase.FINISHED) observe(() -> engine.completeMove(game), null);
        }

        private void question(String id) {
            Question question = new Question("q", engine.questionLandingDifficulty(game, id), "c", "p",
                    List.of("a", "b", "c", "d"), 0, "r");
            var pending = engine.beginQuestion(game, id, question);
            game.submitAnswer(pending, random.nextBoolean() ? 0 : 1);
            observe(() -> engine.applyPendingQuestion(game, id, pending), id);
            count("questions", 1);
        }

        /** The surprise that sends the cheetah back: it returns on its own trail and catches nobody. */
        private void goBack(String id) {
            var before = positions();
            String from = cheetah.square();
            int die = random.nextInt(6) + 1;
            engine.pushCheetahBack(game, id, die);
            check(before.equals(positions()), "a hero moved when the cheetah went back");
            List<String> route = cheetah.lastRun().route();
            check(route.get(0).equals(from) && route.get(route.size() - 1).equals(cheetah.square()), "wrong way back");
            check(route.size() - 1 <= OpponentBackwardCommand.backwardDistance(die), "it went back too far");
            check(cheetah.lastRun().caught().isEmpty(), "it caught somebody on the way back");
            checkRoute(route, blocks(before));
            if (route.size() > 1) count("went back", 1);
            checkBoard();
        }

        /** Performs one action. Only {@code mover} may change its place, and every catch must follow the rules. */
        private void observe(Runnable action, String mover) {
            var before = positions();
            List<String> plan = cheetah.plan();
            CheetahHunt.Run old = cheetah.lastRun();
            String from = cheetah.square();
            Set<PlayerColor> waiting = skipping();
            int actor = game.current().color().ordinal();
            action.run();
            var after = positions();
            Set<String> changed = before.keySet().stream().filter(id -> !before.get(id).equals(after.get(id)))
                    .collect(Collectors.toCollection(HashSet::new));
            // A lost turn is used up too. Those before the seat that opens the round still belong to this round.
            Set<PlayerColor> nextRound = EnumSet.noneOf(PlayerColor.class);
            waiting.removeAll(skipping());
            count("skipped turns", waiting.size());
            boolean opened = false;
            for (int i = 1; i <= 4; i++) {
                PlayerColor color = PlayerColor.values()[(actor + i) % 4];
                opened |= color == game.players().get(0).color();
                if (waiting.contains(color)) (opened ? nextRound : hadATurn).add(color);
            }
            if (cheetah.lastRun() == old) {
                check(from.equals(cheetah.square()), "the cheetah moved outside its run");
                changed.remove(mover);
                check(changed.isEmpty(), "teammates moved: " + changed);
            } else {
                check(mover == null, "the cheetah ran before the move was completed");
                checkRun(from, plan, cheetah.lastRun(), before, after, changed);
            }
            hadATurn.addAll(nextRound);
            checkBoard();
        }

        private void checkRun(String from, List<String> plan, CheetahHunt.Run run, Map<String, Spot> before,
                Map<String, Spot> after, Set<String> changed) {
            for (Player player : game.players()) {
                boolean finished = player.pieces().stream().allMatch(p -> p.state() == Piece.State.FINISHED);
                check(finished || hadATurn.contains(player.color()), player.color() + " had no turn before the run");
            }
            hadATurn.clear();
            Set<String> blocks = blocks(before);
            List<String> steps = run.route().subList(1, run.route().size());
            check(run.route().get(0).equals(from), "the run starts somewhere else");
            check(steps.size() <= speed, "it ran " + steps.size() + " squares");
            check(plan.subList(0, Math.min(steps.size(), plan.size())).equals(steps), "it did not run as announced");
            if (steps.size() < plan.size()) {
                check(blocks.contains(plan.get(steps.size())), "it stopped early without a double block");
                count("stopped by a block", 1);
            }
            checkRoute(run.route(), blocks);
            String end = run.route().get(run.route().size() - 1);
            check(end.equals(cheetah.square()), "it stands somewhere else");
            List<String> there = before.entrySet().stream().filter(e -> e.getValue().state() == Piece.State.TRACK
                    && end.equals(e.getValue().square())).map(Map.Entry::getKey).toList();
            boolean alone = there.size() == 1 && !protects(end);
            Set<String> expected = alone ? Set.copyOf(there) : Set.of();
            check(expected.equals(Set.copyOf(run.caught())), "caught " + run.caught() + ", expected " + expected);
            check(expected.equals(changed), "heroes moved during the run: " + changed);
            for (String id : expected) check(after.get(id).index() == -1, id + " did not return to its castle");
            if (!there.isEmpty() && !alone) count("protected at the end of a run", 1);
            catches += expected.size();
            count("caught", expected.size());
            count("runs", 1);
        }

        /** Neighbouring squares only, never a home path and never a double block. */
        private void checkRoute(List<String> route, Set<String> blocks) {
            for (int i = 1; i < route.size(); i++) {
                String a = route.get(i - 1), b = route.get(i);
                boolean beside = false;
                for (PlayerColor color : PlayerColor.values()) {
                    int at = board.path(color).indexOf(a), to = board.path(color).indexOf(b);
                    beside |= at >= 0 && to >= 0 && Math.abs(at - to) == 1;
                }
                check(beside, "it jumped from " + a + " to " + b);
                check(!homes.contains(b), "it entered a home path");
                check(!blocks.contains(b), "it passed a double block");
            }
        }

        private Set<PlayerColor> skipping() {
            Set<PlayerColor> colors = EnumSet.noneOf(PlayerColor.class);
            for (Player player : game.players()) if (game.hasSkippedTurn(player.color())) colors.add(player.color());
            return colors;
        }

        private void checkBoard() {
            check(cheetah.caught() == catches, "the number of catches is wrong");
            check(cheetah.livesLeft() == Math.max(0, hearts - catches), "the hearts are wrong");
            check(cheetah.plan().size() <= speed, "the announced run is too long");
            check(catches < hearts || game.phase() == GameSession.Phase.FINISHED, "the match goes on without hearts");
        }

        private boolean protects(String square) {
            String symbol = String.valueOf(board.cell(square).symbol());
            boolean start = false;
            for (PlayerColor color : PlayerColor.values()) start |= square.equals(board.start(color));
            return start || symbol.equals("star") || symbol.equals("surprise");
        }

        /** Two heroes of one colour on one square. */
        private Set<String> blocks(Map<String, Spot> heroes) {
            Set<String> once = new HashSet<>(), blocks = new HashSet<>();
            for (Spot spot : heroes.values()) {
                if (spot.state() != Piece.State.TRACK && spot.state() != Piece.State.HOME) continue;
                if (!once.add(spot.color() + spot.square())) blocks.add(spot.square());
            }
            return blocks;
        }

        private Map<String, Spot> positions() {
            Map<String, Spot> spots = new HashMap<>();
            for (Player player : game.players()) for (Piece piece : player.pieces()) {
                spots.put(piece.id(), new Spot(piece.color(), piece.pathIndex(), piece.squareId(board), piece.state()));
            }
            return spots;
        }

        private void check(boolean ok, String message) {
            if (!ok) fail(board.difficulty() + ", " + game.players().size() + " players, seed " + seed + ": " + message
                    + "\n" + game.events().subList(Math.max(0, game.events().size() - 6), game.events().size()));
        }
    }
}
