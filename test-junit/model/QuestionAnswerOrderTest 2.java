package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class QuestionAnswerOrderTest {
    private static final List<String> CHOICES = List.of("Correct", "First distractor", "Second distractor",
            "Third distractor");
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void correctAnswerCanAppearAtEveryPosition(int position) {
        Question original = question("easy", Difficulty.EASY);
        var presentation = bank(original, moveFirstChoiceTo(position)).nextForPlay(Difficulty.EASY);
        Question displayed = presentation.displayed();

        assertSame(original, presentation.original());
        assertEquals(original.id(), displayed.id());
        assertEquals(original.difficulty(), displayed.difficulty());
        assertEquals(original.category(), displayed.category());
        assertEquals(original.text(), displayed.text());
        assertEquals(original.explanation(), displayed.explanation());
        assertEquals(4, displayed.choices().size());
        assertEquals(new HashSet<>(CHOICES), new HashSet<>(displayed.choices()));
        assertEquals(position, displayed.correctIndex());
        assertEquals("Correct", displayed.choices().get(position));
        assertEquals(CHOICES, original.choices());
        assertEquals(0, original.correctIndex());

        var game = engine.start(Difficulty.EASY, List.of("Red", "Green"));
        List<GameEvent> events = new ArrayList<>();
        game.addObserver(events::add);
        var piece = game.findPiece("red-0");
        for (int originalIndex = 0; originalIndex < CHOICES.size(); originalIndex++) {
            int displayedIndex = presentation.displayIndex(originalIndex);
            assertEquals(CHOICES.get(originalIndex), displayed.choices().get(displayedIndex));
            piece.place(game.board(), 10);
            game.submitAnswer(displayed, displayedIndex);
            var answer = assertInstanceOf(GameEvent.QuestionAnswered.class, events.get(originalIndex));
            assertEquals(new GameEvent.QuestionAnswered(displayed, displayedIndex, originalIndex == 0), answer);
            engine.resolveQuestion(game, piece.id(), displayed, answer.correct());
            assertEquals(originalIndex == 0 ? 11 : 9, piece.pathIndex());
        }
        assertEquals(4, events.size());
    }

    @Test
    void remapsNonFirstAnswerByIndexEvenWhenChoiceTextIsDuplicated() {
        Question original = new Question("duplicate", Difficulty.EASY, "Fixture", "Pick a choice",
                List.of("Same", "Other", "Same", "Another"), 2, "Fixture explanation");
        var presentation = bank(original, moveFirstChoiceTo(2)).nextForPlay(Difficulty.EASY);

        assertEquals(0, presentation.displayed().correctIndex());
        assertEquals(0, presentation.displayIndex(2));
        assertEquals(2, presentation.displayIndex(0));
        assertEquals("Same", presentation.displayed().choices().get(0));
        assertEquals("Same", presentation.displayed().choices().get(2));
    }

    @Test
    void shufflingKeepsTheSameDrawSequenceAcrossDifficultyCycles() {
        List<Question> questions = Difficulty.questionLevels().stream()
                .flatMap(level -> List.of(question(level + "-1", level), question(level + "-2", level),
                        question(level + "-3", level)).stream())
                .toList();
        var original = new QuestionBank(new Random(52), questions);
        var shuffled = new QuestionBank(new Random(52), questions, new Random(99));

        for (int cycle = 0; cycle < 2; cycle++) {
            for (var level : Difficulty.questionLevels()) {
                var ids = new HashSet<String>();
                for (int draw = 0; draw < 3; draw++) {
                    var presentation = shuffled.nextForPlay(level);
                    assertEquals(original.next(level), presentation.original());
                    assertEquals(presentation.original().id(), presentation.displayed().id());
                    assertTrue(ids.add(presentation.displayed().id()));
                }
            }
        }
        assertEquals(questions, shuffled.all());
    }

    @Test
    void replayRoundTripsTheDisplayedQuestionAndMappedAiSelection(@TempDir Path directory) throws Exception {
        Question original = question("replay", Difficulty.EASY);
        var presentation = bank(original, moveFirstChoiceTo(3)).nextForPlay(Difficulty.EASY);
        var displayed = presentation.displayed();
        var game = engine.start(Difficulty.EASY, List.of("Red", "Green"));
        var recorder = new ReplayRecorder(game, Map.of(PlayerColor.RED, AiLevel.EASY));
        var aiRandom = new Random() {
            @Override public int nextInt(int bound) {
                return 0;
            }
        };
        int originalSelection = AiMoveStrategy.answer(AiLevel.EASY, original.difficulty(), original.text(),
                original.choices(), aiRandom);
        int selected = presentation.displayIndex(originalSelection);
        assertEquals(3, selected);
        var answer = new Replay.Answer(displayed, selected, true);
        recorder.record(Replay.Kind.QUESTION, null, answer, null, 0);
        for (var piece : game.current().pieces()) engine.finishPieceDirectly(game, piece);

        var history = new HistoryRepository(directory.resolve("history.csv"));
        var repository = new ReplayRepository(history);
        var receipt = history.save(game);
        repository.save(receipt, recorder.complete());
        var loaded = repository.load(receipt).orElseThrow().frames().get(1).answer();
        assertEquals(answer, loaded);
        assertEquals(original.choices().get(originalSelection), loaded.question().choices().get(loaded.selected()));
        assertEquals(3, loaded.question().correctIndex());
    }

    private static QuestionBank bank(Question easy, Random choiceRandom) {
        return new QuestionBank(new Random(1), List.of(easy, question("medium", Difficulty.MEDIUM),
                question("hard", Difficulty.HARD)), choiceRandom);
    }

    private static Question question(String id, Difficulty difficulty) {
        return new Question(id, difficulty, "Fixture", "Pick the correct choice", CHOICES, 0, "Fixture explanation");
    }

    private static Random moveFirstChoiceTo(int position) {
        return new Random() {
            @Override public int nextInt(int bound) {
                return bound == position + 1 ? 0 : bound - 1;
            }
        };
    }
}
