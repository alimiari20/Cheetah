package model;

import controller.GameController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import view.GameFrame;
import view.Messages;
import view.Theme;

import javax.swing.JDialog;
import javax.swing.JButton;
import javax.swing.JRadioButton;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class QuestionFlowObserverTest {
    private static final long AI_SEED = 431;
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @EnumSource(names = {"EASY", "MEDIUM", "HARD"})
    void drawsEveryQuestionOncePerDifficultyCycle(Difficulty difficulty) {
        var bank = new QuestionBank(new Random(5));
        var expected = bank.all().stream()
                .filter(question -> question.difficulty() == difficulty)
                .map(Question::id).collect(Collectors.toSet());
        assertTrue(expected.size() > 1, "Fixture must allow distinct draws");

        var chooseLast = new QuestionBank(new Random() {
            @Override public int nextInt(int bound) {
                return bound - 1;
            }
        });
        var pool = chooseLast.all().stream().filter(question -> question.difficulty() == difficulty).toList();
        assertEquals(pool.get(pool.size() - 1), chooseLast.next(difficulty));

        for (int cycle = 0; cycle < 2; cycle++) {
            var drawn = new HashSet<String>();
            for (int draw = 0; draw < expected.size(); draw++) {
                Question question = bank.next(difficulty);
                assertEquals(difficulty, question.difficulty());
                assertTrue(drawn.add(question.id()), "Repeated within cycle: " + question.id());
            }
            assertEquals(expected, drawn);
        }
    }

    @ParameterizedTest
    @CsvSource({"EASY,true,1", "EASY,false,-1", "MEDIUM,true,2",
                "MEDIUM,false,-2", "HARD,true,3", "HARD,false,-3"})
    void answerMovesByTheDifficultyReward(Difficulty difficulty, boolean correct, int steps) {
        var game = newGame();
        var piece = game.findPiece("red-0");
        piece.place(game.board(), 10);
        engine.resolveQuestion(game, piece.id(), question(difficulty, 0), correct);
        assertEquals(10 + steps, piece.pathIndex());
    }

    @ParameterizedTest
    @EnumSource(BackwardSource.class)
    void backwardEffectsStopAtStart(BackwardSource source) {
        var game = newGame();
        var piece = game.findPiece(source == BackwardSource.OPPONENT_COMMAND
                || source == BackwardSource.OPPONENT_QUESTION ? "blue-0" : "red-0");
        piece.place(game.board(), 1);
        switch (source) {
            case DIRECT -> assertEquals(-1, engine.moveBackward(game, piece, 3).steps());
            case QUESTION -> engine.resolveQuestion(game, piece.id(), question(Difficulty.HARD, 0), false);
            case SURPRISE -> engine.applySurprise(game, piece.id(), SurpriseOutcome.BACKWARD_THREE, new Random(1));
            case OPPONENT_QUESTION -> {
                engine.beginOpponentEffect(game, piece.id());
                assertEquals(-1, engine.resolveOpponentQuestion(
                        game, piece.id(), question(Difficulty.HARD, 0), false).steps());
            }
            case OPPONENT_COMMAND -> {
                var command = new OpponentBackwardCommand(engine, game, piece, 6);
                command.execute();
                assertEquals(-1, command.getResult().steps());
            }
        }
        assertEquals(0, piece.pathIndex());
        assertEquals(game.board().start(piece.color()), piece.squareId(game.board()));
        assertEquals(Piece.State.TRACK, piece.state());
    }

    @Test
    void sharedBackwardMoveRejectsNegativeStepsAndReportsActualDisplacement() {
        var game = newGame();
        var piece = game.findPiece("red-0");
        piece.place(game.board(), 6);
        assertThrows(IllegalArgumentException.class, () -> engine.moveBackward(game, piece, -1));
        assertEquals(6, piece.pathIndex());
        assertEquals(0, engine.moveBackward(game, piece, 0).steps());
        assertEquals(6, piece.pathIndex());
        var movement = engine.moveBackward(game, piece, 3);
        assertEquals(-3, movement.steps());
        assertEquals(3, piece.pathIndex());
        assertEquals(game.board().path(piece.color()).get(3), movement.squareId());
    }

    @Test
    void publishesAnswerAndActualTokenMovementInOrder() {
        var game = newGame();
        var piece = game.findPiece("red-0");
        piece.place(game.board(), 3);
        List<GameEvent> events = new ArrayList<>();
        game.addObserver(events::add);
        var question = question(Difficulty.HARD, 0);
        game.submitAnswer(question, 1);
        var before = CaptureMove.observe(game, piece.id());
        assertFalse(game.publishMovement(before, before.resolved()));
        engine.resolveQuestion(game, piece.id(), question, false);
        assertTrue(game.publishMovement(before, before.resolved()));
        assertEquals(List.of(new GameEvent.QuestionAnswered(question, 1, false),
                new GameEvent.TokenMoved(piece.id(), 3, 0, List.of())), events);
    }

    @Test
    void registersObserversOnlyOnceAndRemovesOnlyTheRequestedObserver() {
        var game = newGame();
        List<GameEvent> first = new ArrayList<>();
        List<GameEvent> second = new ArrayList<>();
        GameObserver observer = first::add;
        game.addObserver(observer);
        game.addObserver(observer);
        game.addObserver(second::add);
        var question = question(Difficulty.EASY, 0);
        var incorrect = new GameEvent.QuestionAnswered(question, 1, false);
        game.submitAnswer(question, 1);
        assertEquals(List.of(incorrect), first);
        assertEquals(List.of(incorrect), second);
        game.removeObserver(observer);
        game.submitAnswer(question, 0);
        assertEquals(List.of(incorrect), first);
        assertEquals(List.of(incorrect, new GameEvent.QuestionAnswered(question, 0, true)), second);
    }

    @ParameterizedTest
    @CsvSource({"10,11,20", "7,10,30"})
    void controllerChainsQuestionAndSurpriseLandings(int questionIndex, int surpriseIndex,
                                                     int surpriseDraw, @TempDir Path directory) throws Exception {
        onDesktop(directory, surpriseDraw, fixture -> {
            fixture.mark(questionIndex, "question", "green");
            fixture.mark(surpriseIndex, "surprise", "");
            fixture.start(9, -1);
            fixture.playUntilHumanTurn(() -> {});
            assertEquals(1, fixture.events.stream().filter(GameEvent.QuestionAnswered.class::isInstance).count());
            if (questionIndex == 10) {
                assertEquals(Piece.State.CASTLE, fixture.attacker().state());
            } else {
                assertEquals(8, fixture.attacker().pathIndex());
            }
        });
    }

    @Test
    void captureAnimationFinishesBeforeQuestionDialogOpens(@TempDir Path directory) throws Exception {
        onDesktop(directory, 0, fixture -> {
            var red = fixture.board.path(PlayerColor.RED);
            var blue = fixture.board.path(PlayerColor.BLUE);
            int target = IntStream.range(5, red.size() - 8)
                    .filter(i -> blue.contains(red.get(i)) && !fixture.board.isSafe(red.get(i)))
                    .findFirst().orElseThrow();
            fixture.mark(target, "question", "green");
            fixture.start(target - 1, blue.indexOf(red.get(target)));
            var victim = fixture.game.findPiece("blue-0");
            var firstMove = new GameEvent.TokenMoved("red-0", target - 1, target, List.of(victim.id()));
            boolean[] sawCapture = {false};
            boolean[] sawQuestion = {false};
            boolean[] captureFinishedAtOpening = {false};
            fixture.playUntilHumanTurn(() -> {
                sawCapture[0] |= fixture.frame.isCapturePlaying();
                for (var window : fixture.frame.getOwnedWindows()) {
                    if (!sawQuestion[0] && window instanceof JDialog dialog && dialog.isShowing()
                            && dialog.getTitle().equals(Messages.get("QUESTION SQUARE"))) {
                        sawQuestion[0] = true;
                        captureFinishedAtOpening[0] = sawCapture[0] && !fixture.frame.isCapturePlaying()
                                && victim.state() == Piece.State.CASTLE
                                && fixture.events.equals(List.of(firstMove));
                    }
                }
            });
            assertTrue(sawQuestion[0], "Expected the question dialog to open");
            assertTrue(captureFinishedAtOpening[0], "Capture must finish before the question appears");
            assertEquals(List.of(firstMove,
                    new GameEvent.QuestionAnswered(fixture.easyQuestion, fixture.easyQuestion.correctIndex(), true),
                    new GameEvent.TokenMoved("red-0", target, target + 1, List.of())), fixture.events);
        });
    }

    @ParameterizedTest
    @CsvSource({"true,false,32000", "false,false,0", "true,true,0", "false,true,0"})
    void forcedQuestionUsesTheOwnersControlAndHumansCanWait(
            boolean initiatorAi, boolean ownerAi, long waitMillis, @TempDir Path directory) throws Exception {
        onDesktop(directory, 0, fixture -> {
            int landing = 21;
            String square = fixture.board.path(PlayerColor.BLUE).get(landing);
            fixture.cells.put(square, withSpecial(fixture.cells.get(square), "question", "green"));
            fixture.start(9, landing);
            Piece affected = fixture.game.findPiece("blue-0");
            fixture.game.pendingExtraRolls(1);
            engine.beginOpponentEffect(fixture.game, affected.id());
            try {
                @SuppressWarnings("unchecked")
                var roles = (Map<PlayerColor, AiLevel>) field("playerControls").get(fixture.controller);
                roles.put(PlayerColor.RED, initiatorAi ? AiLevel.EASY : AiLevel.HUMAN);
                roles.put(PlayerColor.BLUE, ownerAi ? AiLevel.HARD : AiLevel.HUMAN);
                @SuppressWarnings("unchecked")
                var delegates = (Map<Integer, AiLevel>) field("delegatedEffects").get(fixture.controller);
                if (initiatorAi) delegates.put(fixture.game.temporaryEffectDepth(), AiLevel.EASY);

                long[] openedAt = {0};
                long deadline = System.nanoTime() + (waitMillis + 7000) * 1_000_000L;
                boolean[] answeredManually = {false};
                var failure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
                Timer poll = new Timer(20, event -> {
                    for (var window : fixture.frame.getOwnedWindows()) {
                        if (!(window instanceof JDialog dialog) || !dialog.isShowing()
                                || !dialog.getTitle().equals(Messages.get("QUESTION SQUARE"))) continue;
                        try {
                            if (System.nanoTime() > deadline) fail("Question dialog did not complete");
                            var choices = components(dialog, JRadioButton.class);
                            assertEquals(4, choices.size());
                            if (openedAt[0] == 0) {
                                openedAt[0] = System.nanoTime();
                                assertEquals(ownerAi ? 0 : 4, choices.stream().filter(Component::isEnabled).count());
                            }
                            if (ownerAi || answeredManually[0]) return;
                            assertTrue(fixture.events.isEmpty(), "An unanswered question emitted an event");
                            assertEquals(landing, affected.pathIndex(), "An unanswered question moved the piece");
                            assertTrue(choices.stream().noneMatch(JRadioButton::isSelected));
                            if (System.nanoTime() - openedAt[0] < waitMillis * 1_000_000L) return;
                            var submit = components(dialog, JButton.class).stream()
                                    .filter(button -> button.getText().equals(Messages.get("CHECK ANSWER")))
                                    .findFirst().orElseThrow();
                            choices.get(fixture.easyQuestion.correctIndex()).doClick(0);
                            submit.doClick(0);
                            answeredManually[0] = true;
                            submit.doClick(0);
                        } catch (Throwable error) {
                            failure.set(error);
                            dialog.dispose();
                        }
                    }
                });
                var resolve = GameController.class.getDeclaredMethod("resolveSpecial", String.class, String.class);
                resolve.setAccessible(true);
                poll.start();
                try {
                    resolve.invoke(fixture.controller, affected.id(), square);
                } finally {
                    poll.stop();
                }
                if (failure.get() != null) throw new AssertionError(failure.get());
                assertTrue(openedAt[0] != 0, "Question dialog never opened");
                assertEquals(!ownerAi, answeredManually[0]);
                assertEquals(2, fixture.events.size());
                var answer = assertInstanceOf(GameEvent.QuestionAnswered.class, fixture.events.get(0));
                if (!ownerAi) assertTrue(answer.correct());
                var captured = answer.correct() ? List.of("red-0") : List.<String>of();
                assertEquals(new GameEvent.TokenMoved(affected.id(), landing,
                        landing + (answer.correct() ? 1 : -1), captured), fixture.events.get(1));
                assertEquals(landing + (answer.correct() ? 1 : -1), affected.pathIndex());
                assertEquals(answer.correct() ? Piece.State.CASTLE : Piece.State.TRACK, fixture.attacker().state());
                engine.completeMove(fixture.game);
                assertFalse(fixture.game.hasTemporaryEffectPlayer());
                assertEquals(PlayerColor.RED, fixture.game.current().color());
            } catch (ReflectiveOperationException error) {
                throw new AssertionError(error);
            }
        });
    }

    private static <T extends Component> List<T> components(Component root, Class<T> type) {
        var result = new ArrayList<T>();
        if (type.isInstance(root)) result.add(type.cast(root));
        if (root instanceof Container container) {
            for (var child : container.getComponents()) result.addAll(components(child, type));
        }
        return result;
    }

    private GameSession newGame() {
        return engine.start(Difficulty.EASY, List.of("Red", "Blue"), 0,
                List.of(PlayerColor.RED, PlayerColor.BLUE));
    }

    private static Question question(Difficulty difficulty, int correct) {
        return new Question("fixture-" + difficulty, difficulty, "Fixture", "Pick a color",
                List.of("Red", "Blue", "Green", "Yellow"), correct, "Fixture explanation.");
    }

    private enum BackwardSource { DIRECT, QUESTION, SURPRISE, OPPONENT_QUESTION, OPPONENT_COMMAND }

    private void onDesktop(Path directory, int draw, java.util.function.Consumer<DesktopFixture> test)
            throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires Swing dialogs and capture animation");
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            var frame = new GameFrame();
            try {
                test.accept(new DesktopFixture(frame, directory, draw));
            } finally {
                frame.showMainMenu();
                frame.dispose();
            }
        });
    }

    private final class DesktopFixture {
        final GameFrame frame;
        final GameController controller;
        final Board board = newGame().board();
        final Map<String, Board.Cell> cells = new HashMap<>();
        final List<GameEvent> events = new ArrayList<>();
        GameSession game;
        Question easyQuestion;

        DesktopFixture(GameFrame frame, Path directory, int surpriseDraw) {
            this.frame = frame;
            var dice = new Random() {
                private int rolls;

                @Override public int nextInt(int bound) {
                    return rolls++ == 0 ? 0 : surpriseDraw;
                }
            };
            controller = new GameController(frame, engine, new HistoryRepository(directory.resolve("history.csv")), dice);
            frame.addNotify();
            for (var cell : board.cells()) {
                boolean special = cell.symbol().equals("question") || cell.symbol().equals("surprise");
                cells.put(cell.id(), special ? withSpecial(cell, "", "") : cell);
            }
        }

        void mark(int position, String symbol, String color) {
            String square = board.path(PlayerColor.RED).get(position);
            cells.put(square, withSpecial(cells.get(square), symbol, color));
        }

        void start(int attackerIndex, int victimIndex) {
            game = new GameSession(board.withCells(cells),
                    List.of(new Player("Computer", PlayerColor.RED), new Player("Human", PlayerColor.BLUE)));
            attacker().place(game.board(), attackerIndex);
            if (victimIndex >= 0) game.findPiece("blue-0").place(game.board(), victimIndex);

            var prediction = new Random(AI_SEED);
            prediction.nextInt(1);
            var sample = question(Difficulty.EASY, 0);
            easyQuestion = question(Difficulty.EASY, AiMoveStrategy.answer(
                    AiLevel.EASY, Difficulty.EASY, sample.text(), sample.choices(), prediction));
            try {
                @SuppressWarnings("unchecked")
                var roles = (Map<PlayerColor, AiLevel>) field("playerControls").get(controller);
                roles.put(PlayerColor.RED, AiLevel.EASY);
                ((Random) field("aiRandom").get(controller)).setSeed(AI_SEED);
                field("session").set(controller, game);
                field("recorder").set(controller, new ReplayRecorder(game, roles));
                field("questions").set(controller, new QuestionBank(new Random(1),
                        List.of(easyQuestion, question(Difficulty.MEDIUM, 0), question(Difficulty.HARD, 0))));
                frame.setPlayerControls(roles);
                var observe = GameController.class.getDeclaredMethod("observeSession");
                observe.setAccessible(true);
                observe.invoke(controller);
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
            game.addObserver(events::add);
            frame.render(game);
        }

        Piece attacker() {
            return game.findPiece("red-0");
        }

        void playUntilHumanTurn(Runnable observe) {
            var loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
            long deadline = System.nanoTime() + 9_000_000_000L;
            var timer = new Timer(15, event -> {
                observe.run();
                if (humanTurn()) {
                    loop.exit();
                } else if (System.nanoTime() >= deadline) {
                    for (var window : frame.getOwnedWindows()) window.dispose();
                    frame.showMainMenu();
                    loop.exit();
                }
            });
            frame.showGame();
            timer.start();
            try {
                loop.enter();
            } finally {
                timer.stop();
            }
            assertTrue(humanTurn(), () -> "Controller did not return to the human turn: " + game.events());
        }

        private boolean humanTurn() {
            return game.current().color() == PlayerColor.BLUE && game.phase() == GameSession.Phase.ROLL;
        }
    }

    private static java.lang.reflect.Field field(String name) throws NoSuchFieldException {
        var field = GameController.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Board.Cell withSpecial(Board.Cell cell, String symbol, String color) {
        return new Board.Cell(cell.row(), cell.column(), cell.type(), cell.color(), symbol, cell.arrow(), color);
    }
}
