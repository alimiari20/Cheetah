package model;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** A turn with an open question, surprise or extra roll: nothing may jump over it, and nothing of it may stay behind. */
class PendingEffectsTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    private GameSession match(Difficulty difficulty) {
        return engine.start(difficulty, List.of("Ana", "Ben", "Cid"), 0, List.of(RED, GREEN, YELLOW));
    }

    /** Ana's first hero has just landed on a square of this kind. */
    private GameSession landedOn(String symbol) {
        GameSession game = match(Difficulty.MEDIUM);
        List<String> path = game.board().path(RED);
        int at = 4;
        while (!symbol.equals(game.board().cell(path.get(at)).symbol())) at++;
        game.findPiece("red-0").place(game.board(), at - 1);
        engine.roll(game, dice(1, 2));
        engine.move(game, "red-0");
        return game;
    }

    private Question question(GameSession game) {
        return new Question("q", engine.questionLandingDifficulty(game, "red-0"), "c", "p", List.of("a", "b", "c", "d"), 0, "r");
    }

    @ParameterizedTest
    @ValueSource(strings = {"question", "surprise"})
    void nothingElseHappensBeforeTheSquareIsResolved(String symbol) {
        GameSession game = landedOn(symbol);
        Piece hero = game.findPiece("red-0");
        int at = hero.pathIndex();
        List<String> events = List.copyOf(game.events());
        for (Executable action : List.<Executable>of(() -> engine.pass(game), () -> engine.timeOut(game),
                () -> engine.completeMove(game), () -> engine.shiftPiece(game, hero, 1))) {
            assertThrows(IllegalStateException.class, action);
        }
        assertEquals(symbol.equals("surprise") ? IllegalStateException.class : IllegalArgumentException.class,
                assertThrows(RuntimeException.class, () -> engine.move(game, "red-0")).getClass());
        game.phase(GameSession.Phase.ROLL);
        assertThrows(IllegalStateException.class, () -> engine.roll(game, new Random(1)));
        assertEquals(at, hero.pathIndex());
        assertEquals(events, game.events(), "a refused action leaves no record");
        assertEquals(RED, game.current().color());
    }

    @Test
    void aSquareThatWasLeftBehindAsksNothing() {
        GameSession game = landedOn("question");
        var pending = engine.beginQuestion(game, "red-0", question(game));
        game.submitAnswer(pending, 0);
        assertThrows(IllegalStateException.class, () -> engine.pass(game), "the answer still has to be applied");
        engine.applyPendingQuestion(game, "red-0", pending);
        engine.completeMove(game);
        assertEquals(GREEN, game.current().color());
    }

    @Test
    void anImmediateSurpriseRollIsAnnouncedAndUsedOnce() {
        GameSession game = landedOn("surprise");
        engine.applySurprise(game, "red-0", SurpriseOutcome.ULTRABOOST, new Random(1));
        engine.completeMove(game);
        assertEquals("Immediate surprise UltraBoost roll!", game.status());
        assertNull(game.dice());
        assertEquals(RED, game.current().color());
        engine.roll(game, dice(2, 1));
        assertTrue(last(game).contains("Ana used an immediate surprise UltraBoost and rolled "), last(game));
        assertTrue(game.isSurpriseRollInProgress());
        assertFalse(game.isUltraNextRoll());
        if (game.legalPieceIds().isEmpty()) engine.pass(game);
        assertFalse(game.isSurpriseRollInProgress());
        assertEquals(GREEN, game.current().color());
        assertEquals(0, game.consecutiveSixes(), "a surprise roll is not one of three sixes");
    }

    @Test
    void anExtraRollAfterASurpriseRollIsAnOrdinaryRoll() {
        GameSession game = match(Difficulty.MEDIUM);
        game.ultraNextRoll(true);
        engine.roll(game, dice(6, 1));
        assertTrue(game.isSurpriseRollInProgress());
        engine.move(game, "red-0");
        engine.completeMove(game);
        assertEquals(RED, game.current().color());
        assertFalse(game.isSurpriseRollInProgress());
        engine.roll(game, dice(2, 3));
        assertEquals(4, game.dice().movement(), "Boost and not UltraBoost");
        assertFalse(game.dice().ultraBoost());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void theThirdSixAndTheEndOfTimeCancelEverythingThatWaits(boolean timeOut) {
        GameSession game = match(Difficulty.EASY);
        if (timeOut) engine.roll(game, dice(6, 1)); else game.consecutiveSixes(2);
        game.pendingExtraRolls(2);
        if (timeOut) {
            game.ultraNextRoll(true);
            game.surpriseRollInProgress(true);
            engine.timeOut(game);
        } else engine.roll(game, dice(6, 1));
        assertEquals(GREEN, game.current().color());
        assertEquals(0, game.pendingExtraRolls());
        assertFalse(game.isUltraNextRoll() || game.isSurpriseRollInProgress());
        assertEquals(0, game.consecutiveSixes());
    }

    @ParameterizedTest
    @ValueSource(strings = {"third six", "time", "no move"})
    void anInterruptedPlayerContinuesAfterTheEffectOnAnOpponent(String ending) {
        GameSession game = match(Difficulty.EASY);
        engine.roll(game, dice(6, 1));
        engine.move(game, "red-0");                                              // Ana still has an extra roll
        game.findPiece("green-0").place(game.board(), 5);
        engine.beginOpponentEffect(game, "green-0");
        assertEquals(GREEN, game.current().color());
        if (ending.equals("third six")) {
            game.consecutiveSixes(2);
            game.pendingExtraRolls(1);
            engine.roll(game, dice(6, 1));
        } else if (ending.equals("time")) {
            game.pendingExtraRolls(1);
            game.ultraNextRoll(true);
            engine.timeOut(game);
        } else {
            game.findPiece("green-0").returnCastle();
            engine.roll(game, dice(2, 1));
            engine.pass(game);
        }
        assertFalse(game.hasTemporaryEffectPlayer());
        assertEquals(RED, game.current().color());
        assertEquals(GameSession.Phase.ROLL, game.phase());
        assertEquals("Ana gets an extra roll!", game.status());
        assertEquals(0, game.pendingExtraRolls());
        assertFalse(game.isUltraNextRoll());
    }

    @Test
    void anEffectOnAnOpponentIsForAnotherPlayerOfThisMatch() {
        GameSession game = match(Difficulty.EASY);
        assertThrows(IllegalStateException.class, () -> engine.finishOpponentEffect(game));
        assertThrows(NullPointerException.class, () -> engine.beginOpponentEffect(game, "blue-0"));
        assertThrows(IllegalArgumentException.class, () -> engine.beginOpponentEffect(game, "red-0"));
        game.currentPlayer(1);
        engine.beginOpponentEffect(game, "red-0");
        assertEquals(RED, game.current().color(), "also the first player can be the opponent");
        assertEquals(1, game.temporaryEffectDepth());
        engine.finishOpponentEffect(game);
        assertEquals(GREEN, game.current().color());
        assertEquals(0, game.temporaryEffectDepth());
        game.phase(GameSession.Phase.FINISHED);
        assertThrows(IllegalStateException.class, () -> engine.beginOpponentEffect(game, "red-0"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"question", "surprise"})
    void anEffectDoesNotEndBeforeItsSquareIsResolved(String symbol) {
        GameSession game = landedOn(symbol);
        // Keep the arrival of red-0, and make the effect belong to Ben.
        Piece hero = game.findPiece("red-0");
        game.beginTemporaryEffect(1);
        game.recordArrival(hero, hero.pathIndex() - 1);
        assertThrows(IllegalStateException.class, () -> engine.finishOpponentEffect(game));
        assertTrue(game.hasTemporaryEffectPlayer());
    }

    @ParameterizedTest
    @CsvSource({"EASY,true", "EASY,false", "MEDIUM,true", "MEDIUM,false", "HARD,true", "HARD,false"})
    void anOpponentWhoAnswersMovesTheirOwnHero(Difficulty difficulty, boolean correct) {
        GameSession game = match(Difficulty.EASY);
        Question question = new Question("q", difficulty, "c", "p", List.of("a", "b", "c", "d"), 0, "r");
        game.findPiece("green-0").place(game.board(), 10);
        assertThrows(IllegalStateException.class, () -> engine.resolveOpponentQuestion(game, "green-0", question, correct));
        engine.beginOpponentEffect(game, "green-0");
        assertThrows(IllegalStateException.class, () -> engine.resolveOpponentQuestion(game, "yellow-0", question, correct));
        int steps = (difficulty.ordinal() + 1) * (correct ? 1 : -1);
        assertEquals(steps, engine.resolveOpponentQuestion(game, "green-0", question, correct).steps());
        assertEquals(10 + steps, game.findPiece("green-0").pathIndex());
        assertTrue(last(game).endsWith("Ben answered " + (correct ? "correctly" : "incorrectly") + " ("
                + difficulty.name().toLowerCase() + "). Shifted " + steps + " squares."), last(game));
    }

    @Test
    void onlyThePlayerOfTheTurnOrOfTheEffectAnswers() {
        GameSession game = match(Difficulty.EASY);
        Question question = new Question("q", Difficulty.EASY, "c", "p", List.of("a", "b", "c", "d"), 0, "r");
        for (String id : List.of("red-0", "green-0", "yellow-0")) game.findPiece(id).place(game.board(), 10);
        assertThrows(IllegalArgumentException.class, () -> engine.resolveQuestion(game, "green-0", question, true));
        engine.resolveQuestion(game, "red-0", question, true);
        assertTrue(last(game).endsWith("Ana answered correctly (easy). Shifted 1 squares."), last(game));
        engine.beginOpponentEffect(game, "green-0");
        game.currentPlayer(0);                                                   // the effect alone gives Ben the right
        assertThrows(IllegalArgumentException.class, () -> engine.resolveQuestion(game, "yellow-0", question, true));
        engine.resolveQuestion(game, "green-0", question, false);
        assertEquals(9, game.findPiece("green-0").pathIndex());
    }

    @Test
    void aFinishedMatchKeepsNoRollAndNoSelection() {
        GameSession game = engine.start(Difficulty.EASY, List.of("Ana", "Ben"), 0, List.of(RED, GREEN));
        int home = game.board().path(RED).size() - 1;
        for (Piece hero : game.findPlayer(RED).pieces()) hero.place(game.board(), hero.number() == 0 ? home - 1 : home);
        game.pendingExtraRolls(1);
        game.ultraNextRoll(true);
        game.mutableLegalMoves().add("red-0");
        engine.shiftPiece(game, game.findPiece("red-0"), 1);
        assertEquals(GameSession.Phase.FINISHED, game.phase());
        assertEquals(0, game.pendingExtraRolls());
        assertFalse(game.isUltraNextRoll());
        assertTrue(game.legalPieceIds().isEmpty());
        assertEquals(0, engine.shiftPiece(game, game.findPiece("green-0"), 1).steps());
        engine.completeMove(game);
        engine.timeOut(game);
        assertTrue(last(game).endsWith("Game over! Winner: Ana."), last(game));
    }

    @ParameterizedTest
    @EnumSource(SurpriseOutcome.class)
    void aSurpriseCannotActWithoutTheEngine(SurpriseOutcome outcome) {
        GameSession game = match(Difficulty.MEDIUM);
        Piece hero = game.findPiece(outcome == SurpriseOutcome.OPPONENT_BACKWARD ? "green-0" : "red-0");
        hero.place(game.board(), 12);
        SurpriseCommand command = outcome == SurpriseOutcome.OPPONENT_BACKWARD
                ? SurpriseCommands.opponentBackward(engine, game, hero, 6)
                : SurpriseCommands.immediate(engine, game, hero, outcome);
        assertThrows(IllegalStateException.class, command::execute);
        assertEquals(12, hero.pathIndex());
        assertFalse(game.isUltraNextRoll() || game.hasSkippedTurn(RED));
    }

    @Test
    void theEngineRefusesImpossibleRequests() {
        GameSession game = match(Difficulty.EASY);
        Piece hero = game.findPiece("red-0");
        assertThrows(IllegalStateException.class, () -> engine.stepsFor(game, hero), "before a roll");
        assertThrows(IllegalArgumentException.class, () -> engine.moveBackward(game, hero, -1));
        assertEquals(0, engine.moveBackward(game, hero, 0).steps());
        assertThrows(IllegalArgumentException.class, () -> engine.start(Difficulty.EASY, List.of("A", "B"), 2, List.of(RED, GREEN)));
        assertThrows(IllegalArgumentException.class, () -> hero.place(game.board(), -1));
        assertThrows(IllegalArgumentException.class, () -> hero.place(game.board(), game.board().path(RED).size()));
        assertThrows(IllegalArgumentException.class, () -> game.board().withCells(Map.of()), "a board without squares");
        assertFalse(game.board().isSafe("R99-C99"));
        assertFalse(CheetahHunt.isExposed(game, hero), "nobody is in danger in the castle");
    }

    @Test
    void theDiceAreDescribedAsTheyAreShown() {
        DiceRoll plain = new DiceRoll(4, 1, 1, 4, false), boost = new DiceRoll(4, 3, 2, 8, false), ultra = new DiceRoll(4, 6, 5, 20, true);
        assertEquals("Regular: 4    •    Move: 4", plain.description(Difficulty.EASY));
        assertEquals("Regular: 4    •    Boost: 3    •    ×2    •    Move: 8", boost.description(Difficulty.MEDIUM));
        assertEquals("Regular: 4    •    Ultra: 6    •    ×5    •    Move: 20", ultra.description(Difficulty.HARD));
        assertEquals("Regular: 4    •    Ultra: 6    •    ×5    •    Move: 20", ultra.description(Difficulty.EASY), "a surprise roll");
    }

    @Test
    void theCheetahGoesBackOneSquareWhenTheDieSaysSo() {
        GameSession game = engine.start(Difficulty.HARD, List.of("Ana", "Ben"), 0, List.of(RED, GREEN));
        GameEngine.releaseCheetah(game, new Random(1));
        game.findPiece("green-0").place(game.board(), 0);
        game.cheetah().planNextRun(game);
        List<String> route = game.cheetah().run(game).route();
        assertEquals(5, route.size());
        assertEquals(1, game.cheetah().goBack(game, 1));
        assertEquals(route.get(3), game.cheetah().square());
        GameSession medium = landedOn("surprise");
        medium.cheetah(new CheetahHunt(medium.board(), new Random(1)));
        assertEquals("Surprise: The cheetah stays where it is.", engine.pushCheetahBack(medium, "red-0", new Random(1)).message());
    }

    @Test
    void aTurnCannotBePassedBeforeTheRoll() {
        GameSession game = match(Difficulty.EASY);
        assertThrows(IllegalStateException.class, () -> engine.pass(game));
        assertEquals(RED, game.current().color());
    }

    @Test
    void aCancelledThirdSixMovesNobodyAndNeedsNoExplanation() {
        GameSession game = match(Difficulty.EASY);
        engine.roll(game, dice(6, 1));
        game.mutableLegalMoves().clear();
        assertFalse(engine.calculateLegalMoves(game).isEmpty());
        assertNotNull(GameEngine.moveBlock(game, game.findPiece("red-0")));
        game.consecutiveSixes(3);
        assertEquals(Set.of(), engine.calculateLegalMoves(game));
        assertNull(GameEngine.moveBlock(game, game.findPiece("red-0")));
    }

    private static String last(GameSession game) { return game.events().get(game.events().size() - 1); }

    private static Random dice(int regular, int special) {
        return new Random() {
            private int draw;
            @Override public int nextInt(int bound) { return (draw++ == 0 ? regular : special) - 1; }
        };
    }
}
