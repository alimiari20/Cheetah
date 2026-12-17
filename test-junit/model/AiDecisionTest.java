package model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Raghad Tarabeh / Iteration 3: how the computer players answer questions and choose a piece.
 * The chance of looking for the best answer depends on the AI level and on the question level.
 */
class AiDecisionTest {
    private static final String PROMPT = "Which activity is part of software maintenance?";
    /** Only the answer at index 2 shares a keyword ("maintenance") with the prompt. */
    private static final List<String> CHOICES = List.of("Drawing", "Selling", "Corrective maintenance", "Hiring");
    private static final int MATCHING = 2;

    private GameEngine engine;
    private GameSession game;

    @BeforeEach
    void setUp() {
        engine = new GameEngine(new BoardRepository());
        game = engine.start(Difficulty.EASY, List.of("Computer", "Human"));
    }

    /** Stub: the draw out of 100 is fixed; every other random choice takes the first option. */
    private static Random draw(int outOfHundred) {
        return new Random() {
            private static final long serialVersionUID = 1L;
            @Override public int nextInt(int bound) { return bound == 100 ? outOfHundred : 0; }
        };
    }

    /** Stub: the regular die shows the given face. */
    private static Random die(int face) {
        return new Random() {
            private static final long serialVersionUID = 1L;
            @Override public int nextInt(int bound) { return face - 1; }
        };
    }

    private Piece place(String id, int index) {
        Piece piece = game.findPiece(id);
        piece.place(game.board(), index);
        return piece;
    }

    /** Puts a piece of the second player on the square that red reaches at the given path index. */
    private void placeOpponentOnRedSquare(int redIndex) {
        Piece opponent = game.players().get(1).pieces().get(0);
        String square = game.board().path(PlayerColor.RED).get(redIndex);
        opponent.place(game.board(), game.board().path(opponent.color()).indexOf(square));
    }

    // UT-RT-105
    @ParameterizedTest
    @CsvSource({"MEDIUM, EASY, 65", "MEDIUM, MEDIUM, 45", "MEDIUM, HARD, 25",
            "HARD, EASY, 90", "HARD, MEDIUM, 75", "HARD, HARD, 55"})
    void aDrawBelowTheChanceFindsTheMatchingAnswer(AiLevel level, Difficulty question, int chance) {
        assertEquals(MATCHING, AiMoveStrategy.answer(level, question, PROMPT, CHOICES, draw(chance - 1)));
    }

    // UT-RT-106
    @ParameterizedTest
    @CsvSource({"MEDIUM, EASY, 65", "MEDIUM, MEDIUM, 45", "MEDIUM, HARD, 25",
            "HARD, EASY, 90", "HARD, MEDIUM, 75", "HARD, HARD, 55"})
    void aDrawAtTheChanceIsOnlyAGuess(AiLevel level, Difficulty question, int chance) {
        assertEquals(0, AiMoveStrategy.answer(level, question, PROMPT, CHOICES, draw(chance)));
    }

    // UT-RT-107
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void theEasyComputerAlwaysGuesses(Difficulty question) {
        assertEquals(0, AiMoveStrategy.answer(AiLevel.EASY, question, PROMPT, CHOICES, draw(0)));
    }

    // UT-RT-108
    @Test
    void aHumanHasNoComputerStrategy() {
        assertThrows(IllegalArgumentException.class, () -> AiMoveStrategy.forLevel(AiLevel.HUMAN));
    }

    // UT-RT-109
    @ParameterizedTest
    @EnumSource(value = AiLevel.class, names = {"MEDIUM", "HARD"})
    void theComputerPrefersACaptureToALongerWay(AiLevel level) {
        place("red-0", 7);
        place("red-1", 20);
        placeOpponentOnRedSquare(10);   // an ordinary square, so the piece can be captured
        engine.roll(game, die(3));
        assertEquals("red-0", AiMoveStrategy.forLevel(level).choose(engine, game, draw(0)));
    }

    // UT-RT-110
    @ParameterizedTest
    @EnumSource(value = AiLevel.class, names = {"MEDIUM", "HARD"})
    void theComputerPrefersFinishingToACapture(AiLevel level) {
        int finish = game.board().path(PlayerColor.RED).size() - 1;
        place("red-0", 7);
        place("red-1", finish - 3);
        placeOpponentOnRedSquare(10);   // an ordinary square, so the piece can be captured
        engine.roll(game, die(3));
        assertEquals("red-1", AiMoveStrategy.forLevel(level).choose(engine, game, draw(0)));
    }
}
