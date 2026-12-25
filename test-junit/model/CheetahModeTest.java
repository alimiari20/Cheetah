package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

/** The team mode "everyone against the cheetah": its own rules, and the ordinary rules that must stay. */
class CheetahModeTest {
    private static final List<String> NAMES = List.of("Ana", "Ben", "Cid", "Dan");
    private final GameEngine engine = new GameEngine(new BoardRepository());

    private GameSession team(Difficulty difficulty, int players) {
        GameSession game = engine.start(difficulty, NAMES.subList(0, players), 0, List.of(PlayerColor.values()).subList(0, players));
        GameEngine.releaseCheetah(game, new Random(1));
        return game;
    }

    @Test
    void theCheetahJoinsOnlyWhenItIsReleasedBeforeTheMatch() {
        GameSession ordinary = engine.startNewGame(Difficulty.MEDIUM, NAMES, 0, List.of(PlayerColor.values()), new Random(1));
        assertNull(ordinary.cheetah());
        engine.roll(ordinary, new Random(1));
        assertThrows(IllegalStateException.class, () -> GameEngine.releaseCheetah(ordinary, new Random(1)));
        GameSession game = team(Difficulty.EASY, 4);
        assertThrows(IllegalStateException.class, () -> GameEngine.releaseCheetah(game, new Random(1)));
        assertEquals(CheetahHunt.lives(Difficulty.EASY), game.cheetah().livesLeft());
        assertNull(game.cheetah().target(), "with every hero in its castle there is nobody to run to");
    }

    @ParameterizedTest
    @CsvSource({"EASY,false", "EASY,true", "MEDIUM,false", "MEDIUM,true", "HARD,false", "HARD,true"})
    void playersCaptureEachOtherOnlyWithoutTheCheetah(Difficulty difficulty, boolean withCheetah) {
        GameSession game = withCheetah ? team(difficulty, 2) : engine.start(difficulty, NAMES.subList(0, 2), 0, List.of(RED, GREEN));
        Board board = game.board();
        int from = plainSquares(board, 2);
        Piece mover = game.findPiece("red-0"), other = game.findPiece("green-0");
        mover.place(board, from);
        String square = board.path(RED).get(from + 1);
        other.place(board, board.path(GREEN).indexOf(square));
        engine.roll(game, dice(1));
        var move = engine.move(game, mover.id());
        assertEquals(square, mover.squareId(board));
        assertEquals(withCheetah, move.captures().isEmpty());
        assertEquals(withCheetah ? Piece.State.TRACK : Piece.State.CASTLE, other.state());
        if (withCheetah) assertEquals(Set.of(), GameEngine.opponentDoubleBlocks(game, null), "two colours do not block");
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void aDoubleBlockStopsTeammatesAndTheCheetah(Difficulty difficulty) {
        GameSession game = team(difficulty, 2);
        Board board = game.board();
        CheetahHunt cheetah = game.cheetah();
        // the hunted hero stands two squares behind the pair, seen from the cheetah
        List<String> path = board.path(GREEN);
        int at = path.indexOf(cheetah.square());
        for (int i = 0; i < 2; i++) game.findPiece("green-" + i).place(board, at + 1);
        game.findPiece("green-2").place(board, at - 1);
        String block = path.get(at + 1);
        assertEquals(Set.of(block), GameEngine.opponentDoubleBlocks(game, RED));
        int red = board.path(RED).indexOf(block);
        Piece teammate = game.findPiece("red-0");
        if (red > 0) {
            teammate.place(board, red - 1);
            engine.roll(game, dice(3));
            assertFalse(game.legalPieceIds().contains(teammate.id()), "a teammate cannot pass a double block");
        }
        cheetah.planNextRun(game);
        assertFalse(cheetah.plan().contains(block));
        CheetahHunt.Run run = cheetah.run(game);
        assertFalse(run.route().contains(block));
        assertTrue(game.findPiece("green-0").state() == Piece.State.TRACK && game.findPiece("green-1").state() == Piece.State.TRACK);
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void aBlockClosedAfterTheForecastAlsoStopsTheCheetah(Difficulty difficulty) {
        GameSession game = team(difficulty, 2);
        Board board = game.board();
        CheetahHunt cheetah = game.cheetah();
        int at = board.path(GREEN).indexOf(cheetah.square());
        Piece prey = game.findPiece("green-0");
        prey.place(board, at + 2);
        cheetah.planNextRun(game);
        assertEquals(prey.squareId(board), cheetah.target());
        game.findPiece("green-1").place(board, at + 1);
        game.findPiece("green-2").place(board, at + 1);
        CheetahHunt.Run run = cheetah.run(game);
        assertEquals(1, run.route().size());
        assertEquals(List.of(), run.caught());
    }

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void onlyAHeroAloneOnAnUnprotectedSquareIsCaught(Difficulty difficulty) {
        for (String situation : List.of("alone", "with a teammate", "protected", "moved away")) {
            GameSession game = team(difficulty, 2);
            Board board = game.board();
            CheetahHunt cheetah = game.cheetah();
            List<String> path = board.path(GREEN);
            int at = path.indexOf(cheetah.square());
            Piece hero = game.findPiece("green-0");
            if (situation.equals("protected")) {
                hero.place(board, path.indexOf(path.stream().filter(board::isSafe).findFirst().orElseThrow()));
                assertFalse(CheetahHunt.isExposed(game, hero));
                cheetah.planNextRun(game);
                for (int i = 0; i < 60; i++) { cheetah.run(game); cheetah.planNextRun(game); }
                assertEquals(0, cheetah.caught());
                continue;
            }
            int near = board.isSafe(path.get(at + 1)) ? at + 2 : at + 1;
            hero.place(board, near);
            cheetah.planNextRun(game);
            assertEquals(path.get(near), cheetah.target());
            if (situation.equals("with a teammate")) game.findPiece("red-0").place(board, board.path(RED).indexOf(path.get(near)));
            if (situation.equals("moved away")) hero.place(board, near + 3);
            CheetahHunt.Run run = cheetah.run(game);
            boolean caught = situation.equals("alone");
            assertEquals(caught ? List.of(hero.id()) : List.of(), run.caught(), situation);
            assertEquals(caught ? Piece.State.CASTLE : Piece.State.TRACK, hero.state(), situation);
            assertEquals(cheetah.lives() - (caught ? 1 : 0), cheetah.livesLeft(), situation);
        }
    }

    /** Question, surprise and arrow squares are ordinary squares for the cheetah: it stops there and nothing happens. */
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void specialSquaresDoNothingToTheCheetah(Difficulty difficulty) {
        Set<String> seen = new HashSet<>();
        for (int seed = 0; seed < 40; seed++) {
            GameSession game = engine.startNewGame(difficulty, NAMES.subList(0, 2), 0, List.of(RED, GREEN), new Random(seed));
            GameEngine.releaseCheetah(game, new Random(seed));
            CheetahHunt cheetah = game.cheetah();
            Board board = game.board();
            List<String> path = board.path(GREEN);
            Piece bait = game.findPiece("green-0");
            for (int i = 0; i < path.size() && !board.home(GREEN).contains(path.get(i)); i++) {
                bait.place(board, i);                                    // lead it to every square that does not protect
                if (board.isSafe(path.get(i)) || path.get(i).equals(cheetah.square())) continue;
                for (int run = 0; bait.state() == Piece.State.TRACK; run++) {
                    assertTrue(run < 100, "the cheetah did not arrive at " + path.get(i));
                    cheetah.planNextRun(game);
                    List<String> plan = cheetah.plan();
                    int events = game.events().size();
                    assertEquals(plan, cheetah.run(game).route().subList(1, plan.size() + 1), "it runs exactly as announced");
                    assertEquals(plan.get(plan.size() - 1), cheetah.square(), "nothing moves it after it arrived");
                    assertEquals(events, game.events().size());
                    assertEquals(0, game.pendingExtraRolls());
                    for (String at : plan) seen.add(String.valueOf(board.cell(at).symbol()));    // crossed or stopped on
                }
                assertEquals(path.get(i), cheetah.square());
            }
        }
        if (difficulty != Difficulty.EASY) assertTrue(seen.containsAll(Set.of("question", "surprise")), seen.toString());
    }

    /** The warning and the cheetah agree: red heroes are caught after the round, and no other hero is. */
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void theWarningNamesExactlyTheHeroesInReach(Difficulty difficulty) {
        int red = 0, yellow = 0, safe = 0;
        for (int seed = 0; seed < 400; seed++) {
            Random random = new Random(seed);
            GameSession game = engine.startNewGame(difficulty, NAMES, 0, List.of(PlayerColor.values()), new Random(seed));
            GameEngine.releaseCheetah(game, new Random(seed));
            CheetahHunt cheetah = game.cheetah();
            Board board = game.board();
            for (PlayerColor color : PlayerColor.values()) for (Piece piece : game.findPlayer(color).pieces()) {
                int near = board.path(color).indexOf(cheetah.square());
                if (near >= 0 && random.nextInt(3) > 0) piece.place(board, Math.max(0, near - 6 + random.nextInt(13)));
            }
            cheetah.planNextRun(game);
            if (random.nextBoolean()) {                                 // a teammate moves after the plan was announced
                Piece moved = game.findPlayer(RED).pieces().get(0);
                moved.place(board, Math.max(0, board.path(RED).indexOf(cheetah.square()) - 6 + random.nextInt(13)));
            }
            Set<String> targets = new HashSet<>();
            for (PlayerColor color : PlayerColor.values()) for (CheetahHunt.Danger danger : cheetah.dangers(game, color)) {
                Piece piece = game.findPiece(danger.pieceId());
                assertEquals(color, piece.color());
                assertTrue(CheetahHunt.isExposed(game, piece), "a protected hero is not in danger");
                if (danger.target()) { targets.add(piece.id()); red++; } else yellow++;
            }
            if (targets.isEmpty()) safe++;
            assertEquals(targets, new HashSet<>(cheetah.run(game).caught()));
        }
        assertTrue(red > 20 && yellow > 20 && safe > 20, red + " " + yellow + " " + safe);
    }

    /** An answer moves only the hero that answered, as in the ordinary game. */
    @ParameterizedTest
    @CsvSource({"true", "false"})
    void anAnswerMovesOnlyItsOwnHero(boolean correct) {
        for (int seed = 0; seed < 20; seed++) {
            GameSession game = engine.startNewGame(Difficulty.MEDIUM, NAMES.subList(0, 2), 0, List.of(RED, GREEN), new Random(seed));
            GameSession ordinary = engine.startNewGame(Difficulty.MEDIUM, NAMES.subList(0, 2), 0, List.of(RED, GREEN), new Random(seed));
            GameEngine.releaseCheetah(game, new Random(seed));
            List<String> path = game.board().path(RED);
            int at = 5;
            while (!"question".equals(game.board().cell(path.get(at)).symbol())) at++;
            for (GameSession each : List.of(game, ordinary)) {
                each.findPiece("red-0").place(each.board(), at - 1);
                each.findPiece("green-0").place(each.board(), 3);
            }
            game.cheetah().planNextRun(game);
            String square = game.cheetah().square();
            List<String> plan = game.cheetah().plan();
            for (GameSession each : List.of(game, ordinary)) {
                engine.roll(each, dice(1));
                engine.move(each, "red-0");
                var pending = engine.beginQuestion(each, "red-0", new Question("q",
                        engine.questionLandingDifficulty(each, "red-0"), "c", "p", List.of("a", "b", "c", "d"), 0, "r"));
                each.submitAnswer(pending, correct ? 0 : 1);
                engine.applyPendingQuestion(each, "red-0", pending);
            }
            int now = game.findPiece("red-0").pathIndex();
            assertTrue(correct ? now > at : now < at);
            assertEquals(ordinary.findPiece("red-0").pathIndex(), now, "the same as in an ordinary match");
            assertEquals(3, game.findPiece("green-0").pathIndex());
            assertEquals(square, game.cheetah().square());
            assertEquals(plan, game.cheetah().plan());
        }
    }

    /** Every surprise that is drawn acts on its own hero or on the cheetah, never on a teammate. */
    @ParameterizedTest
    @EnumSource(SurpriseOutcome.class)
    void noSurpriseTouchesATeammate(SurpriseOutcome outcome) {
        for (int seed = 0; seed < 20; seed++) {
            GameSession game = engine.startNewGame(Difficulty.MEDIUM, NAMES, 0, List.of(PlayerColor.values()), new Random(seed));
            GameEngine.releaseCheetah(game, new Random(seed));
            List<String> path = game.board().path(RED);
            int at = 1;
            while (!"surprise".equals(game.board().cell(path.get(at)).symbol())) at++;
            game.findPiece("red-0").place(game.board(), at - 1);
            for (PlayerColor color : List.of(GREEN, YELLOW, BLUE)) game.findPlayer(color).pieces().get(0).place(game.board(), 7);
            engine.roll(game, dice(1));
            engine.move(game, "red-0");
            String cheetah = game.cheetah().square();
            if (outcome == SurpriseOutcome.OPPONENT_BACKWARD) engine.pushCheetahBack(game, "red-0", new Random(seed));
            else {
                engine.applySurprise(game, "red-0", outcome, new Random(seed));
                assertEquals(cheetah, game.cheetah().square());
            }
            for (PlayerColor color : List.of(GREEN, YELLOW, BLUE)) {
                assertEquals(7, game.findPlayer(color).pieces().get(0).pathIndex(), outcome + " moved a teammate");
            }
        }
    }

    @Test
    void goingBackFollowsItsOwnTrailAndCatchesNobody() {
        GameSession game = team(Difficulty.EASY, 2);
        CheetahHunt cheetah = game.cheetah();
        Board board = game.board();
        String start = cheetah.square();
        assertEquals(0, cheetah.goBack(game, 3), "it has not moved yet");
        int at = board.path(GREEN).indexOf(start);
        Piece prey = game.findPiece("green-0");
        prey.place(board, at + 2);
        cheetah.planNextRun(game);
        cheetah.run(game);
        assertEquals(1, cheetah.caught());
        prey.place(board, at);                                  // alone on the square it goes back to
        assertEquals(2, cheetah.goBack(game, 3), "its trail is only two squares long");
        assertEquals(start, cheetah.square());
        assertEquals(1, cheetah.caught());
        assertEquals(Piece.State.TRACK, prey.state());
    }

    @Test
    void theMatchEndsOnlyWhenEveryHeroOfTheTeamIsHome() {
        GameSession game = team(Difficulty.EASY, 2);
        for (Player player : game.players()) {
            int home = game.board().path(player.color()).size() - 1;
            for (Piece piece : player.pieces()) piece.place(game.board(), piece.number() == 3 ? home - 1 : home);
        }
        engine.roll(game, dice(1));
        engine.move(game, "red-3");
        engine.completeMove(game);
        assertEquals(List.of(RED), game.ranking());
        assertNotEquals(GameSession.Phase.FINISHED, game.phase(), "one finished player is not the end of a team match");
        assertEquals(GREEN, game.current().color());
        engine.roll(game, dice(1));
        engine.move(game, "green-3");
        engine.completeMove(game);
        assertEquals(GameSession.Phase.FINISHED, game.phase());
        assertFalse(game.cheetah().hasWon());
        assertTrue(game.events().stream().anyMatch(event -> event.contains("The team won")));
        assertTrue(game.events().stream().noneMatch(event -> event.contains("in place")), "a team has no places");
    }

    /** Whole matches played by the computer: they end, the cheetah runs once in a round, and hearts match the catches. */
    @ParameterizedTest
    @CsvSource({"EASY,2", "EASY,3", "EASY,4", "MEDIUM,2", "MEDIUM,3", "MEDIUM,4", "HARD,2", "HARD,3", "HARD,4"})
    void wholeMatchesEndWithOneResultForTheTeam(Difficulty difficulty, int players) {
        for (int seed = 0; seed < 6; seed++) {
            Random random = new Random(seed);
            GameSession game = engine.startNewGame(difficulty, NAMES.subList(0, players), seed % players,
                    List.of(PlayerColor.values()).subList(0, players), random);
            GameEngine.releaseCheetah(game, new Random(seed));
            CheetahHunt cheetah = game.cheetah();
            Set<String> homes = new HashSet<>();
            for (PlayerColor color : PlayerColor.values()) homes.addAll(game.board().home(color));
            AiLevel level = seed % 2 == 0 ? AiLevel.MEDIUM : AiLevel.EASY;
            int actions = 0;
            while (game.phase() != GameSession.Phase.FINISHED) {
                assertTrue(++actions < 60_000, "the match does not end");
                int caught = cheetah.caught();
                CheetahHunt.Run before = cheetah.lastRun();
                step(game, level, random);
                if (cheetah.lastRun() == before) assertEquals(caught, cheetah.caught());
                else assertTrue(cheetah.caught() - caught <= 1);
                assertFalse(homes.contains(cheetah.square()), "the home paths are closed for the cheetah");
                assertEquals(cheetah.lives() - cheetah.caught(), cheetah.livesLeft());
            }
            boolean everyoneHome = game.players().stream().allMatch(Player::hasFinished);
            assertEquals(!cheetah.hasWon(), everyoneHome);
            assertEquals(0, game.pendingExtraRolls());
            assertTrue(game.legalPieceIds().isEmpty());
        }
    }

    private void step(GameSession game, AiLevel level, Random random) {
        if (game.phase() == GameSession.Phase.ROLL) { engine.roll(game, random); return; }
        if (game.legalPieceIds().isEmpty()) { engine.pass(game); return; }
        String id = AiMoveStrategy.forLevel(level).choose(engine, game, random);
        Piece piece = game.findPiece(id);
        assertEquals(List.of(), engine.move(game, id).captures());
        for (String last = null; game.phase() != GameSession.Phase.FINISHED && piece.state() == Piece.State.TRACK;) {
            String square = piece.squareId(game.board());
            if (square.equals(last)) break;
            last = square;
            String symbol = game.board().cell(square).symbol();
            if (symbol.equals("question")) {
                var question = new Question("q", engine.questionLandingDifficulty(game, id), "c", "p",
                        List.of("a", "b", "c", "d"), 0, "r");
                var pending = engine.beginQuestion(game, id, question);
                List<String> announced = game.cheetah().plan();
                boolean correct = random.nextBoolean();
                game.submitAnswer(pending, correct ? 0 : 1);
                engine.applyPendingQuestion(game, id, pending);
                assertEquals(announced, game.cheetah().plan(), "an answer does not change what the cheetah does");
            } else if (symbol.equals("surprise")) {
                SurpriseOutcome outcome = SurpriseOutcome.draw(random);
                if (outcome == SurpriseOutcome.OPPONENT_BACKWARD) { engine.pushCheetahBack(game, id, random); break; }
                engine.applySurprise(game, id, outcome, random);
            } else break;
        }
        engine.completeMove(game);
    }

    /** The first index on the red path followed by {@code count} plain squares that green uses as well. */
    private static int plainSquares(Board board, int count) {
        List<String> path = board.path(RED);
        for (int i = 1; i < path.size() - count; i++) {
            boolean plain = true;
            for (int k = 0; k <= count; k++) {
                String at = path.get(i + k);
                plain &= !board.isSafe(at) && board.path(GREEN).indexOf(at) > 0 && !board.home(RED).contains(at)
                        && !Set.of("question", "surprise").contains(String.valueOf(board.cell(at).symbol()));
            }
            if (plain) return i;
        }
        throw new AssertionError("no plain squares");
    }

    /** One square on every board: the special die of Medium and Hard must not change the regular one. */
    private static Random dice(int regular) {
        return new Random() {
            private int draw;
            @Override public int nextInt(int bound) { return draw++ == 0 ? regular - 1 : 1; }
            @Override public int nextInt(int origin, int bound) { return origin + nextInt(bound - origin); }
        };
    }
}
