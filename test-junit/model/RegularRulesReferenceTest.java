package model;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Regular Ludo against a second, separate description of its rules: in thousands of random positions the engine and
 * the computer player must agree with it. A failure names the trial, so the same position can be built again.
 */
class RegularRulesReferenceTest {
    private static final int POSITIONS = 1200;
    private static final List<String> NAMES = List.of("Ana", "Ben", "Cid", "Dan");
    private final GameEngine engine = new GameEngine(new BoardRepository());

    /** The rules once more, written from the game instructions and not from the engine. */
    private static final class Rules {
        final GameSession game;
        final Board board;
        final DiceRoll dice;

        Rules(GameSession game) {
            this.game = game;
            board = game.board();
            dice = game.dice();
        }

        List<String> path(Piece hero) { return board.path(hero.color()); }
        int last(Piece hero) { return path(hero).size() - 1; }
        boolean onBoard(Piece hero) { return hero.pathIndex() >= 0 && hero.pathIndex() < last(hero); }
        boolean home(Piece hero, int at) { return at > last(hero) - board.home(hero.color()).size(); }
        boolean shared(Piece hero) { return onBoard(hero) && !home(hero, hero.pathIndex()); }
        String square(Piece hero) { return path(hero).get(hero.pathIndex()); }

        /** How many heroes of this player stand on the square. */
        int count(Player player, String square, Piece except) {
            int count = 0;
            for (Piece hero : player.pieces()) if (hero != except && onBoard(hero) && square(hero).equals(square)) count++;
            return count;
        }

        /** Two heroes of another colour together close a square. */
        boolean closed(PlayerColor color, String square) {
            for (Player player : game.players()) if (player.color() != color && count(player, square, null) >= 2) return true;
            return false;
        }

        /** The special die counts only on the shared track. */
        int distance(Piece hero) { return home(hero, hero.pathIndex()) ? dice.regular() : dice.movement(); }

        /** How far this hero can walk before a closed square. */
        int free(Piece hero, int distance) {
            for (int k = 1; k <= distance; k++) if (closed(hero.color(), path(hero).get(hero.pathIndex() + k))) return k - 1;
            return distance;
        }

        GameEngine.MoveBlock reason(Piece hero, Set<String> legal) {
            if (legal.contains(hero.id())) return null;
            if (hero.pathIndex() == last(hero)) return GameEngine.MoveBlock.FINISHED;
            if (hero.pathIndex() == -1) {
                return dice.regular() == 6 ? GameEngine.MoveBlock.START_BLOCKED : GameEngine.MoveBlock.CASTLE_NEEDS_SIX;
            }
            if (distance(hero) == 0) return GameEngine.MoveBlock.NO_MOVEMENT;
            if (hero.pathIndex() + distance(hero) > last(hero)) return GameEngine.MoveBlock.EXACT_ROLL_HOME;
            return free(hero, distance(hero)) == 0 ? GameEngine.MoveBlock.BLOCK_AHEAD : GameEngine.MoveBlock.FULL_MOVE_FIRST;
        }

        /** Whole moves come first. A move cut short by a closed square is allowed only when no hero on the board has one. */
        Set<String> legal() {
            Set<String> exits = new HashSet<>(), whole = new HashSet<>(), cut = new HashSet<>();
            for (Piece hero : game.current().pieces()) {
                if (hero.pathIndex() == -1) {
                    if (dice.regular() == 6 && !closed(hero.color(), board.start(hero.color()))) exits.add(hero.id());
                } else if (onBoard(hero) && distance(hero) > 0 && hero.pathIndex() + distance(hero) <= last(hero)) {
                    int free = free(hero, distance(hero));
                    if (free == distance(hero)) whole.add(hero.id()); else if (free > 0) cut.add(hero.id());
                }
            }
            Set<String> legal = new HashSet<>(exits);
            legal.addAll(whole.isEmpty() ? cut : whole);
            return legal;
        }

        int landing(Piece hero) { return hero.pathIndex() == -1 ? 0 : hero.pathIndex() + free(hero, distance(hero)); }

        /** Every single enemy on an unprotected square. Nobody is captured in the team mode. */
        List<Piece> captured(Piece hero, int at) {
            String square = path(hero).get(at);
            List<Piece> captured = new ArrayList<>();
            if (game.cheetah() != null || at == last(hero) || board.isSafe(square)) return captured;
            for (Player player : game.players()) {
                if (player.color() == hero.color() || count(player, square, null) != 1) continue;
                for (Piece other : player.pieces()) if (onBoard(other) && square(other).equals(square)) captured.add(other);
            }
            return captured;
        }

        /** Where a hero stands after a reward or a penalty: it stops at the start, at Home and before a closed square. */
        int shifted(Piece hero, int distance) {
            int at = hero.pathIndex(), direction = Integer.signum(distance);
            if (at + distance > last(hero)) return at;
            for (int k = 0; k < Math.abs(distance); k++) {
                int next = at + direction;
                if (next < 0 || closed(hero.color(), path(hero).get(next))) break;
                at = next;
            }
            return at;
        }

        /** What the computer player likes about moving this hero. */
        double value(Piece hero, boolean hard) {
            int from = hero.pathIndex(), to = landing(hero);
            if (to == last(hero)) return 120;
            String square = path(hero).get(to);
            boolean home = home(hero, to), safe = board.isSafe(square);
            double value = 1.3 * (to - from) + .27 * to + (from == -1 ? 16 : 0) + (safe ? 10 : 0) + (home ? 10 : 0);
            if (hard && home && last(hero) - to <= 6) value += 14 - (last(hero) - to);
            if (game.cheetah() != null) {
                String danger = game.cheetah().target();
                List<Piece> here = shared(hero) ? together(square(hero)) : List.of();
                if (here.size() == 1 && !board.isSafe(square(hero)) && square(hero).equals(danger)) value += 55;
                if (safe) return value;
                if (!together(square).isEmpty()) return value + 10;
                return square.equals(danger) ? value - 55 : value;
            }
            int company = count(game.current(), square, hero);
            if (hard && company == 1) value += 14;
            if (hard && company > 1) value -= 4;
            if (safe || company > 0) return value;
            for (Player enemy : game.players()) {
                if (enemy.color() == hero.color()) continue;
                if (count(enemy, square, null) == 1) value += 30;
                value -= hard ? 55 * risk(enemy, square) : reaches(enemy, square).stream().anyMatch(d -> d <= 6) ? 4 : 0;
            }
            return value;
        }

        List<Piece> together(String square) {
            List<Piece> heroes = new ArrayList<>();
            for (Player player : game.players()) for (Piece hero : player.pieces()) {
                if (shared(hero) && square(hero).equals(square)) heroes.add(hero);
            }
            return heroes;
        }

        /** The distances from which this enemy can walk to the square. */
        Set<Integer> reaches(Player enemy, String square) {
            Set<Integer> distances = new HashSet<>();
            for (Piece hero : enemy.pieces()) {
                if (!shared(hero)) continue;
                int distance = path(hero).indexOf(square) - hero.pathIndex();
                if (path(hero).contains(square) && distance > 0 && free(hero, distance) == distance) distances.add(distance);
            }
            return distances;
        }

        /** The part of all the dice results that brings this enemy to the square. */
        double risk(Player enemy, String square) {
            Set<Integer> distances = reaches(enemy, square);
            List<Integer> results = new ArrayList<>();
            int special = switch (game.difficulty()) { case EASY -> 0; case MEDIUM -> 3; case HARD -> 6; };
            for (int die = 1; die <= 6; die++) {
                if (special == 0) results.add(die);
                for (int face = 1; face <= special; face++) results.add(die * (face - 1));
            }
            return (double) results.stream().filter(distances::contains).count() / results.size();
        }
    }

    /** A random position. Most heroes stand close together, because that is where the rules meet. */
    private GameSession position(Difficulty difficulty, Random random, boolean cheetah) {
        List<PlayerColor> colors = new ArrayList<>(List.of(PlayerColor.values()));
        Collections.shuffle(colors, random);
        int players = 2 + random.nextInt(3);
        GameSession game = engine.startNewGame(difficulty, NAMES.subList(0, players), 0, colors.subList(0, players), random);
        if (cheetah) GameEngine.releaseCheetah(game, random);
        Board board = game.board();
        List<String> ring = board.path(colors.get(0));
        int center = cheetah ? Math.max(0, ring.indexOf(game.cheetah().square()) - 4) : random.nextInt(ring.size() - 8);
        for (Player player : game.players()) for (Piece hero : player.pieces()) {
            List<String> path = board.path(player.color());
            int near = path.indexOf(ring.get(Math.min(ring.size() - 1, center + random.nextInt(12))));
            int at = switch (random.nextInt(10)) {
                case 0 -> -1;
                case 1 -> path.size() - 2 - random.nextInt(11);
                case 2 -> random.nextInt(path.size() - 1);
                case 3 -> path.size() - 1;
                case 4 -> 0;
                default -> near;
            };
            if (hero.number() == 3 && at == path.size() - 1) at = -1;          // nobody has finished yet
            if (at >= 0) hero.place(board, at);
        }
        // Sometimes two heroes of the next player close the start square of the first one.
        int start = board.path(colors.get(1)).indexOf(board.start(colors.get(0)));
        if (start > 0 && random.nextInt(6) == 0) {
            for (int i = 0; i < 2; i++) game.players().get(1).pieces().get(i).place(board, start);
        }
        if (cheetah) game.cheetah().planNextRun(game);
        return game;
    }

    private static Map<String, Integer> positions(GameSession game) {
        Map<String, Integer> at = new HashMap<>();
        for (Player player : game.players()) for (Piece hero : player.pieces()) at.put(hero.id(), hero.pathIndex());
        return at;
    }

    @ParameterizedTest
    @CsvSource({"EASY,false", "MEDIUM,false", "HARD,false", "EASY,true", "MEDIUM,true", "HARD,true"})
    void theEngineOffersTheMovesOfTheRulesAndPlaysThem(Difficulty difficulty, boolean cheetah) {
        Set<GameEngine.MoveBlock> reasons = new HashSet<>();
        int captures = 0, moves = 0;
        for (int trial = 0; trial < POSITIONS; trial++) {
            Random random = new Random(1_000_003L * trial + difficulty.ordinal());
            GameSession game = position(difficulty, random, cheetah);
            engine.roll(game, random);
            Rules rules = new Rules(game);
            Set<String> legal = rules.legal();
            assertEquals(legal, game.legalPieceIds(), "trial " + trial);
            for (Player player : game.players()) for (Piece hero : player.pieces()) {
                GameEngine.MoveBlock reason = player == game.current() ? rules.reason(hero, legal) : null;
                assertEquals(reason, GameEngine.moveBlock(game, hero), "trial " + trial + " " + hero.id());
                if (reason != null) reasons.add(reason);
                assertEquals(legal.contains(hero.id()) && hero.pathIndex() >= 0 ? rules.landing(hero) - hero.pathIndex() : 0,
                        GameEngine.legalStepsFor(game, hero));
            }
            if (legal.isEmpty()) continue;
            Piece hero = game.findPiece(new ArrayList<>(game.legalPieceIds()).get(random.nextInt(legal.size())));
            int landing = rules.landing(hero), from = hero.pathIndex();
            List<Piece> captured = from == -1 ? List.of() : rules.captured(hero, landing);
            Map<String, Integer> expected = positions(game);
            expected.put(hero.id(), landing);
            for (Piece other : captured) expected.put(other.id(), -1);
            List<String> names = captured.stream().map(p -> game.findPlayer(p.color()).name() + "'s " + (p.number() + 1)).toList();
            GameEngine.MoveFeedback move = engine.move(game, hero.id());
            assertEquals(expected, positions(game), "trial " + trial);
            assertEquals(names, move.captures());
            assertEquals(from == -1 ? 0 : landing - from, move.steps());
            assertEquals(landing == rules.last(hero), move.finished());
            captures += captured.size();
            moves++;
        }
        assertTrue(moves > 100);
        assertEquals(cheetah, captures == 0);
        if (difficulty != Difficulty.EASY) assertEquals(Set.of(GameEngine.MoveBlock.values()), reasons);
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void rewardsAndPenaltiesStopWhereTheRulesSay(Difficulty difficulty) {
        int moved = 0, captures = 0;
        for (int trial = 0; trial < POSITIONS * 2; trial++) {
            Random random = new Random(7_000_003L * trial + difficulty.ordinal());
            GameSession game = position(difficulty, random, false);
            Rules rules = new Rules(game);
            Piece hero = game.players().get(random.nextInt(game.players().size())).pieces().get(random.nextInt(4));
            int distance = random.nextInt(13) - 6, from = hero.pathIndex();
            Map<String, Integer> expected = positions(game);
            int to = rules.onBoard(hero) ? rules.shifted(hero, distance) : from;
            List<Piece> captured = to == from ? List.of() : rules.captured(hero, to);
            expected.put(hero.id(), to);
            for (Piece other : captured) expected.put(other.id(), -1);
            GameEngine.MoveFeedback move = engine.shiftPiece(game, hero, distance);
            assertEquals(expected, positions(game), "trial " + trial);
            assertEquals(to - from, move.steps());
            assertEquals(captured.size(), move.captures().size());
            assertEquals(!captured.isEmpty(), game.events().stream().anyMatch(event -> event.contains(" captured ")));
            if (to != from) {
                assertEquals("Shifted " + (to - from) + " squares", move.message());
                assertEquals(to == rules.last(hero), move.finished());
                moved++;
            }
            captures += captured.size();
        }
        assertTrue(moved > 200 && captures > 0);
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void opponentsThatCanGoTheWholeWayBackAreOfferedFirst(Difficulty difficulty) {
        int offered = 0;
        for (int trial = 0; trial < POSITIONS; trial++) {
            Random random = new Random(9_000_011L * trial + difficulty.ordinal());
            GameSession game = position(difficulty, random, false);
            Rules rules = new Rules(game);
            for (int die = 1; die <= 6; die++) {
                int distance = (die + 1) / 2;
                Set<String> whole = new HashSet<>(), part = new HashSet<>();
                for (Player player : game.players()) for (Piece hero : player.pieces()) {
                    if (player == game.current() || !rules.shared(hero)) continue;
                    int steps = hero.pathIndex() - rules.shifted(hero, -distance);
                    if (steps == distance) whole.add(hero.id()); else if (steps > 0) part.add(hero.id());
                }
                assertEquals(whole.isEmpty() ? part : whole, engine.eligibleOpponentBackwardTargets(game, die), "trial " + trial);
                offered += whole.size() + part.size();
            }
        }
        assertTrue(offered > 0);
    }

    @ParameterizedTest
    @CsvSource({"EASY,false", "MEDIUM,false", "HARD,false", "EASY,true", "MEDIUM,true", "HARD,true"})
    void theComputerMovesTheHeroWithTheMostValuableMove(Difficulty difficulty, boolean cheetah) {
        for (AiLevel level : List.of(AiLevel.MEDIUM, AiLevel.HARD)) {
            int choices = 0;
            for (int trial = 0; trial < POSITIONS * 2; trial++) {
                Random random = new Random(3_000_017L * trial + difficulty.ordinal());
                GameSession game = position(difficulty, random, cheetah);
                engine.roll(game, random);
                if (game.legalPieceIds().size() < 2) continue;
                Rules rules = new Rules(game);
                double best = game.legalPieceIds().stream()
                        .mapToDouble(id -> rules.value(game.findPiece(id), level == AiLevel.HARD)).max().orElseThrow();
                String choice = AiMoveStrategy.forLevel(level).choose(engine, game, random);
                assertEquals(best, rules.value(game.findPiece(choice), level == AiLevel.HARD), 1e-9, level + ", trial " + trial);
                choices++;
            }
            assertTrue(choices > 100);
        }
    }

    @ParameterizedTest
    @CsvSource({"EASY,EASY,0", "MEDIUM,EASY,65", "MEDIUM,MEDIUM,45", "MEDIUM,HARD,25", "HARD,EASY,90", "HARD,MEDIUM,75", "HARD,HARD,55"})
    void theComputerFindsAnAnswerThatRepeatsTheQuestionAsOftenAsItsLevelSays(AiLevel level, Difficulty question, int percent) {
        Random random = new Random(11);
        int[] chosen = new int[4];
        int draws = 20_000;
        for (int i = 0; i < draws; i++) {
            chosen[AiMoveStrategy.answer(level, question, "Which test uses real code for the parts?",
                    List.of("use a guess", "tests with real code", "code of the day", "the for"), random)]++;
        }
        double guess = (100 - percent) / 4.0;
        for (int i = 0; i < 4; i++) assertEquals(i == 1 ? percent + guess : guess, 100.0 * chosen[i] / draws, 1.5);
    }

    @ParameterizedTest
    @CsvSource({"alpha beta|gamma alpha|delta alpha|none here, 1;2", "for the|and for|the end|one two, 0;1;2;3"})
    void equallyGoodAnswersAreEquallyLikelyAndShortWordsDoNotCount(String choices, String candidates) {
        Random random = new Random(12);
        Set<Integer> chosen = new HashSet<>();
        int hits = 0;
        Set<Integer> expected = new HashSet<>();
        for (String index : candidates.trim().split(";")) expected.add(Integer.parseInt(index));
        List<String> answers = List.of(choices.split("\\|"));
        String prompt = expected.size() == 2 ? "Delta gamma?" : "What is for the end?";
        for (int i = 0; i < 4000; i++) {
            int answer = AiMoveStrategy.answer(AiLevel.HARD, Difficulty.EASY, prompt, answers, random);
            chosen.add(answer);
            if (expected.contains(answer)) hits++;
        }
        assertEquals(Set.of(0, 1, 2, 3), chosen);
        assertEquals(expected.size() == 2 ? 3800 : 4000, hits, 60);
    }

    /** Two answers that fit the question equally well are both chosen in the long run; the one that does not fit is not. */
    @Test
    void theComputerIsFairBetweenEquallyGoodAnswers() {
        Set<Integer> chosen = new TreeSet<>();
        for (int seed = 0; seed < 400; seed++) {
            Random thinks = new Random(seed * 1_000_003L) {
                private boolean asked;
                @Override public int nextInt(int bound) {
                    if (asked) return super.nextInt(bound);
                    asked = true;
                    return 0;                                   // it looks for the best answer and does not guess
                }
            };
            chosen.add(AiMoveStrategy.answer(AiLevel.HARD, Difficulty.EASY, "Which testing level checks modules?",
                    List.of("nothing", "testing one", "testing two", "else"), thinks));
        }
        assertEquals(Set.of(1, 2), chosen);
    }
}
