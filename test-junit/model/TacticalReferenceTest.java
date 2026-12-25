package model;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Ludo 13 against a second, separate description of its rules. For thousands of random positions the game must
 * offer exactly the moves that this description allows, and playing one must change exactly what it says.
 */
class TacticalReferenceTest {
    private static final int POSITIONS = 260;
    private static final List<String> HEROES = List.of("Knight", "Wizard", "Archer", "Lancer");

    /** The rules once more, written from the rule card and not from the code of the game. */
    private static final class Rules {
        final D13Game game;
        final Board board;
        final List<Piece> heroes = new ArrayList<>();
        final PlayerColor turn;
        final boolean teams;

        Rules(D13Game game) {
            this.game = game;
            board = game.session().board();
            for (Player player : game.session().players()) heroes.addAll(player.pieces());
            turn = game.session().current().color();
            teams = game.teamMode();
        }

        Map<Piece, Integer> now() {
            Map<Piece, Integer> at = new HashMap<>();
            for (Piece hero : heroes) at.put(hero, hero.pathIndex());
            return at;
        }

        List<String> path(Piece hero) { return board.path(hero.color()); }
        int last(Piece hero) { return path(hero).size() - 1; }
        boolean shared(Piece hero, int at) { return at >= 0 && !board.home(hero.color()).contains(path(hero).get(at)); }
        boolean friends(PlayerColor a, PlayerColor b) { return a == b || teams && game.teamOf(a) == game.teamOf(b); }
        boolean mine(Piece hero) { return friends(hero.color(), turn); }

        /** A player moves their own heroes, and those of the partner once all their own are Home. */
        boolean movable(Piece hero) {
            boolean done = heroes.stream().filter(h -> h.color() == turn).allMatch(h -> h.pathIndex() == last(h));
            return teams && done ? mine(hero) : hero.color() == turn;
        }

        List<Piece> on(Map<Piece, Integer> at, String square, Piece except) {
            return heroes.stream().filter(h -> h != except && shared(h, at.get(h)) && path(h).get(at.get(h)).equals(square)).toList();
        }

        boolean closed(Map<Piece, Integer> at, Piece hero, String square) {
            Map<Object, Integer> groups = new HashMap<>();
            for (Piece other : on(at, square, hero)) if (!friends(hero.color(), other.color())) {
                groups.merge(teams ? "enemies" : other.color(), 1, Integer::sum);
            }
            return groups.values().stream().anyMatch(count -> count > 1);
        }

        boolean alone(Map<Piece, Integer> at, Piece hero) {
            if (!shared(hero, at.get(hero))) return false;
            String square = path(hero).get(at.get(hero));
            return !board.isSafe(square) && on(at, square, hero).stream().noneMatch(h -> friends(h.color(), hero.color()));
        }

        /** The positions after this hero went so many squares, or null when it cannot. */
        Map<Piece, Integer> go(Map<Piece, Integer> before, Piece hero, int steps, boolean sweep) {
            int from = before.get(hero), to = from + steps;
            if (from == -1 || from == last(hero) || to < 0 || to > last(hero)) return null;
            if (steps < 0 && !shared(hero, from)) return null;
            Map<Piece, Integer> at = new HashMap<>(before);
            for (int k = 1; k <= Math.abs(steps); k++) {
                String square = path(hero).get(from + k * Integer.signum(steps));
                if (closed(at, hero, square)) return null;
                List<Piece> there = on(at, square, hero);
                if (teams && sweep && there.stream().filter(h -> friends(h.color(), hero.color())).count() > 1) return null;
                if (board.isSafe(square) || k < Math.abs(steps) && !sweep) continue;
                for (Piece other : there) {
                    if (!friends(other.color(), hero.color()) || sweep && !teams) at.put(other, -1);
                }
            }
            at.put(hero, to);
            return at;
        }

        String name(Piece hero) { return hero.color().label() + " " + HEROES.get(hero.number()); }

        String text(String label, Map<Piece, Integer> before, Map<Piece, Integer> after, Piece... moved) {
            List<String> legs = new ArrayList<>(), captured = new ArrayList<>();
            for (Piece hero : moved) legs.add(hero.id() + " " + before.get(hero) + ">" + after.get(hero));
            for (Piece hero : heroes) if (after.get(hero) == -1 && before.get(hero) != -1) captured.add(hero.id());
            return label + " | " + legs + " | " + captured + " | null";
        }

        /** Everything that may be played with this face. */
        List<String> allowed(D13Game.Face face, Set<PlayerColor> skipped) {
            Map<Piece, Integer> at = now();
            List<String> all = new ArrayList<>();
            List<Integer> distances = switch (face) {
                case A -> List.of(1, 11);
                case TWO -> List.of(2);
                case THREE -> List.of(3);
                case FOUR -> List.of(-4);
                case FIVE -> List.of(5);
                case SIX -> List.of(6);
                case SEVEN -> List.of(7);
                case EIGHT -> List.of(8);
                case NINE -> List.of(9);
                case TEN -> List.of(10);
                case J -> List.of();
                case Q -> List.of(12);
                case K -> List.of(13);
            };
            boolean king = face == D13Game.Face.K;
            for (Piece hero : heroes) {
                boolean leaves = face == D13Game.Face.A || face == D13Game.Face.SIX || king;
                if (leaves && movable(hero) && at.get(hero) == -1 && !closed(at, hero, board.start(hero.color()))) {
                    Map<Piece, Integer> after = new HashMap<>(at);
                    after.put(hero, 0);
                    all.add(text("Deploy " + name(hero), at, after, hero));
                }
                // Five also moves a hero of the partner, or an unprotected enemy inside the shared track.
                boolean allowed = movable(hero) || face == D13Game.Face.FIVE && teams && mine(hero);
                for (int distance : distances) if (allowed) {
                    Map<Piece, Integer> after = go(at, hero, distance, king);
                    if (after != null) all.add(text(name(hero) + (distance > 0 ? " +" : " ") + distance
                            + (king ? " · Royal sweep" : ""), at, after, hero));
                }
                if (face == D13Game.Face.FIVE && !mine(hero) && alone(at, hero)) {
                    Map<Piece, Integer> after = go(at, hero, 5, false);
                    if (after != null && shared(hero, after.get(hero))) all.add(text("Control " + name(hero) + " +5", at, after, hero));
                }
                for (Piece other : heroes) {
                    if (other == hero) continue;
                    if (face == D13Game.Face.SEVEN && mine(hero) && mine(other) && (movable(hero) || movable(other))) {
                        for (int k = 1; k < 7; k++) {
                            Map<Piece, Integer> half = go(at, hero, k, false);
                            Map<Piece, Integer> after = half == null ? null : go(half, other, 7 - k, false);
                            if (after != null) all.add(text("Split " + name(hero) + " " + k + " + " + name(other) + " " + (7 - k),
                                    at, after, hero, other));
                        }
                    }
                    if (face == D13Game.Face.J && movable(hero) && other.color() != hero.color()
                            && (teams || other.color() != turn) && alone(at, hero) && alone(at, other)) {
                        int there = path(hero).indexOf(path(other).get(at.get(other)));
                        int here = path(other).indexOf(path(hero).get(at.get(hero)));
                        if (there == -1 || here == -1 || !shared(hero, there) || !shared(other, here)) continue;
                        Map<Piece, Integer> after = new HashMap<>(at);
                        after.put(hero, there);
                        after.put(other, here);
                        all.add(text("Swap " + name(hero) + " ↔ " + name(other), at, after, hero, other));
                    }
                }
            }
            if (face == D13Game.Face.TEN) {
                List<Player> seats = game.session().players();
                PlayerColor next = seats.get((game.session().currentIndex() + 1) % seats.size()).color();
                if (!friends(next, turn) && !skipped.contains(next)) {
                    all.add("Disrupt " + next.label() + " (skip next turn) | [] | [] | " + next);
                }
            }
            Collections.sort(all);
            return all;
        }

        /** What the computer player likes about an action: getting Home, captures, progress and, if careful, safety. */
        int value(D13Game.Action action, boolean careful) {
            int value = action.skip() != null ? 5 : 0;
            for (String id : action.captures()) value += mine(game.session().findPiece(id)) ? -55 : 35;
            for (D13Game.Leg leg : action.legs()) {
                Piece hero = game.session().findPiece(leg.piece());
                int points = leg.from() == -1 ? 20 : leg.to() - leg.from();
                int left = last(hero) - leg.to();
                if (left == 0) points += 130;
                if (left > 0 && careful) {
                    String square = path(hero).get(leg.to());
                    if (board.isSafe(square)) points += 7;
                    if (left <= 13) points += Math.min(9, 14 - left);
                    boolean threatened = !board.isSafe(square) && heroes.stream().anyMatch(enemy -> {
                        if (friends(enemy.color(), hero.color()) || !shared(enemy, enemy.pathIndex())
                                || action.captures().contains(enemy.id())) return false;
                        int distance = path(enemy).indexOf(square) - enemy.pathIndex();
                        return distance >= 1 && distance <= 13 && distance != 4;       // four goes backwards
                    });
                    if (threatened) points -= 6;
                }
                value += mine(hero) ? points : -points;
            }
            return value;
        }
    }

    private static String text(D13Game.Action action) {
        List<String> legs = action.legs().stream().map(leg -> leg.piece() + " " + leg.from() + ">" + leg.to()).toList();
        return action.label() + " | " + legs + " | " + action.captures() + " | " + action.skip();
    }

    /** A random position. Most heroes stand close together, because that is where the rules meet. */
    private static D13Game position(Random random, boolean teams) {
        List<PlayerColor> colors = new ArrayList<>(List.of(PlayerColor.values()));
        Collections.shuffle(colors, random);
        int players = teams ? 4 : 2 + random.nextInt(3);
        Map<PlayerColor, Integer> membership = new EnumMap<>(PlayerColor.class);
        if (teams) for (int i = 0; i < 4; i++) membership.put(colors.get(i), i < 2 ? 1 : 2);
        List<PlayerColor> seats = new ArrayList<>(colors.subList(0, players));
        Collections.shuffle(seats, random);
        D13Game game = new D13Game(List.of("Ana", "Ben", "Cid", "Dan").subList(0, players), random, seats, membership);
        Board board = game.session().board();
        List<String> ring = board.path(seats.get(0));
        int center = random.nextInt(ring.size() - 7);
        for (Player player : game.session().players()) {
            boolean done = random.nextInt(5) == 0 && player == game.session().current();
            List<String> path = board.path(player.color());
            for (Piece piece : player.pieces()) {
                int near = path.indexOf(ring.get(Math.min(ring.size() - 1, center + random.nextInt(9))));
                int at = switch (random.nextInt(10)) {
                    case 0 -> -1;
                    case 1 -> path.size() - 1;
                    case 2 -> path.size() - 2 - random.nextInt(9);
                    case 3 -> random.nextInt(path.size());
                    case 4 -> 0;
                    default -> near;
                };
                if (done && teams) at = path.size() - 1;
                if (at >= 0) piece.place(board, at);
            }
        }
        if (random.nextBoolean()) game.enableStarQuestions();
        return game;
    }

    private static boolean over(D13Game game) {
        return game.session().players().stream().anyMatch(p -> p.hasFinished()
                && (!game.teamMode() || game.teamProgress(game.teamOf(p.color())) == 8));
    }

    @ParameterizedTest
    @EnumSource(D13Game.Face.class)
    void theGameOffersExactlyTheMovesOfTheRuleCardAndPlaysThem(D13Game.Face face) {
        int offered = 0, captures = 0;
        for (int trial = 0; trial < POSITIONS * 2; trial++) {
            Random random = new Random(910_000L * (face.ordinal() + 1) + trial);
            D13Game game = position(random, trial % 2 == 0);
            if (over(game)) continue;
            Rules rules = new Rules(game);
            game.roll(face);
            assertSame(face, game.face());
            List<String> expected = rules.allowed(face, Set.of());
            assertEquals(expected, game.legal().stream().map(TacticalReferenceTest::text).sorted().toList(), "trial " + trial);
            Set<String> movable = new HashSet<>();
            for (D13Game.Action action : game.legal()) for (D13Game.Leg leg : action.legs()) {
                movable.add(leg.piece());
                assertTrue(action.involves(leg.piece()));
            }
            assertEquals(movable, Set.copyOf(game.session().legalPieceIds()));
            offered += expected.size();
            String name = game.session().current().name();
            if (expected.isEmpty()) {
                game.pass();
                assertTrue(game.session().events().stream().anyMatch(event -> event.endsWith("No legal action.")));
                continue;
            }
            D13Game.Action action = game.legal().get(random.nextInt(game.legal().size()));
            assertEquals(action.legs().isEmpty() ? "Next opponent loses one turn" : String.join("; ", action.legs().stream()
                    .map(leg -> { Piece hero = game.session().findPiece(leg.piece());
                        return rules.name(hero) + " → " + rules.path(hero).get(leg.to()); }).toList()), game.destination(action));
            Map<Piece, Integer> after = rules.now();
            for (String id : action.captures()) after.put(game.session().findPiece(id), -1);
            for (D13Game.Leg leg : action.legs()) after.put(game.session().findPiece(leg.piece()), leg.to());
            captures += action.captures().size();
            assertThrows(IllegalStateException.class, game::pass);
            game.play(action);
            assertEquals(after, rules.now());
            assertTrue(game.session().events().stream().anyMatch(event -> event.endsWith(name + ": " + action.label()
                    + (action.captures().isEmpty() ? "" : " · " + action.captures().size() + " captured"))));
            assertTrue(game.legal().isEmpty() && game.session().legalPieceIds().isEmpty());
            assertEquals(over(game), game.finished());
            answerEverything(game, rules, action, random);
        }
        assertTrue(offered > 0);
        if (face == D13Game.Face.K || face == D13Game.Face.FIVE) assertTrue(captures > 0);
    }

    /** A hero of the team that moved onto a star answers there: forward when right, back when wrong. */
    private static void answerEverything(D13Game game, Rules rules, D13Game.Action action, Random random) {
        if (game.finished()) { assertNull(game.nextEffect()); return; }
        List<String> asked = new ArrayList<>(), pending = new ArrayList<>();
        Properties saved = game.saveState();
        for (int k = 0; saved.containsKey("pending." + k); k++) pending.add(saved.getProperty("pending." + k));
        while (game.resolving()) {
            D13Game.Landing landing = game.nextEffect();
            Piece hero = game.session().findPiece(landing.piece());
            assertEquals("question", landing.type());
            assertEquals("star", rules.board.cell(landing.square()).symbol());
            assertEquals(hero.squareId(rules.board), landing.square());
            assertTrue(rules.mine(hero) && action.involves(hero.id()));
            assertThrows(IllegalStateException.class, () -> game.roll(D13Game.Face.TWO));
            assertThrows(IllegalArgumentException.class, () -> game.answer(true, 0));
            assertThrows(IllegalArgumentException.class, () -> game.answer(true, 4));
            assertThrows(IllegalStateException.class, () -> game.surprise(SurpriseOutcome.ULTRABOOST));
            asked.add(hero.id());
            boolean correct = random.nextBoolean();
            int distance = 1 + random.nextInt(3);
            Map<Piece, Integer> before = rules.now(), after = rules.go(before, hero, correct ? distance : -distance, false);
            int events = game.session().events().size();
            game.answer(correct, distance);
            assertEquals(after == null ? before : after, rules.now(), "answer " + correct + " " + distance);
            assertTrue(game.session().events().get(events).endsWith(correct
                    ? "Correct answer: reward applied when legal." : "Incorrect answer: penalty applied when legal."));
        }
        if (game.finished()) return;
        assertEquals(pending, asked, "every question is asked once, also after the first one moved a hero");
        assertEquals(GameSession.Phase.ROLL, game.session().phase());
    }

    @Test
    void onlyOwnHeroesThatReallyMovedToAStarAreAsked() {
        int questions = 0, none = 0;
        for (int trial = 0; trial < 1500; trial++) {
            Random random = new Random(77_000L + trial);
            D13Game game = position(random, trial % 2 == 0);
            game.enableStarQuestions();
            if (over(game)) continue;
            Rules rules = new Rules(game);
            game.roll();
            if (game.legal().isEmpty()) continue;
            D13Game.Action action = game.legal().get(random.nextInt(game.legal().size()));
            List<String> expected = new ArrayList<>();
            for (D13Game.Leg leg : action.legs()) {
                Piece hero = game.session().findPiece(leg.piece());
                if (rules.mine(hero) && rules.shared(hero, leg.to())
                        && "star".equals(rules.board.cell(rules.path(hero).get(leg.to())).symbol())) expected.add(leg.piece());
            }
            game.play(action);
            if (game.finished()) continue;
            Properties saved = game.saveState();
            List<String> pending = new ArrayList<>();
            for (int k = 0; saved.containsKey("pending." + k); k++) pending.add(saved.getProperty("pending." + k));
            assertEquals(expected, pending);
            assertEquals(!expected.isEmpty(), game.resolving());
            if (expected.isEmpty()) none++; else questions++;
        }
        assertTrue(questions > 20 && none > 20, questions + " " + none);
    }

    // ---- the computer player

    @ParameterizedTest
    @EnumSource(value = AiLevel.class, names = {"MEDIUM", "HARD"})
    void theComputerTakesTheFirstOfTheMostValuableActions(AiLevel level) {
        int choices = 0;
        for (int trial = 0; trial < 4000; trial++) {
            Random random = new Random(33_000_000L + trial);
            D13Game game = position(random, trial % 2 == 0);
            if (over(game)) continue;
            game.roll();
            if (game.legal().isEmpty()) continue;
            Rules rules = new Rules(game);
            D13Game.Action best = null;
            for (D13Game.Action action : game.legal()) {
                if (best == null || rules.value(action, level == AiLevel.HARD) > rules.value(best, level == AiLevel.HARD)) best = action;
            }
            assertEquals(best, game.choose(level, new Random(trial)), "trial " + trial);
            if (level == AiLevel.HARD) assertEquals(best, game.bestAction());
            choices++;
        }
        assertTrue(choices > 1000);
    }

    @Test
    void theEasyComputerUsuallyPlaysAnythingAndSometimesTheBestProgress() {
        D13Game game = new D13Game(List.of("Ana", "Ben"), new Random(1));
        Board board = game.session().board();
        for (int i = 0; i < 4; i++) game.session().findPiece("red-" + i).place(board, 14 + 3 * i);
        assertThrows(IllegalStateException.class, () -> game.choose(AiLevel.EASY, new Random(1)), "nothing was rolled");
        game.roll(D13Game.Face.TWO);
        assertThrows(IllegalStateException.class, () -> game.choose(AiLevel.HUMAN, new Random(1)));
        D13Game.Action best = game.choose(AiLevel.MEDIUM, new Random(1));
        Map<D13Game.Action, Integer> times = new HashMap<>();
        Random random = new Random(5);
        for (int i = 0; i < 4000; i++) times.merge(game.choose(AiLevel.EASY, random), 1, Integer::sum);
        assertEquals(new HashSet<>(game.legal()), times.keySet());
        // A quarter is the best action, and the rest is spread over all four.
        for (D13Game.Action action : game.legal()) {
            assertEquals(action.equals(best) ? 1750 : 750, times.get(action), 150, action.label());
        }
    }

    // ---- turns, records and saved matches

    @Test
    void everyTurnIsRecorded() {
        D13Game game = new D13Game(List.of("Ana", "Ben", "Cid"), new Random(1));
        assertFalse(game.teamMode());
        assertTrue(last(game).endsWith("Individual mode: thirteen equally likely faces."));
        game.roll(D13Game.Face.J);
        assertTrue(last(game).endsWith("Ana rolled J — Jack · Swap"), last(game));
        game.pass();
        assertEquals(2, game.session().turn());
        game.roll(D13Game.Face.TEN);
        assertTrue(last(game).endsWith("Ben rolled 10 — Move 10 or disrupt"), last(game));
        game.play(game.legal().get(0));
        assertTrue(last(game).endsWith("Cid skips this turn."), last(game));
        assertEquals("Ana", game.session().current().name());
        assertEquals(4, game.session().turn(), "a skipped turn counts");
        game.roll(D13Game.Face.SIX);
        game.play(game.legal().get(0));
        assertTrue(last(game).endsWith("Bonus roll for Ana"), last(game));
        assertEquals("Ana", game.session().current().name());
        game.roll(D13Game.Face.SIX);
        game.play(game.legal().get(0));
        game.roll(D13Game.Face.SIX);
        assertTrue(last(game).endsWith("Third consecutive six canceled."), last(game));
        assertTrue(game.legal().isEmpty() && game.session().legalPieceIds().isEmpty());
        assertEquals("Ben", game.session().current().name());
        game.roll(D13Game.Face.TWO);
        assertTrue(last(game).endsWith("Ben rolled 2 — Move 2"), last(game));
        game.pass();
        assertEquals("Cid", game.session().current().name(), "a turn is skipped only once");
    }

    @Test
    void aWinEndsTheMatchAndNamesTheWinners() {
        for (boolean teams : List.of(false, true)) {
            D13Game game = teams ? D13Game.practice(new Random(1)) : new D13Game(List.of("You", "Ben"), new Random(1));
            assertEquals(teams, game.teamMode());
            Board board = game.session().board();
            int home = board.path(RED).size() - 1;
            for (int i = 0; i < 4; i++) {
                game.session().findPiece("red-" + i).place(board, i == 0 ? home - 2 : home);
                if (teams) game.session().findPiece("yellow-" + i).place(board, board.path(YELLOW).size() - 1);
            }
            game.roll(D13Game.Face.TWO);
            game.play(game.legal().get(0));
            assertTrue(game.finished());
            assertFalse(game.resolving() || game.helpingPartner());
            assertEquals(teams ? Set.of(RED, YELLOW) : Set.of(RED), Set.copyOf(game.winners()));
            assertTrue(last(game).endsWith(teams ? "Team 1 wins — all eight heroes Home!" : "You wins — all four heroes Home!"), last(game));
            assertTrue(game.legal().isEmpty() && game.session().legalPieceIds().isEmpty());
            assertNull(game.nextEffect());
        }
        assertTrue(last(D13Game.practice(new Random(1))).endsWith("Manual teams. Eight heroes Home wins."));
    }

    @Test
    void theNumberOfPlayersAndTeamsIsChecked() {
        assertEquals(4, new D13Game(List.of("A", "B", "C", "D"), new Random(1)).session().players().size());
        assertThrows(IllegalArgumentException.class, () -> new D13Game(List.of("A"), new Random(1)));
        assertThrows(IllegalArgumentException.class, () -> new D13Game(List.of("A", "B", "C", "D", "E"), new Random(1)));
    }

    /** The Easy board has no question or surprise squares, so in Ludo 13 only the stars ask something. */
    @Test
    void theBoardOfLudo13HasNoSurpriseSquares() {
        Map<String, Long> symbols = new D13Game(List.of("A", "B"), new Random(1)).session().board().symbolCounts();
        assertFalse(symbols.containsKey("surprise") || symbols.containsKey("question"), new TreeMap<>(symbols).toString());
        assertTrue(symbols.get("star") > 0);
    }

    /** The rules still describe surprises, for a board that has them. Here one square of the board becomes a surprise. */
    @ParameterizedTest
    @EnumSource(SurpriseOutcome.class)
    void aSurpriseSquareWouldActOnTheHeroThatLanded(SurpriseOutcome outcome) {
        for (boolean bonus : List.of(false, true)) {
            for (int seed = 0; seed < 40; seed++) {
                D13Game game = new D13Game(List.of("Ana", "Ben", "Cid"), new Random(seed * 1_000_003L));
                GameSession session = game.session();
                int distance = bonus ? 6 : 2, from = 13;
                SurpriseFixture.mark(session, session.board().path(RED).get(from + distance), "surprise", "");
                Board board = session.board();
                Piece hero = session.findPiece("red-0"), alone = session.findPiece("green-0"), safe = session.findPiece("yellow-0"), behind = session.findPiece("yellow-1");
                hero.place(board, from);
                alone.place(board, 10);
                safe.place(board, 0);
                behind.place(board, 1);                          // cannot go back two or three squares
                game.roll(bonus ? D13Game.Face.SIX : D13Game.Face.TWO);
                game.play(game.legal().stream().filter(a -> a.label().equals("Red Knight +" + distance)).findFirst().orElseThrow());
                assertEquals("surprise", game.nextEffect().type());
                assertThrows(IllegalStateException.class, () -> game.answer(true, 1));
                int events = session.events().size();
                game.surprise(outcome);
                assertTrue(session.events().get(events).endsWith("Surprise: " + outcome.name().replace('_', ' ')
                        + (outcome == SurpriseOutcome.ULTRABOOST ? " → bonus D13 roll" : "")));
                int landed = from + distance;
                assertEquals(switch (outcome) {
                    case DIRECT_FINISH -> board.path(RED).size() - 1;
                    case RETURN_TO_CASTLE -> -1;
                    case BACKWARD_THREE -> landed - 3;
                    default -> landed;
                }, hero.pathIndex());
                int back = 10 - alone.pathIndex() + 1 - behind.pathIndex();
                if (outcome == SurpriseOutcome.OPPONENT_BACKWARD) assertTrue(back >= 1 && back <= 3, "back " + back);
                else assertEquals(0, back);
                assertEquals(0, safe.pathIndex(), "a protected hero stays");
                boolean rollsAgain = outcome == SurpriseOutcome.ULTRABOOST || bonus && outcome != SurpriseOutcome.LOSE_NEXT_TURN;
                assertEquals(rollsAgain ? RED : GREEN, session.current().color());
                assertEquals(!bonus && outcome == SurpriseOutcome.LOSE_NEXT_TURN ? "RED" : "", game.saveState().getProperty("skip"));
                assertFalse(game.resolving());
            }
        }
    }

    /** Seven shared by two heroes that both reach a star: each of them gets its own question. */
    @Test
    void twoHeroesOnTwoStarsAreAskedOneAfterTheOther() {
        D13Game game = new D13Game(List.of("Ana", "Ben", "Cid", "Dan"), new Random(1), true);
        game.enableStarQuestions();
        Board board = game.session().board();
        List<Integer> stars = new ArrayList<>();
        for (int at = 8; at < board.path(RED).size() && stars.size() < 2; at++) {
            if ("star".equals(board.cell(board.path(RED).get(at)).symbol())) stars.add(at);
        }
        Piece first = game.session().findPiece("red-0"), second = game.session().findPiece("red-1");
        first.place(board, stars.get(0) - 3);
        second.place(board, stars.get(1) - 4);
        game.roll(D13Game.Face.SEVEN);
        game.play(game.legal().stream().filter(a -> a.legs().stream().map(D13Game.Leg::to).toList().equals(stars)).findFirst().orElseThrow());
        assertEquals("red-0", game.nextEffect().piece());
        game.answer(true, 1);
        assertTrue(game.resolving(), "the second hero still waits for its question");
        assertEquals("red-1", game.nextEffect().piece());
        game.answer(false, 1);
        assertFalse(game.resolving());
        assertEquals(List.of(stars.get(0) + 1, stars.get(1) - 1), List.of(first.pathIndex(), second.pathIndex()));
    }

    @Test
    void aSavedMatchComesBackAndDamagedDataIsRefused() {
        int pending = 0, twice = 0;
        for (int trial = 0; trial < 1500; trial++) {
            Random random = new Random(55_000L + trial);
            D13Game game = position(random, true);
            game.enableStarQuestions();
            if (over(game)) continue;
            game.roll(trial % 3 == 0 ? D13Game.Face.J : trial % 3 == 1 ? D13Game.Face.SEVEN : D13Game.Face.values()[random.nextInt(13)]);
            if (trial % 4 > 0 && !game.legal().isEmpty()) game.play(game.legal().get(random.nextInt(game.legal().size())));
            Properties saved = game.saveState();
            D13Game again = restored(game, saved);
            assertEquals(saved, again.saveState());
            assertEquals(game.legal(), again.legal());
            assertEquals(Set.copyOf(game.session().legalPieceIds()), Set.copyOf(again.session().legalPieceIds()));
            assertEquals(game.resolving(), again.resolving());
            assertEquals(game.nextEffect(), again.nextEffect());
            if (saved.containsKey("pending.0")) {
                pending++;
                saved.setProperty("pending.1", saved.getProperty("pending.0"));
                if (game.saveState().containsKey("pending.1")) twice++;
                restored(game, saved);
                saved.setProperty("pending.2", saved.getProperty("pending.0"));
                assertThrows(IllegalArgumentException.class, () -> restored(game, saved), "at most two questions");
            } else if (!game.finished()) assertTrue(last(again).endsWith("Saved match restored."));
        }
        assertTrue(pending > 10 && twice > 0, pending + " " + twice);
    }

    @ParameterizedTest
    @ValueSource(strings = {"red-0=-2", "red-0=999", "red-0=size", "turn=0", "sixes=3", "sixes=-1", "current=BLUE", "skip=BLUE", "bonus=maybe",
            "pending.0=nobody"})
    void aDamagedValueIsRefused(String damage) {
        D13Game game = new D13Game(List.of("Ana", "Ben"), new Random(1));
        Properties saved = game.saveState();
        String[] part = damage.split("=");
        int size = game.session().board().path(RED).size();
        saved.setProperty(part[0], part[1].equals("size") ? Integer.toString(size) : part[1]);
        D13Game refused = new D13Game(List.of("Ana", "Ben"), new Random(1)), fresh;
        assertThrows(IllegalArgumentException.class, () -> refused.restoreState(saved));
        if (part[0].startsWith("pending")) saved.remove(part[0]);
        else saved.setProperty(part[0], game.saveState().getProperty(part[0]));
        fresh = new D13Game(List.of("Ana", "Ben"), new Random(1));
        saved.setProperty("skip", "GREEN");
        saved.setProperty("red-1", Integer.toString(size - 1));
        saved.setProperty("sixes", "2");
        fresh.restoreState(saved);
        assertEquals(Piece.State.FINISHED, fresh.session().findPiece("red-1").state());
        fresh.roll(D13Game.Face.TWO);
        fresh.pass();
        assertEquals(RED, fresh.session().current().color(), "green lost its turn");
    }

    private static D13Game restored(D13Game game, Properties saved) {
        Map<PlayerColor, Integer> membership = new EnumMap<>(PlayerColor.class);
        List<PlayerColor> colors = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (Player player : game.session().players()) {
            colors.add(player.color());
            names.add(player.name());
            membership.put(player.color(), game.teamOf(player.color()));
        }
        D13Game again = new D13Game(names, new Random(1), colors, membership);
        again.restoreState(saved);
        return again;
    }

    private static String last(D13Game game) {
        List<String> events = game.session().events();
        return events.get(events.size() - 1);
    }
}
