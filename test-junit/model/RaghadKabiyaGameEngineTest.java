package model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.Set;

import static model.GameSession.Phase.FINISHED;
import static model.GameSession.Phase.ROLL;
import static model.Piece.State.CASTLE;
import static model.PlayerColor.BLUE;
import static model.PlayerColor.GREEN;
import static model.PlayerColor.RED;
import static model.SurpriseOutcome.LOSE_NEXT_TURN;
import static model.SurpriseOutcome.RETURN_TO_CASTLE;
import static model.SurpriseOutcome.ULTRABOOST;
import static org.junit.jupiter.api.Assertions.*;

/** Iteration 3, section 2(c). Developer: Raghad Kabiya. */
class RaghadKabiyaGameEngineTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @Test
    @DisplayName("JU-04: A normal move captures only at its destination")
    void capturesAtDestinationButNotOnTheWay() {
        var game = start(Difficulty.EASY, RED, BLUE);
        var mover = place(game, "red-0", "R7-C10", 31);
        var passed = place(game, "blue-0", "R7-C11", 45);
        var victim = place(game, "blue-1", "R7-C12", 46);
        assertFalse(game.board().isSafe("R7-C12"));

        roll(game, 2);
        var move = engine.move(game, mover.id());

        assertEquals(2, move.steps());
        assertEquals("R7-C12", mover.squareId(game.board()));
        assertEquals(List.of("Blue's 2"), move.captures());
        assertEquals("R7-C11", passed.squareId(game.board()));
        assertEquals(CASTLE, victim.state());
        assertEquals("R11-C13", victim.squareId(game.board()));
    }

    @Test
    @DisplayName("JU-08: Three-player ranking follows completion order")
    void ranksByCompletionRatherThanSetupOrder() {
        var game = engine.startNewGame(Difficulty.EASY, List.of("Red", "Blue", "Green"), 0,
                List.of(RED, BLUE, GREEN), new Random(22));
        assertEquals(List.of(RED, BLUE, GREEN), game.players().stream().map(Player::color).toList());
        var dice = new Random(200);
        var rolls = BB02_ROLLS.split("\\s+");
        assertEquals(250, rolls.length);

        for (int index = 0; index < rolls.length; index++) {
            int rollNumber = index + 1;
            String entry = rolls[index];
            assertEquals(entry.charAt(0), game.current().color().name().charAt(0),
                    () -> "Unexpected player at BB-02 roll " + rollNumber);
            if (rollNumber == 233) {
                assertEquals(189, game.turn());
                assertEquals(List.of(3L, 3L, 2L), finishedCounts(game));
                assertEquals("R8-C10", game.findPiece("blue-3").squareId(game.board()));
                assertTrue(game.ranking().isEmpty());
            } else if (rollNumber == 250) {
                assertEquals(204, game.turn());
                assertEquals(List.of(3L, 4L, 2L), finishedCounts(game));
                assertEquals("R10-C8", game.findPiece("red-3").squareId(game.board()));
                assertEquals(List.of(BLUE), game.ranking());
            }
            assertEquals(Character.digit(entry.charAt(1), 10), engine.roll(game, dice).regular(),
                    () -> "Unexpected die at BB-02 roll " + rollNumber);
            switch (entry.charAt(3)) {
                case 'X' -> assertEquals(ROLL, game.phase());
                case 'P' -> engine.pass(game);
                default -> {
                    String id = game.current().color().name().toLowerCase(java.util.Locale.ROOT)
                            + "-" + entry.charAt(3);
                    engine.move(game, id);
                    engine.completeMove(game);
                }
            }
            if (rollNumber == 233) {
                assertEquals(List.of(BLUE), game.ranking());
                assertEquals(List.of(3L, 4L, 2L), finishedCounts(game));
                assertEquals(ROLL, game.phase());
                assertEquals(RED, game.current().color());
                assertEquals(190, game.turn());
            }
        }
        assertEquals(FINISHED, game.phase());
        assertEquals(List.of(BLUE, RED, GREEN), game.ranking());
        assertEquals(List.of(4L, 4L, 2L), finishedCounts(game));
    }

    @Test
    @DisplayName("JU-09: A finishing six cannot produce another roll after game over")
    void terminalSixPreventsFurtherRolls() {
        var game = start(Difficulty.EASY, RED, BLUE);
        var last = stageRedOneSixFromFinishing(game);

        roll(game, 6);
        assertEquals(1, game.pendingExtraRolls());
        assertTrue(engine.move(game, last.id()).finished());
        assertEquals(FINISHED, game.phase());
        assertEquals(List.of(RED, BLUE), game.ranking());
        int turn = game.turn();
        var events = List.copyOf(game.events());
        engine.completeMove(game);
        assertThrows(IllegalStateException.class, () -> roll(game, 1));

        assertEquals(FINISHED, game.phase());
        assertEquals(turn, game.turn());
        assertEquals(events, game.events());
        assertEquals(List.of(RED, BLUE), game.ranking());
        assertEquals("R9-C8", last.squareId(game.board()));
    }

    @Test
    @DisplayName("JU-13: An exact finish does not exclude another full home-lane move")
    void shorterHomeMoveRemainsSelectableAlongsideExactFinish() {
        var game = start(Difficulty.EASY, RED, BLUE);
        var exact = place(game, "red-0", "R11-C8", 54);
        var shorter = place(game, "red-1", "R12-C8", 53);

        roll(game, 2);
        assertEquals(Set.of(exact.id(), shorter.id()), game.legalPieceIds());
        var move = engine.move(game, shorter.id());

        assertEquals(2, move.steps());
        assertFalse(move.finished());
        assertEquals("R10-C8", shorter.squareId(game.board()));
        assertEquals("R11-C8", exact.squareId(game.board()));
        assertEquals(0, game.findPlayer(RED).finishedCount());
    }

    @Test
    @DisplayName("JU-14: A starting-square block remains after a third piece leaves")
    void blockOfThreeRemainsABlockAfterOneLeaves() {
        var game = start(Difficulty.EASY, RED, BLUE);
        for (int i = 0; i < 3; i++) {
            place(game, "red-" + i, "R14-C7", 0);
        }
        var blue = place(game, "blue-0", "R15-C7", 12);
        assertEquals("R14-C7", blue.route(game.board()).get(13));
        assertTrue(game.board().isSafe("R14-C7"));

        roll(game, 1);
        assertEquals("R13-C7", engine.move(game, "red-0").squareId());
        engine.completeMove(game);
        assertEquals(BLUE, game.current().color());
        roll(game, 1);

        assertTrue(game.legalPieceIds().isEmpty());
        assertEquals("R15-C7", blue.squareId(game.board()));
        assertEquals("R14-C7", game.findPiece("red-1").squareId(game.board()));
        assertEquals("R14-C7", game.findPiece("red-2").squareId(game.board()));
    }

    @Test
    @DisplayName("JU-15: A truncated move captures at the actual landing square")
    void capturesBeforeBlockWhenNoFullMoveExists() {
        var game = start(Difficulty.EASY, RED, BLUE, GREEN);
        var mover = place(game, "red-0", "R7-C10", 31);
        var victim = place(game, "green-0", "R7-C12", 20);
        var blockerA = place(game, "blue-0", "R7-C13", 47);
        var blockerB = place(game, "blue-1", "R7-C13", 47);
        assertFalse(game.board().isSafe("R7-C12"));
        assertEquals("R7-C14", mover.route(game.board()).get(35));

        roll(game, 4);
        assertEquals(Set.of(mover.id()), game.legalPieceIds());
        var move = engine.move(game, mover.id());

        assertEquals(2, move.steps());
        assertEquals("R7-C12", mover.squareId(game.board()));
        assertEquals(List.of("Green's 1"), move.captures());
        assertEquals(CASTLE, victim.state());
        assertEquals("R7-C13", blockerA.squareId(game.board()));
        assertEquals("R7-C13", blockerB.squareId(game.board()));
    }

    @Test
    @DisplayName("JU-16: Return to Castle affects only the surprise trigger")
    void returnToCastlePreservesOpponentOnProtectedSurprise() {
        var game = start(Difficulty.MEDIUM, RED, BLUE);
        var trigger = place(game, "red-0", "R10-C17", 25);
        var other = place(game, "blue-0", "R11-C17", 42);
        assertSurprise(game, "R11-C17");

        roll(game, 1, 2);
        var move = engine.move(game, trigger.id());
        assertEquals("R11-C17", move.squareId());
        assertTrue(move.captures().isEmpty());
        assertEquals("R11-C17", other.squareId(game.board()));
        var effect = engine.applySurprise(game, trigger.id(), RETURN_TO_CASTLE, new Random(0));

        assertEquals(RETURN_TO_CASTLE, effect.outcome());
        assertEquals(CASTLE, trigger.state());
        assertEquals("R3-C3", trigger.squareId(game.board()));
        assertEquals("R11-C17", other.squareId(game.board()));
    }

    @Test
    @DisplayName("JU-17: A forced retreat captures relative to the moving opponent")
    void opponentBackwardCapturesThirdPlayersPiece() {
        var game = start(Difficulty.MEDIUM, RED, BLUE, GREEN);
        var trigger = place(game, "red-0", "R10-C17", 25);
        var target = place(game, "blue-0", "R1-C9", 24);
        var victim = place(game, "green-0", "R1-C6", 53);
        assertSurprise(game, "R11-C17");
        assertFalse(game.board().isSafe("R1-C6"));
        assertEquals("R1-C6", target.route(game.board()).get(21));

        roll(game, 1, 2);
        engine.move(game, trigger.id());
        var choice = engine.beginOpponentBackward(game, trigger.id(), faces(5));
        assertEquals(5, choice.die());
        assertTrue(choice.targets().contains(target.id()));
        var move = engine.applyOpponentBackward(game, target.id());

        assertEquals(-3, move.steps());
        assertEquals("R1-C6", target.squareId(game.board()));
        assertEquals(List.of("Green's 1"), move.captures());
        assertEquals(CASTLE, victim.state());
        assertEquals("R11-C17", trigger.squareId(game.board()));
    }

    @Test
    @DisplayName("JU-18: A nonterminal finishing six hands play to the next player")
    void finishingPlayerCannotSpendSixBonusInAnActiveMatch() {
        var game = start(Difficulty.EASY, RED, BLUE, GREEN);
        var last = stageRedOneSixFromFinishing(game);

        roll(game, 6);
        assertEquals(1, game.pendingExtraRolls());
        assertTrue(engine.move(game, last.id()).finished());
        assertEquals(List.of(RED), game.ranking());
        assertNotEquals(FINISHED, game.phase());
        engine.completeMove(game);

        assertEquals(ROLL, game.phase());
        assertEquals(GREEN, game.current().color());
        assertEquals(2, game.turn());
        assertEquals(0, game.pendingExtraRolls());
        assertEquals(List.of(RED), game.ranking());
        assertEquals(List.of(4L, 0L, 0L), finishedCounts(game));
    }

    @Test
    @DisplayName("JU-19: A legal chain earning two rolls loses exactly one")
    void lossCancelsOneOfTwoEarnedRollsWithoutSkippingNextTurn() {
        var game = start(Difficulty.MEDIUM, RED, BLUE);
        var first = place(game, "red-0", "R5-C17", 20);
        var second = place(game, "red-1", "R16-C17", 31);
        assertSurprise(game, "R11-C17");
        assertSurprise(game, "R17-C12");

        roll(game, 6, 2);
        assertEquals("R11-C17", engine.move(game, first.id()).squareId());
        engine.applySurprise(game, first.id(), ULTRABOOST, new Random(0));
        engine.completeMove(game);
        assertTrue(roll(game, 6, 2).ultraBoost());
        assertEquals("R17-C12", engine.move(game, second.id()).squareId());
        assertEquals(2, game.pendingExtraRolls());
        assertEquals(1, game.consecutiveSixes());

        engine.applySurprise(game, second.id(), LOSE_NEXT_TURN, new Random(0));
        assertEquals(1, game.pendingExtraRolls());
        engine.completeMove(game);
        assertEquals(RED, game.current().color());
        assertFalse(roll(game, 1, 1).ultraBoost());
        engine.pass(game);
        assertEquals(BLUE, game.current().color());
        roll(game, 1, 1);
        engine.pass(game);

        assertEquals(RED, game.current().color());
        assertEquals(3, game.turn());
        assertEquals(ROLL, game.phase());
        assertEquals(0, game.pendingExtraRolls());
    }

    private GameSession start(Difficulty difficulty, PlayerColor... colors) {
        return engine.start(difficulty, List.of(colors).stream().map(PlayerColor::label).toList(),
                0, List.of(colors));
    }

    private static Piece place(GameSession game, String id, String square, int routeIndex) {
        var piece = game.findPiece(id);
        assertEquals(square, piece.route(game.board()).get(routeIndex));
        piece.place(game.board(), routeIndex);
        return piece;
    }

    private static void assertSurprise(GameSession game, String square) {
        assertEquals("surprise", game.board().cell(square).symbol());
        assertTrue(game.board().isSafe(square));
    }

    private static Piece stageRedOneSixFromFinishing(GameSession game) {
        for (int i = 0; i < 3; i++) {
            place(game, "red-" + i, "R9-C8", 56);
        }
        var last = place(game, "red-3", "R15-C8", 50);
        assertEquals(6, last.route(game.board()).size() - 1 - last.pathIndex());
        assertEquals(3, game.findPlayer(RED).finishedCount());
        assertTrue(game.ranking().isEmpty());
        return last;
    }

    private static List<Long> finishedCounts(GameSession game) {
        return game.players().stream().map(Player::finishedCount).toList();
    }

    private DiceRoll roll(GameSession game, int... results) {
        return engine.roll(game, faces(results));
    }

    private static Random faces(int... results) {
        return new Random(0) {
            private int index;

            @Override
            public int nextInt(int bound) {
                assertTrue(index < results.length, "Unexpected extra die draw");
                int face = results[index++];
                assertTrue(face >= 1 && face <= bound, "Scripted face must be on the die");
                return face - 1;
            }
        };
    }

    // BB-02 approved route, rolls 1–250. Each entry is player, die, and piece/P (pass)/X (third six).
    private static final String BB02_ROLLS = """
            R6/0 R2/0 G5/P B4/P R5/0 G4/P B1/P R6/0 R5/0 G5/P
            B6/0 B3/0 R3/0 G4/P B6/0 B5/0 R3/0 G1/P B2/0 R5/0
            G5/P B5/0 R4/0 G2/P B4/0 R2/0 G3/P B2/0 R6/0 R5/0
            G3/P B2/0 R2/0 G3/P B4/0 R1/0 G2/P B4/0 R1/0 G1/P
            B6/0 B2/0 R2/0 G3/P B3/0 R5/P G5/P B1/0 R1/0 G4/P
            B2/0 R2/0 G6/0 G5/0 B1/0 R5/P G4/0 B4/0 R3/P G6/0
            G6/0 G4/0 B6/1 B3/1 R6/1 R3/1 G6/0 G4/0 B2/1 R1/0
            G5/0 B4/1 R2/1 G3/0 B3/1 R1/1 G5/0 B6/1 B6/1 B4/1
            R5/1 G4/0 B4/1 R4/1 G2/0 B2/1 R1/1 G6/1 G6/1 G5/1
            B4/1 R1/1 G1/0 B2/1 R4/1 G1/0 B2/1 R6/1 R6/1 R6/X
            G3/1 B6/1 B5/1 R3/1 G4/1 B6/2 B6/2 B3/1 R5/1 G4/1
            B5/2 R5/1 G2/1 B6/2 B3/2 R1/1 G1/1 B3/2 R5/1 G6/1
            G6/1 G4/1 B3/2 R4/1 G2/1 B5/2 R1/P G6/1 G5/1 B4/2
            R2/P G5/P B4/2 R4/P G6/2 G6/2 G4/2 B4/2 R1/P G5/2
            B3/2 R1/P G2/1 B1/2 R6/2 R3/2 G4/2 B2/2 R2/2 G2/2
            B3/2 R4/2 G2/2 B6/3 B2/2 R6/2 R6/2 R4/2 G5/2 B3/3
            R2/2 G2/2 B2/2 R3/2 G3/2 B6/3 B5/3 R3/2 G1/2 B3/3
            R6/2 R2/2 G5/2 B5/3 R5/2 G1/2 B6/3 B6/3 B3/3 R6/2
            R5/P G2/2 B1/3 R2/2 G1/2 B6/3 B5/3 R1/2 G5/2 B5/3
            R5/P G5/2 B6/P B3/P R3/P G5/P B5/P R2/P G6/3 G4/3
            B3/P R4/P G4/3 B4/P R6/3 R2/3 G2/3 B3/P R4/3 G1/3
            B4/P R1/2 G5/3 B6/P B4/P R1/3 G4/3 B1/3 R5/3 G1/3
            B6/P B2/P R6/3 R4/3 G2/3 B3/P R6/3 R1/3 G3/3 B5/P
            R3/3 G3/3 B1/3 R5/3 G3/3 R3/3 G6/3 G1/3 R4/3 G2/3
            R5/3 G3/3 R1/3 G2/3 R3/3 G6/3 G1/3 R2/3 G2/2 R1/3
            """.strip();
}
