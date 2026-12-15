package model;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Raghad Tarabeh / Iteration 3: integration tests with stubs and a driver (Practice 5).
 * Stub: replaces a part that is called (board loader, dice, screen, AI model).
 * Driver: replaces the part that calls (the game window) and plays the game through the engine.
 */
class StubsAndDriverTest {
    private GameEngine engine;
    private GameSession game;
    private ScreenStub screen;

    @BeforeEach
    void setUp() {
        engine = new GameEngine(new BoardRepository());
        game = engine.start(Difficulty.EASY, List.of("Raghad", "Lana"));
        screen = new ScreenStub();
        game.addObserver(screen);
    }

    @AfterEach
    void tearDown() {
        game.removeObserver(screen);
    }

    /** Stub of java.util.Random: gives the die faces we choose, in order. */
    private static final class DiceStub extends Random {
        private static final long serialVersionUID = 1L;
        private final Queue<Integer> faces;
        DiceStub(Integer... faces) { this.faces = new ArrayDeque<>(Arrays.asList(faces)); }
        @Override public int nextInt(int bound) { return faces.remove() - 1; }
    }

    /** Stub of the game window: only remembers the events it was told about. */
    private static final class ScreenStub implements GameObserver {
        private final List<GameEvent> events = new ArrayList<>();
        @Override public void update(GameEvent event) { events.add(event); }
    }

    /** Stub of BoardRepository: remembers which level was asked for and returns one known board. */
    private static final class BoardLoaderStub {
        private final List<Difficulty> requests = new ArrayList<>();
        private final Board board = new BoardRepository().load(Difficulty.EASY);
        Board load(Difficulty difficulty) { requests.add(difficulty); return board; }
    }

    // UT-RT-97
    @Test
    void factoryAsksTheBoardLoaderOnceForItsOwnLevel() {
        var loader = new BoardLoaderStub();
        BoardFactory factory = new BoardFactory(loader::load) {
            @Override public Difficulty difficulty() { return Difficulty.EASY; }
            @Override public Board createBoard(Random random) { return randomBoard(random); }
        };
        Board created = factory.createBoard(new Random(1));
        assertEquals(List.of(Difficulty.EASY), loader.requests);
        assertEquals(loader.board.size(), created.size());
    }

    // UT-RT-98
    @Test
    void diceStubWithSixLetsAHeroLeaveTheCastle() {
        engine.roll(game, new DiceStub(6));
        assertEquals(4, game.legalPieceIds().size());
    }

    // UT-RT-99
    @Test
    void diceStubWithFiveKeepsEveryHeroInTheCastle() {
        engine.roll(game, new DiceStub(5));
        assertEquals(0, game.legalPieceIds().size());
    }

    // UT-RT-100
    @Test
    void diceStubShowsTheBoostCalculation() {
        DiceRoll roll = new BoostDiceStrategy().roll(new DiceStub(4, 3));   // multiplier = 3 - 1
        assertEquals(new DiceRoll(4, 3, 2, 8, false), roll);
    }

    // UT-RT-101
    @Test
    void screenStubIsToldAboutAnAnsweredQuestion() {
        Question question = question("Q1", "Who orders the backlog?");
        game.submitAnswer(question, 0);
        assertEquals(List.of(new GameEvent.QuestionAnswered(question, 0, true)), screen.events);
    }

    // UT-RT-102
    @Test
    void aiModelStubFindsAQuestionWithTheSameMeaning() throws IOException {
        var analysis = new QuestionAnalysis(prompt -> new float[] {1, 0});   // every text gets the same meaning
        var match = analysis.duplicate(question("N1", "Who orders the backlog?"),
                List.of(question("Q1", "Who sorts the product list?"))).orElseThrow();
        assertEquals("Q1", match.existing().id());
    }

    // UT-RT-103
    @Test
    void brokenAiModelStubLeavesOnlyTheExactTextCheck() throws IOException {
        var analysis = new QuestionAnalysis(prompt -> { throw new IOException("no model"); });
        var result = analysis.checkDuplicate(question("N1", "Who orders the backlog?"),
                List.of(question("Q1", "Who sorts the product list?")));
        assertTrue(result.textOnly());
    }

    // UT-RT-104
    @Test
    @Timeout(10)
    void driverPlaysAWholeGameWithoutTheGameWindow() {
        Random dice = new Random(2026);
        while (game.phase() != GameSession.Phase.FINISHED) {
            if (game.phase() == GameSession.Phase.ROLL) engine.roll(game, dice);
            else if (game.legalPieceIds().isEmpty()) engine.pass(game);
            else engine.move(game, game.legalPieceIds().iterator().next());
        }
        Player winner = game.findPlayer(game.ranking().get(0));
        assertTrue(winner.pieces().stream().allMatch(piece -> piece.state() == Piece.State.FINISHED),
                "the winner has all four heroes at home");
    }

    private static Question question(String id, String text) {
        return new Question(id, Difficulty.EASY, "Scrum", text, List.of("A1", "B1", "C1", "D1"), 0, "Because.");
    }
}
