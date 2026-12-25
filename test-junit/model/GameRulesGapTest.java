package model;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** Rules that the mutation test found unguarded: a deliberate mistake in each of them went unnoticed before. */
class GameRulesGapTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    private GameSession match(Difficulty difficulty, boolean cheetah) {
        GameSession game = engine.start(difficulty, List.of("Ana", "Ben"), 0, List.of(RED, GREEN));
        if (cheetah) GameEngine.releaseCheetah(game, new Random(1));
        return game;
    }

    // ---- the choices of the computer players

    /** What is special about the square where the hero that stands further back would land. */
    private enum Reason { NOTHING, SAFE, CAPTURE, THREAT_AHEAD, JOINS_ITS_OWN, LEAVES_CASTLE }

    @ParameterizedTest
    @CsvSource({"MEDIUM,NOTHING", "MEDIUM,SAFE", "MEDIUM,CAPTURE", "MEDIUM,THREAT_AHEAD", "MEDIUM,LEAVES_CASTLE",
            "HARD,NOTHING", "HARD,SAFE", "HARD,CAPTURE", "HARD,THREAT_AHEAD", "HARD,JOINS_ITS_OWN",
            "HARD,LEAVES_CASTLE"})
    void theComputerPrefersTheFurtherHeroUnlessTheOtherMoveHasAReason(AiLevel level, Reason reason) {
        int cases = 0;
        GameSession sample = match(Difficulty.EASY, false);
        int end = sample.board().path(RED).size() - 7;
        for (int back = 0; back < end; back++) for (int gap = 1; gap <= 8; gap++) {
            int front = back + gap, die = reason == Reason.LEAVES_CASTLE ? 6 : 3;
            GameSession game = match(Difficulty.EASY, false);
            Board board = game.board();
            List<String> path = board.path(RED);
            if (front + die >= path.size() - 1) continue;
            String backTo = path.get(back + die), frontTo = path.get(front + die);
            if (!plain(board, frontTo)) continue;
            if (reason == Reason.LEAVES_CASTLE) {
                if (front < 14) continue;
            } else {
                if (die == gap) continue;                                    // it would land on the other hero
                game.findPiece("red-0").place(board, back);
                boolean fits = reason == Reason.SAFE ? board.isSafe(backTo) && !board.isHome(RED, backTo) : plain(board, backTo);
                if (!fits) continue;
            }
            game.findPiece("red-1").place(board, front);
            if (reason == Reason.CAPTURE && !put(game, "green-0", backTo)) continue;
            if (reason == Reason.JOINS_ITS_OWN) game.findPiece("red-2").place(board, back + die);
            if (reason == Reason.THREAT_AHEAD) {
                int green = board.path(GREEN).indexOf(frontTo);
                if (green < 1) continue;
                String hunter = board.path(GREEN).get(green - 1);
                if (Set.of(path.get(back), path.get(front), backTo).contains(hunter)) continue;
                if (gap < 3) continue;                                       // it would threaten both squares
                game.findPiece("green-0").place(board, green - 1);
                if (gap <= 6 && board.path(GREEN).indexOf(backTo) > green) continue;
            }
            engine.roll(game, dice(die));
            if (!game.legalPieceIds().containsAll(Set.of("red-0", "red-1"))) continue;
            if (reason == Reason.JOINS_ITS_OWN && game.legalPieceIds().contains("red-2")) {
                // The joined hero can move as well; it must not be the best because of its distance.
                String choice = AiMoveStrategy.forLevel(level).choose(engine, game, new Random(1));
                assertNotEquals("red-1", choice, back + " " + front);
            } else if (reason == Reason.LEAVES_CASTLE) {
                String choice = AiMoveStrategy.forLevel(level).choose(engine, game, new Random(1));
                assertEquals(Piece.State.CASTLE, game.findPiece(choice).state(), choice + " " + front);
            } else {
                assertEquals(reason == Reason.NOTHING ? "red-1" : "red-0",
                        AiMoveStrategy.forLevel(level).choose(engine, game, new Random(1)), reason + " " + back + " " + front);
            }
            cases++;
        }
        assertTrue(cases > 0, "no board position for " + reason);
    }

    @ParameterizedTest
    @EnumSource(value = AiLevel.class, names = {"MEDIUM", "HARD"})
    void againstTheCheetahTheComputerLeavesDangerAvoidsItAndPrefersCompany(AiLevel level) {
        int leaves = 0, avoids = 0, joins = 0;
        for (int back = 0; back < match(Difficulty.EASY, true).board().path(RED).size() - 12; back++) {
            for (int gap = 1; gap <= 8; gap++) for (int situation = 0; situation < 3; situation++) {
                GameSession game = match(Difficulty.EASY, true);
                Board board = game.board();
                List<String> path = board.path(RED);
                int front = back + gap, die = gap == 3 ? 2 : 3;
                if (gap == die || front + die >= path.size()) continue;
                String from = path.get(back), to = path.get(back + die), frontFrom = path.get(front), frontTo = path.get(front + die);
                if (!plain(board, from) || !plain(board, to) || !plain(board, frontFrom) || !plain(board, frontTo)) continue;
                game.findPiece("red-0").place(board, back);
                game.findPiece("red-1").place(board, front);
                if (situation == 2 && !put(game, "green-0", to)) continue;
                game.cheetah().planNextRun(game);
                String target = game.cheetah().target();
                boolean danger = from.equals(target), trap = frontTo.equals(target);
                if (situation == 0 && (!danger || trap || to.equals(target))) continue;
                if (situation == 1) {
                    // the hunted hero leaves its square and the other one arrives there: both choices are about one square
                    if (!trap || danger || frontFrom.equals(target)) continue;
                }
                if (situation == 2 && (danger || trap || frontFrom.equals(target))) continue;
                engine.roll(game, dice(die));
                if (!game.legalPieceIds().containsAll(Set.of("red-0", "red-1"))) continue;
                assertEquals("red-0", AiMoveStrategy.forLevel(level).choose(engine, game, new Random(1)),
                        "situation " + situation + ": " + back + " " + front);
                if (situation == 0) leaves++; else if (situation == 1) avoids++; else joins++;
            }
        }
        assertTrue(leaves > 0 && joins > 0, leaves + " " + avoids + " " + joins);
    }

    @Test
    void theComputerSendsBackTheMostAdvancedOpponent() {
        GameSession game = match(Difficulty.EASY, false);
        game.findPiece("green-0").place(game.board(), 20);
        game.findPiece("green-1").place(game.board(), 9);
        Set<String> eligible = Set.of("green-0", "green-1");
        for (AiLevel level : List.of(AiLevel.MEDIUM, AiLevel.HARD)) {
            assertEquals("green-0", AiMoveStrategy.opponent(level, game, eligible, new Random(1)));
        }
        Set<String> chosen = new HashSet<>();
        for (int seed = 0; seed < 40; seed++) chosen.add(AiMoveStrategy.opponent(AiLevel.EASY, game, eligible, new Random(seed * 1_000_003L)));
        assertEquals(eligible, chosen, "the easy computer player does not prefer anybody");
    }

    // ---- the cheetah

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void theCheetahReachesExactlyItsSpeed(Difficulty difficulty) {
        int speed = difficulty == Difficulty.HARD ? 4 : 2;
        for (int distance : List.of(speed, speed + 1)) {
            GameSession game = match(difficulty, true);
            Piece hero = heroAt(game, distance);
            assertEquals(distance == speed ? List.of(new CheetahHunt.Danger(hero.id(), false)) : List.of(),
                    game.cheetah().dangers(game, GREEN), "before the run is announced");
            game.cheetah().planNextRun(game);
            assertEquals(speed, game.cheetah().plan().size());
            assertEquals(distance == speed, hero.squareId(game.board()).equals(game.cheetah().target()));
        }
    }

    @Test
    void theCheetahHuntsTheMostAdvancedHeroButOnEasyAnyHeroInReach() {
        for (Difficulty difficulty : Difficulty.values()) {
            Set<String> hunted = new HashSet<>();
            for (int seed = 0; seed < 30; seed++) {
                GameSession game = engine.start(difficulty, List.of("Ana", "Ben"), 0, List.of(RED, GREEN));
                GameEngine.releaseCheetah(game, new Random(seed * 1_000_003L));   // neighbouring seeds begin alike
                Board board = game.board();
                int at = board.path(GREEN).indexOf(game.cheetah().square());
                List<Integer> around = new ArrayList<>();
                for (int i : List.of(at - 2, at - 1, at + 1, at + 2)) if (plain(board, board.path(GREEN).get(i))) around.add(i);
                assertTrue(around.size() >= 2);
                game.findPiece("green-0").place(board, around.get(around.size() - 1));
                game.findPiece("green-1").place(board, around.get(0));
                game.cheetah().planNextRun(game);
                for (String id : List.of("green-0", "green-1")) {
                    if (game.findPiece(id).squareId(board).equals(game.cheetah().target())) hunted.add(id);
                }
            }
            assertEquals(difficulty == Difficulty.EASY ? Set.of("green-0", "green-1") : Set.of("green-0"), hunted);
        }
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void theCheetahWaitsBesideAProtectedHero(Difficulty difficulty) {
        GameSession game = match(difficulty, true);
        Board board = game.board();
        Piece hero = game.findPiece("green-0");
        hero.place(board, 0);
        for (int run = 0; run < 80; run++) {
            game.cheetah().planNextRun(game);
            assertFalse(game.cheetah().plan().contains(hero.squareId(board)));
            game.cheetah().run(game);
        }
        assertEquals(List.of(), game.cheetah().plan(), "it has arrived and stays");
        assertEquals(1, distances(board, List.of(game.cheetah().square())).get(hero.squareId(board)));
    }

    @Test
    void theCheetahRemembersTwelveSquaresAndHuntsAgainFromWhereItReturned() {
        GameSession game = match(Difficulty.EASY, true);
        Board board = game.board();
        CheetahHunt cheetah = game.cheetah();
        Piece hero = game.findPiece("green-0");
        int at = board.path(GREEN).indexOf(cheetah.square()), steps = 0;
        hero.place(board, 0);
        for (int run = 0; run < 7; run++) {
            cheetah.planNextRun(game);
            steps += cheetah.run(game).route().size() - 1;
        }
        assertEquals(14, steps);
        String far = cheetah.square();
        hero.place(board, at);
        cheetah.planNextRun(game);
        assertEquals(12, cheetah.goBack(game, 50));
        assertNotEquals(far, cheetah.square());
        Map<String, Integer> near = distances(board, List.of(cheetah.square()));
        assertEquals(1, near.get(cheetah.plan().get(0)), "the next run starts where it stands now");
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void theCheetahStartsAsFarAsPossibleFromEveryStart(Difficulty difficulty) {
        GameSession game = match(difficulty, true);
        Board board = game.board();
        List<String> starts = new ArrayList<>();
        for (PlayerColor color : PlayerColor.values()) starts.add(board.start(color));
        Map<String, Integer> distance = distances(board, starts);
        assertFalse(board.isSafe(game.cheetah().square()));
        int farthest = distance.entrySet().stream().filter(entry -> !board.isSafe(entry.getKey()))
                .mapToInt(Map.Entry::getValue).max().orElseThrow();
        assertEquals(farthest, distance.get(game.cheetah().square()));
    }

    // ---- what the engine records and clears

    @Test
    void aCatchIsAnnouncedAndTheLastHeartEndsTheMatch() {
        GameSession game = match(Difficulty.EASY, true);
        for (int left = 11; left >= 0; left--) {
            // The turn of Ana, then the turn of Ben that ends the round. The hero returns to the same place each time.
            engine.roll(game, dice(1));
            finishTurn(game);
            Piece hero = heroAt(game, 1);
            game.cheetah().planNextRun(game);
            engine.roll(game, dice(3));
            game.mutableLegalMoves().clear();
            game.pendingExtraRolls(0);
            engine.pass(game);
            assertEquals(Piece.State.CASTLE, hero.state());
            assertEquals(left, game.cheetah().livesLeft());
            assertTrue(game.events().stream().anyMatch(event -> event.endsWith("The cheetah caught Ben's piece 1. Hearts left: "
                    + game.cheetah().livesLeft() + ".")), game.events().toString());
        }
        assertEquals(GameSession.Phase.FINISHED, game.phase());
        assertTrue(game.events().get(game.events().size() - 1).endsWith("Game over! The cheetah won."));
        assertEquals(0, game.pendingExtraRolls());
        assertFalse(game.isUltraNextRoll());
        assertTrue(game.legalPieceIds().isEmpty());
    }

    @Test
    void theSurpriseThatSendsTheCheetahBackSaysHowFar() {
        for (int walked = 0; walked <= 2; walked++) {
            GameSession game = engine.startNewGame(Difficulty.MEDIUM, List.of("Ana", "Ben"), 0, List.of(RED, GREEN), new Random(3));
            GameEngine.releaseCheetah(game, new Random(3));
            Board board = game.board();
            if (walked > 0) {
                heroAt(game, walked);
                game.cheetah().planNextRun(game);
                assertEquals(walked + 1, game.cheetah().run(game).route().size());
            }
            int at = 1;
            while (!"surprise".equals(board.cell(board.path(RED).get(at)).symbol())) at++;
            game.findPiece("red-0").place(board, at - 1);
            engine.roll(game, dice(1));
            engine.move(game, "red-0");
            GameEngine.SurpriseFeedback feedback = engine.pushCheetahBack(game, "red-0", 6);
            String text = List.of("Surprise: The cheetah stays where it is.", "Surprise: The cheetah goes back one square!",
                    "Surprise: The cheetah goes back 2 squares!").get(walked);
            assertEquals(text, feedback.message());
            assertEquals(SurpriseOutcome.OPPONENT_BACKWARD, feedback.outcome());
            assertTrue(game.events().get(game.events().size() - 1).endsWith(text));
        }
    }

    @Test
    void anExtraRollStartsCleanAndThePlayerIsTold() {
        GameSession game = match(Difficulty.EASY, false);
        DiceRoll roll = engine.roll(game, dice(6));
        assertEquals(6, roll.regular());
        assertTrue(last(game).endsWith("Select a highlighted piece."), last(game));
        assertThrows(IllegalStateException.class, () -> engine.completeMove(game), "a hero must be moved first");
        assertThrows(IllegalStateException.class, () -> engine.pass(game));
        assertThrows(IllegalStateException.class, () -> engine.roll(game, dice(1)));
        engine.move(game, "red-1");
        assertTrue(last(game).endsWith("Ana entered the board with piece 2."), last(game));
        assertThrows(IllegalArgumentException.class, () -> engine.move(game, "red-1"), "one move for one roll");
        engine.completeMove(game);
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertEquals(RED, game.current().color());
        assertEquals("Ana gets an extra roll!", game.status());
        assertNull(game.dice());
        assertEquals(0, game.pendingExtraRolls());
        assertTrue(game.legalPieceIds().isEmpty());
    }

    @Test
    void aMoveAndACaptureAreRecorded() {
        GameSession game = match(Difficulty.EASY, false);
        Board board = game.board();
        int from = 1;
        while (!plain(board, board.path(RED).get(from + 3)) || board.path(GREEN).indexOf(board.path(RED).get(from + 3)) < 1) from++;
        game.findPiece("red-2").place(board, from);
        put(game, "green-1", board.path(RED).get(from + 3));
        engine.roll(game, dice(3));
        GameEngine.MoveFeedback move = engine.move(game, "red-2");
        assertEquals(List.of("Ben's 2"), move.captures());
        assertEquals(3, move.steps());
        assertFalse(move.finished());
        assertTrue(last(game).endsWith("Ana moved piece 3 by 3 squares and captured Ben's 2."), last(game));
    }

    @Test
    void aTurnWithoutAMoveOrWithoutTimeIsRecordedAndLeavesNothingBehind() {
        GameSession game = match(Difficulty.EASY, false);
        engine.roll(game, dice(2));
        assertTrue(last(game).endsWith("No legal move; pass to continue."), last(game));
        engine.pass(game);
        assertTrue(last(game).endsWith("Ana has no legal move."), last(game));
        assertEquals("Ben's turn — roll the dice.", game.status());
        engine.roll(game, dice(6));
        engine.timeOut(game);
        assertTrue(last(game).endsWith("Ben ran out of time — turn skipped."), last(game));
        assertEquals(RED, game.current().color());
        assertNull(game.dice());
        assertEquals(0, game.pendingExtraRolls());
        assertEquals(0, game.consecutiveSixes());
        assertTrue(game.legalPieceIds().isEmpty());
        assertEquals(3, game.turn());
    }

    @Test
    void theThirdSixIsCanceledAndRecorded() {
        GameSession game = match(Difficulty.EASY, false);
        for (int i = 0; i < 2; i++) {
            engine.roll(game, dice(6));
            engine.move(game, "red-" + i);
            engine.completeMove(game);
        }
        DiceRoll third = engine.roll(game, dice(6));
        assertEquals(6, third.regular());
        assertTrue(last(game).endsWith("Ana rolled three consecutive regular sixes; third roll canceled."), last(game));
        assertEquals(GREEN, game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertEquals(0, game.pendingExtraRolls());
        assertEquals(0, game.consecutiveSixes());
    }

    @Test
    void theFinishOfAPlayerAndOfTheMatchAreRecorded() {
        GameSession game = match(Difficulty.EASY, false);
        int home = game.board().path(RED).size() - 1;
        for (Piece piece : game.findPlayer(RED).pieces()) piece.place(game.board(), piece.number() == 0 ? home - 2 : home);
        engine.roll(game, dice(2));
        assertEquals(2, GameEngine.legalStepsFor(game, game.findPiece("red-0")));
        assertEquals(0, GameEngine.legalStepsFor(game, game.findPiece("green-0")));
        GameEngine.MoveFeedback move = engine.move(game, "red-0");
        assertTrue(move.finished());
        assertTrue(move.message().endsWith(" — reached HOME!"), move.message());
        assertTrue(game.events().stream().anyMatch(event -> event.endsWith("Ana finished in place 1!")));
        assertTrue(last(game).endsWith("Game over! Winner: Ana."), last(game));
        assertEquals(List.of(RED, GREEN), game.ranking());
        assertEquals(GameSession.Phase.FINISHED, game.phase());
    }

    // ---- helpers

    private void finishTurn(GameSession game) {
        game.mutableLegalMoves().clear();
        game.pendingExtraRolls(0);
        engine.pass(game);
    }

    private static String last(GameSession game) { return game.events().get(game.events().size() - 1); }

    /** Puts a green hero at this distance from the cheetah, on a square that does not protect. */
    private static Piece heroAt(GameSession game, int distance) {
        Board board = game.board();
        Map<String, Integer> far = distances(board, List.of(game.cheetah().square()));
        List<String> path = board.path(GREEN);
        for (int i = 1; i < path.size(); i++) {
            if (!board.isSafe(path.get(i)) && Integer.valueOf(distance).equals(far.get(path.get(i)))) {
                game.findPiece("green-0").place(board, i);
                return game.findPiece("green-0");
            }
        }
        throw new AssertionError("no square at distance " + distance);
    }

    private static boolean put(GameSession game, String id, String square) {
        Piece piece = game.findPiece(id);
        int at = game.board().path(piece.color()).indexOf(square);
        if (at < 0) return false;
        piece.place(game.board(), at);
        return piece.state() == Piece.State.TRACK;
    }

    private static boolean plain(Board board, String square) {
        return !board.isSafe(square) && !Set.of("question", "surprise").contains(String.valueOf(board.cell(square).symbol()));
    }

    /** The number of steps from the nearest of these squares along the shared track, without the home paths. */
    private static Map<String, Integer> distances(Board board, List<String> from) {
        Set<String> homes = new HashSet<>();
        for (PlayerColor color : PlayerColor.values()) homes.addAll(board.home(color));
        Map<String, Integer> distance = new HashMap<>();
        Deque<String> queue = new ArrayDeque<>(from);
        for (String square : from) distance.put(square, 0);
        while (!queue.isEmpty()) {
            String at = queue.removeFirst();
            for (PlayerColor color : PlayerColor.values()) {
                List<String> path = board.path(color);
                int index = path.indexOf(at);
                if (index < 0) continue;
                for (int next : new int[]{index - 1, index + 1}) {
                    if (next < 0 || next >= path.size() || homes.contains(path.get(next))) continue;
                    if (distance.putIfAbsent(path.get(next), distance.get(at) + 1) == null) queue.addLast(path.get(next));
                }
            }
        }
        return distance;
    }

    private static Random dice(int regular) {
        return new Random() {
            private int draw;
            @Override public int nextInt(int bound) { return draw++ == 0 ? regular - 1 : 1; }
            @Override public int nextInt(int origin, int bound) { return origin + nextInt(bound - origin); }
        };
    }
}
