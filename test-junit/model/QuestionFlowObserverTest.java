package model;

import controller.GameController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import view.GameFrame;
import view.BoardPanel;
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
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class QuestionFlowObserverTest {
    @ParameterizedTest
    @CsvSource({"29999,true", "30000,true", "30001,true", "29999,false", "30000,false", "30001,false"})
    void questionDeadlineCallbacksCannotAdvanceOrRecordTheAnswerTwice(
            long elapsed, boolean correct, @TempDir Path directory) throws Exception {
        onDesktop(directory, scriptedDraws(new int[]{6}, new int[]{5}), fixture -> {
            fixture.mark(10, "question", "green");
            fixture.start(4, -1);
            fixture.useHumanControls();
            fixture.frame.showGame();
            fixture.frame.render(fixture.game);
            fixture.controller.roll();
            var timer = (Timer) viewField(fixture.frame, "turnTimer");
            var callback = timer.getActionListeners()[0];
            var failure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
            var opened = new java.util.concurrent.atomic.AtomicBoolean();
            var answer = new Timer(10, event -> {
                for (var window : fixture.frame.getOwnedWindows()) {
                    if (!(window instanceof JDialog dialog) || !dialog.isShowing()) continue;
                    try {
                        assertEquals(Messages.get("QUESTION SQUARE"), dialog.getTitle());
                        if (uncovers(dialog)) continue;
                        assertTrue(opened.compareAndSet(false, true));
                        assertEquals(10, fixture.attacker().pathIndex());
                        assertEquals(1, fixture.game.pendingExtraRolls());
                        var before = List.copyOf(fixture.game.events());
                        var elapsedField = GameFrame.class.getDeclaredField("turnElapsed");
                        elapsedField.setAccessible(true);
                        elapsedField.setLong(fixture.frame, elapsed);
                        callback.actionPerformed(null);
                        fixture.controller.timeOut();
                        assertEquals(before, fixture.game.events());
                        assertEquals(1, fixture.game.turn());
                        var choices = components(dialog, JRadioButton.class);
                        int right = fixture.easyQuestion.correctIndex();
                        choices.get(correct ? right : (right + 1) % choices.size()).doClick(0);
                        var submit = components(dialog, JButton.class).stream()
                                .filter(b -> b.getText().equals(Messages.get("CHECK ANSWER")))
                                .findFirst().orElseThrow();
                        submit.doClick(0);
                        callback.actionPerformed(null);
                        fixture.controller.timeOut();
                        assertEquals(10, fixture.attacker().pathIndex(), "Movement waits for modal continuation");
                        submit.doClick(0);
                        submit.doClick(0);
                    } catch (Throwable error) {
                        failure.set(error);
                        dialog.dispose();
                    }
                }
            });
            answer.start();
            try {
                fixture.controller.selectPiece("red-0");
            } finally {
                answer.stop();
            }
            if (failure.get() != null) throw new AssertionError(failure.get());
            assertTrue(opened.get());
            assertEquals(correct ? 11 : 9, fixture.attacker().pathIndex());
            assertEquals(1, fixture.events.stream().filter(GameEvent.QuestionAnswered.class::isInstance).count());
            assertEquals(PlayerColor.RED, fixture.game.current().color());
            assertEquals(1, fixture.game.turn());
            assertEquals(1, fixture.game.consecutiveSixes());
            assertEquals(GameSession.Phase.ROLL, fixture.game.phase());
            try {
                var recorder = field("recorder").get(fixture.controller);
                var framesField = ReplayRecorder.class.getDeclaredField("frames");
                framesField.setAccessible(true);
                @SuppressWarnings("unchecked")
                var frames = (List<Replay.Frame>) framesField.get(recorder);
                assertEquals(1, frames.stream().filter(f -> f.kind() == Replay.Kind.QUESTION).count());
                var after = List.copyOf(frames);
                callback.actionPerformed(null);
                assertEquals(after, frames);
            } catch (ReflectiveOperationException error) {
                throw new AssertionError(error);
            }
        });
    }

    @Test
    void easyRollMoveAndHandoffKeepBoardAndTurnDisplaysSynchronized(@TempDir Path directory) throws Exception {
        onDesktop(directory, scriptedDraws(new int[]{6}, new int[]{1}), fixture -> {
            fixture.start(5, -1, List.of(new Player("Red", PlayerColor.RED), new Player("Blue", PlayerColor.BLUE)));
            fixture.useHumanControls();
            fixture.frame.showGame();
            fixture.frame.render(fixture.game);
            var mover = fixture.attacker();
            var turnLabel = (javax.swing.JLabel) viewField(fixture.frame, "turnLabel");
            var turnCounter = (javax.swing.JLabel) viewField(fixture.frame, "turnCounter");
            var phaseLabel = (javax.swing.JLabel) viewField(fixture.frame, "phaseLabel");
            var dice = (javax.swing.JLabel) viewField(fixture.frame, "resultValue");
            var instruction = (javax.swing.JLabel) viewField(fixture.frame, "instruction");
            var timer = (Timer) viewField(fixture.frame, "turnTimer");
            assertTrue(turnLabel.getText().contains("Red"));
            var redForeground = turnLabel.getForeground();
            assertEquals(Messages.get("TURN  01"), turnCounter.getText());
            assertTrue(timer.isRunning());
            assertSame(fixture.game.current(), viewField(fixture.frame, "timerPlayer"));

            fixture.controller.roll();
            assertSame(fixture.game.current(), viewField(fixture.frame, "timerPlayer"));
            assertEquals(Messages.get("CHOOSE A HIGHLIGHTED PIECE"), phaseLabel.getText());
            assertEquals("2", dice.getText());
            assertEquals(Set.of(mover.id()), fixture.game.legalPieceIds());
            assertTrue(instruction.getText().contains("2"));
            assertEquals(5, mover.pathIndex());
            fixture.clickPiece(mover);

            assertEquals(7, mover.pathIndex());
            assertEquals(fixture.game.board().path(PlayerColor.RED).get(7), mover.squareId(fixture.game.board()));
            assertEquals(PlayerColor.BLUE, fixture.game.current().color());
            assertTrue(turnLabel.getText().contains("Blue"));
            assertNotEquals(redForeground, turnLabel.getForeground());
            assertEquals(Messages.get("TURN  02"), turnCounter.getText());
            assertEquals(Messages.get("ROLL THE DICE TO BEGIN YOUR TURN"), phaseLabel.getText());
            assertEquals(Messages.get("Roll the dice!"), instruction.getText().replaceAll("<[^>]+>", "").strip());
            assertNotEquals("2", dice.getText());
            assertTrue(fixture.game.legalPieceIds().isEmpty());
            assertTrue(timer.isRunning());
            assertSame(fixture.game.current(), viewField(fixture.frame, "timerPlayer"));
        });
    }

    private static Object viewField(GameFrame frame, String name) {
        try {
            var field = GameFrame.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(frame);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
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
            case SURPRISE -> SurpriseFixture.apply(engine, game, piece.id(), SurpriseOutcome.BACKWARD_THREE, new Random(1));
            case OPPONENT_QUESTION -> {
                engine.beginOpponentEffect(game, piece.id());
                assertEquals(-1, engine.resolveOpponentQuestion(
                        game, piece.id(), question(Difficulty.HARD, 0), false).steps());
            }
            case OPPONENT_COMMAND -> {
                var command = SurpriseFixture.opponent(engine, game, piece, 6);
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

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aiQuestionMovementIntoLoseNextTurnConsumesTheSixBonus(boolean correct, @TempDir Path directory)
            throws Exception {
        onDesktop(directory, scriptedDraws(new int[]{6, 100}, new int[]{5, 60}), fixture -> {
            int landing = correct ? 13 : 7;
            fixture.mark(10, "question", "red");
            fixture.mark(landing, "surprise", "");
            fixture.start(4, -1);
            int home = fixture.game.board().path(PlayerColor.RED).size() - 1;
            fixture.game.current().pieces().subList(1, 4).forEach(piece -> piece.place(fixture.game.board(), home));
            var prediction = new Random(AI_SEED);
            prediction.nextInt(1);
            var predicted = predictedQuestion(Difficulty.HARD, prediction);
            var hard = correct ? predicted : question(Difficulty.HARD, (predicted.correctIndex() + 1) % 4);
            fixture.useQuestions(fixture.easyQuestion, hard);
            fixture.playUntilHumanTurn(() -> {});
            assertEquals(landing, fixture.attacker().pathIndex());
            assertTrue(fixture.events.stream().anyMatch(event -> event instanceof GameEvent.QuestionAnswered answer
                    && answer.correct() == correct));
            assertEquals(0, fixture.game.pendingExtraRolls());
            assertFalse(fixture.game.hasSkippedTurn(PlayerColor.RED));
            assertTrue(fixture.game.events().stream().anyMatch(event -> event.contains("loses a pending extra roll")));
        });
    }

    @Test
    void opponentBackwardWithoutEligibleTargetContinuesOriginalTurn(@TempDir Path directory) throws Exception {
        onDesktop(directory, scriptedDraws(new int[]{6, 100, 6}, new int[]{0, 10, 5}), fixture -> {
            fixture.mark(10, "surprise", "");
            fixture.start(9, -1);
            fixture.useHumanControls();
            fixture.frame.showGame();
            fixture.controller.roll();
            fixture.dismissRollAndSurprise(() -> fixture.controller.selectPiece("red-0"));
            assertEquals(10, fixture.attacker().pathIndex());
            assertEquals(PlayerColor.BLUE, fixture.game.current().color());
            assertEquals(GameSession.Phase.ROLL, fixture.game.phase());
            assertFalse(fixture.game.hasTemporaryEffectPlayer());
        });
    }

    @ParameterizedTest
    @EnumSource(value = Difficulty.class, names = {"MEDIUM", "HARD"})
    void loseNextTurnLandingCancelsTheSixBonusAndReturnsControlNormally(Difficulty difficulty, @TempDir Path directory)
            throws Exception {
        int special = difficulty.specialSides();
        onDesktop(directory, difficulty, scriptedDraws(
                new int[]{6, special, 100, 6, special, 6, special},
                new int[]{5, 1, 60, 0, 0, 0, 0}), fixture -> {
            fixture.mark(10, "surprise", "");
            fixture.start(4, -1);
            fixture.useHumanControls();
            fixture.frame.showGame();
            fixture.controller.roll();
            fixture.dismissSurprise(() -> fixture.controller.selectPiece("red-0"));
            assertEquals(10, fixture.attacker().pathIndex());
            assertEquals(PlayerColor.BLUE, fixture.game.current().color());
            assertEquals(GameSession.Phase.ROLL, fixture.game.phase());
            fixture.controller.roll();
            fixture.controller.pass();
            assertEquals(PlayerColor.RED, fixture.game.current().color());
            fixture.controller.roll();
            fixture.controller.pass();
            assertEquals(PlayerColor.BLUE, fixture.game.current().color());
            assertFalse(fixture.game.events().stream().anyMatch(event -> event.contains("forfeits their turn")));
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void humanOpponentSelectionHighlightsOnlyEligibleTrackPieces(boolean greenEligible, @TempDir Path directory)
            throws Exception {
        int[] draws = {0};
        var script = scriptedDraws(new int[]{6, 100, 6}, new int[]{0, 10, 4});
        onDesktop(directory, new Random() {
            @Override public int nextInt(int bound) {
                draws[0]++;
                return script.nextInt(bound);
            }
        }, fixture -> {
            fixture.mark(10, "surprise", "");
            fixture.start(9, 22, List.of(new Player("Red", PlayerColor.RED),
                    new Player("Blue", PlayerColor.BLUE), new Player("Green", PlayerColor.GREEN)));
            fixture.useHumanControls();
            Piece target = fixture.game.findPiece("blue-0");
            Piece alternative = fixture.game.findPiece("blue-1");
            alternative.place(fixture.game.board(), 30);
            var home = fixture.game.board().home(PlayerColor.BLUE);
            var path = fixture.game.board().path(PlayerColor.BLUE);
            fixture.game.findPiece("blue-2").place(fixture.game.board(), path.indexOf(home.get(0)));
            fixture.game.findPiece("blue-3").place(fixture.game.board(), path.size() - 1);
            var green = fixture.game.findPiece("green-0");
            if (greenEligible) green.place(fixture.game.board(), 35);
            fixture.frame.showGame();
            fixture.controller.roll();
            fixture.dismissRollAndSurprise(() -> fixture.controller.selectPiece("red-0"));
            assertEquals(3, draws[0], "The opponent die is drawn before showing eligible pieces");
            var expectedTargets = new HashSet<>(List.of(target.id(), alternative.id()));
            if (greenEligible) expectedTargets.add(green.id());
            assertEquals(expectedTargets, fixture.opponentSelection());
            var pending = fixture.game.pendingOpponentBackwardSelection().orElseThrow();
            var eventsBeforeTimeout = List.copyOf(fixture.game.events());
            fixture.controller.timeOut();
            assertSame(pending, fixture.game.pendingOpponentBackwardSelection().orElseThrow());
            assertEquals(eventsBeforeTimeout, fixture.game.events());
            assertEquals(3, draws[0], "A timeout during selection cannot draw again");
            fixture.controller.roll();
            fixture.clickPiece(fixture.attacker());
            assertEquals(22, target.pathIndex());
            assertEquals(PlayerColor.RED, fixture.game.current().color());
            fixture.dismissSurprise(() -> fixture.clickPiece(target));
            assertEquals(3, draws[0], "Rejected and valid selections reuse the same die");
            assertEquals(19, target.pathIndex(), "Opponent die five moves three squares");
            assertEquals(30, alternative.pathIndex());
            assertEquals(greenEligible ? 35 : -1, green.pathIndex());
            assertTrue(fixture.opponentSelection().isEmpty());
            assertEquals(PlayerColor.GREEN, fixture.game.current().color());
            assertEquals(GameSession.Phase.ROLL, fixture.game.phase());
        });
    }

    @Test
    void highlightsOnlyTheFullTargetAcrossOpponents(@TempDir Path directory) throws Exception {
        onDesktop(directory, scriptedDraws(new int[]{6, 100, 6}, new int[]{0, 10, 5}), fixture -> {
            fixture.mark(10, "surprise", "");
            fixture.start(9, 2, List.of(new Player("Red", PlayerColor.RED),
                    new Player("Blue", PlayerColor.BLUE), new Player("Green", PlayerColor.GREEN)));
            fixture.useHumanControls();
            var green = fixture.game.findPiece("green-0");
            green.place(fixture.game.board(), 20);
            fixture.frame.showGame();
            fixture.controller.roll();
            fixture.dismissRollAndSurprise(() -> fixture.controller.selectPiece("red-0"));
            assertEquals(java.util.Set.of(green.id()), fixture.opponentSelection());
            fixture.controller.selectPiece("blue-0");
            assertEquals(2, fixture.game.findPiece("blue-0").pathIndex());
            fixture.dismissSurprise(() -> fixture.clickPiece(green));
            assertEquals(17, green.pathIndex());
            assertEquals(PlayerColor.GREEN, fixture.game.current().color());
        });
    }

    @Test
    void specialSquareReactivatesWhenThePieceReturnsToIt(@TempDir Path directory) throws Exception {
        onDesktop(directory, scriptedDraws(new int[]{6, 100, 100}, new int[]{0, 30, 20}), fixture -> {
            fixture.mark(10, "surprise", "");
            fixture.mark(7, "question", "red");
            fixture.start(9, -1);
            var prediction = new Random(AI_SEED);
            prediction.nextInt(1);
            Question sample = question(Difficulty.HARD, 0);
            Question hard = question(Difficulty.HARD, AiMoveStrategy.answer(AiLevel.EASY, Difficulty.HARD,
                    sample.text(), sample.choices(), prediction));
            try {
                field("questions").set(fixture.controller, new QuestionBank(new Random(1),
                        List.of(fixture.easyQuestion, question(Difficulty.MEDIUM, 0), hard)));
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
            fixture.playUntilHumanTurn(() -> {});
            assertEquals(Piece.State.CASTLE, fixture.attacker().state());
            assertEquals(1, fixture.events.stream().filter(GameEvent.QuestionAnswered.class::isInstance).count());
            var movements = fixture.events.stream().filter(GameEvent.TokenMoved.class::isInstance)
                    .map(GameEvent.TokenMoved.class::cast).toList();
            assertEquals(List.of(
                    new GameEvent.TokenMoved("red-0", 9, 10, List.of()),
                    new GameEvent.TokenMoved("red-0", 10, 7, List.of()),
                    new GameEvent.TokenMoved("red-0", 7, 10, List.of()),
                    new GameEvent.TokenMoved("red-0", 10, -1, List.of())), movements);
        });
    }

    private static Random scriptedDraws(int[] bounds, int[] results) {
        return new Random() {
            private int draw;

            @Override public int nextInt(int bound) {
                assertTrue(draw < bounds.length, "Unexpected dice or surprise draw");
                assertEquals(bounds[draw], bound);
                return results[draw++];
            }
        };
    }

    @Test
    void questionToQuestionPublishesBothAnswersBeforeTurnCompletes(@TempDir Path directory) throws Exception {
        onDesktop(directory, scriptedDraws(new int[]{6}, new int[]{0}), fixture -> {
            fixture.mark(10, "question", "green");
            fixture.mark(11, "question", "red");
            fixture.start(9, -1);
            var prediction = new Random(AI_SEED);
            prediction.nextInt(1);
            Question easy = predictedQuestion(Difficulty.EASY, prediction);
            Question hard = predictedQuestion(Difficulty.HARD, prediction);
            fixture.useQuestions(easy, hard);
            fixture.playUntilHumanTurn(() -> {});
            assertEquals(List.of(
                    new GameEvent.TokenMoved("red-0", 9, 10, List.of()),
                    new GameEvent.QuestionAnswered(easy, easy.correctIndex(), true),
                    new GameEvent.TokenMoved("red-0", 10, 11, List.of()),
                    new GameEvent.QuestionAnswered(hard, hard.correctIndex(), true),
                    new GameEvent.TokenMoved("red-0", 11, 14, List.of())), fixture.events);
            assertEquals(14, fixture.attacker().pathIndex());
        });
    }

    @Test
    void backwardThreeLandingOnAnotherSurpriseResolvesBothEffects(@TempDir Path directory) throws Exception {
        onDesktop(directory, scriptedDraws(new int[]{6, 100, 100}, new int[]{0, 30, 20}), fixture -> {
            fixture.mark(10, "surprise", "");
            fixture.mark(7, "surprise", "");
            fixture.start(9, -1);
            fixture.useHumanControls();
            fixture.frame.showGame();
            fixture.controller.roll();
            fixture.dismissDialogs(() -> fixture.clickPiece(fixture.attacker()), "SURPRISE EFFECT", 2);
            assertEquals(List.of(
                    new GameEvent.TokenMoved("red-0", 9, 10, List.of()),
                    new GameEvent.TokenMoved("red-0", 10, 7, List.of()),
                    new GameEvent.TokenMoved("red-0", 7, -1, List.of())), fixture.events);
            assertEquals(PlayerColor.BLUE, fixture.game.current().color());
            assertEquals(GameSession.Phase.ROLL, fixture.game.phase());
        });
    }

    @Test
    void zeroBackwardThreeDisplacementDoesNotReactivateTheArrival(@TempDir Path directory) throws Exception {
        onDesktop(directory, scriptedDraws(new int[]{6, 100}, new int[]{5, 30}), fixture -> {
            // Synthetic marker isolates the start-boundary case without changing any shipped board.
            fixture.mark(0, "surprise", "");
            fixture.start(1, -1);
            fixture.attacker().returnCastle();
            fixture.useHumanControls();
            fixture.frame.showGame();
            fixture.controller.roll();
            fixture.dismissSurprise(() -> fixture.controller.selectPiece("red-0"));
            assertEquals(List.of(new GameEvent.TokenMoved("red-0", -1, 0, List.of())), fixture.events);
            assertEquals(0, fixture.attacker().pathIndex());
            assertEquals(PlayerColor.RED, fixture.game.current().color());
            assertEquals(GameSession.Phase.ROLL, fixture.game.phase());
        });
    }

    @Test
    void blockedCorrectAnswerDoesNotOpenAnotherQuestion(@TempDir Path directory) throws Exception {
        onDesktop(directory, Difficulty.MEDIUM, scriptedDraws(new int[]{6, 3}, new int[]{0, 1}), fixture -> {
            var redPath = fixture.board.path(PlayerColor.RED);
            var bluePath = fixture.board.path(PlayerColor.BLUE);
            int landing = IntStream.range(4, redPath.size() - 10)
                    .filter(i -> bluePath.contains(redPath.get(i + 1)))
                    .findFirst().orElseThrow();
            fixture.mark(landing, "question", "green");
            int block = bluePath.indexOf(redPath.get(landing + 1));
            fixture.start(landing - 1, block);
            fixture.game.findPiece("blue-1").place(fixture.game.board(), block);
            fixture.frame.showGame();
            fixture.playUntilHumanTurn(() -> {});
            assertEquals(List.of(
                    new GameEvent.TokenMoved("red-0", landing - 1, landing, List.of()),
                    new GameEvent.QuestionAnswered(fixture.easyQuestion, fixture.easyQuestion.correctIndex(), true)),
                    fixture.events);
            assertEquals(landing, fixture.attacker().pathIndex());
            assertEquals(block, fixture.game.findPiece("blue-0").pathIndex());
            assertEquals(block, fixture.game.findPiece("blue-1").pathIndex());
            assertEquals(PlayerColor.BLUE, fixture.game.current().color());
            assertEquals(GameSession.Phase.ROLL, fixture.game.phase());
        });
    }

    @ParameterizedTest
    @CsvSource({"MEDIUM, false", "MEDIUM, true", "HARD, false", "HARD, true"})
    void ultraBoostMovementTriggersTheNextSpecialArrival(Difficulty difficulty, boolean questionLanding,
                                                          @TempDir Path directory) throws Exception {
        int special = difficulty.specialSides();
        int[] bounds = questionLanding ? new int[]{6, special, 100, 6, 6} : new int[]{6, special, 100, 6, 6, 100};
        int[] draws = questionLanding ? new int[]{0, 1, 90, 0, 1} : new int[]{0, 1, 90, 0, 1, 20};
        onDesktop(directory, difficulty, scriptedDraws(bounds, draws), fixture -> {
            fixture.mark(10, "surprise", "");
            fixture.mark(11, questionLanding ? "question" : "surprise", questionLanding ? "green" : "");
            fixture.start(9, -1);
            var prediction = new Random(AI_SEED);
            prediction.nextInt(1);
            prediction.nextInt(1);
            Question easy = predictedQuestion(Difficulty.EASY, prediction);
            fixture.useQuestions(easy, question(Difficulty.HARD, 0));
            fixture.playUntilHumanTurn(() -> {});
            var expected = new ArrayList<GameEvent>(List.of(
                    new GameEvent.TokenMoved("red-0", 9, 10, List.of()),
                    new GameEvent.TokenMoved("red-0", 10, 11, List.of())));
            if (questionLanding) expected.add(new GameEvent.QuestionAnswered(easy, easy.correctIndex(), true));
            expected.add(new GameEvent.TokenMoved("red-0", 11, questionLanding ? 12 : -1, List.of()));
            assertEquals(expected, fixture.events);
            assertEquals(questionLanding ? 12 : -1, fixture.attacker().pathIndex());
            assertEquals(0, fixture.game.pendingExtraRolls());
        });
    }

    @Test
    void zeroOpponentDisplacementDoesNotReactivateTheOccupiedSquare(@TempDir Path directory) throws Exception {
        onDesktop(directory, scriptedDraws(new int[]{6, 100, 6}, new int[]{0, 10, 5}), fixture -> {
            fixture.mark(10, "surprise", "");
            fixture.mark(PlayerColor.BLUE, 0, "surprise", "");
            fixture.start(9, 0);
            fixture.useHumanControls();
            fixture.frame.showGame();
            fixture.controller.roll();
            fixture.dismissRollAndSurprise(() -> fixture.controller.selectPiece("red-0"));
            assertTrue(fixture.opponentSelection().isEmpty());
            assertEquals(List.of(new GameEvent.TokenMoved("red-0", 9, 10, List.of())), fixture.events);
            assertEquals(0, fixture.game.findPiece("blue-0").pathIndex());
            assertFalse(fixture.game.hasTemporaryEffectPlayer());
            assertEquals(PlayerColor.BLUE, fixture.game.current().color());
            assertEquals(GameSession.Phase.ROLL, fixture.game.phase());
        });
    }

    @Test
    void nestedOpponentSelectionsUnwindBothTemporaryOwners(@TempDir Path directory) throws Exception {
        onDesktop(directory, scriptedDraws(new int[]{6, 100, 6, 100, 6, 100},
                new int[]{0, 10, 0, 10, 0, 20}), fixture -> {
            fixture.mark(9, "surprise", "");
            fixture.mark(10, "surprise", "");
            fixture.mark(PlayerColor.BLUE, 21, "surprise", "");
            fixture.start(9, 22);
            fixture.useHumanControls();
            fixture.frame.showGame();
            fixture.controller.roll();
            fixture.dismissRollAndSurprise(() -> fixture.controller.selectPiece("red-0"));
            fixture.dismissDialogs(() -> fixture.clickPiece(fixture.game.findPiece("blue-0")), "SURPRISE EFFECT", 3);
            assertEquals(PlayerColor.BLUE, fixture.game.current().color());
            assertEquals(1, fixture.game.temporaryEffectDepth());
            assertEquals(java.util.Set.of("red-0"), fixture.opponentSelection());
            fixture.dismissDialogs(() -> fixture.controller.selectPiece("red-0"), "SURPRISE EFFECT", 2);
            assertEquals(List.of(
                    new GameEvent.TokenMoved("red-0", 9, 10, List.of()),
                    new GameEvent.TokenMoved("blue-0", 22, 21, List.of()),
                    new GameEvent.TokenMoved("red-0", 10, 9, List.of()),
                    new GameEvent.TokenMoved("red-0", 9, -1, List.of())), fixture.events);
            assertEquals(0, fixture.game.temporaryEffectDepth());
            assertEquals(PlayerColor.BLUE, fixture.game.current().color());
            assertEquals(GameSession.Phase.ROLL, fixture.game.phase());
        });
    }

    @Test
    void leavingNestedOpponentSelectionDoesNotResolveOrResumeTheOldTurn(@TempDir Path directory) throws Exception {
        onDesktop(directory, scriptedDraws(new int[]{6, 100, 6, 100, 6}, new int[]{5, 10, 0, 10, 0}), fixture -> {
            fixture.mark(10, "surprise", "");
            fixture.mark(PlayerColor.BLUE, 21, "surprise", "");
            fixture.start(4, 22);
            fixture.useHumanControls();
            fixture.frame.showGame();
            fixture.controller.roll();
            fixture.dismissRollAndSurprise(() -> fixture.controller.selectPiece("red-0"));
            assertEquals(1, fixture.game.pendingExtraRolls());
            fixture.dismissDialogs(() -> fixture.controller.selectPiece("blue-0"), "SURPRISE EFFECT", 3);
            assertEquals(1, fixture.game.temporaryEffectDepth());
            assertEquals(java.util.Set.of("red-0"), fixture.opponentSelection());
            var events = List.copyOf(fixture.events);
            var turn = fixture.game.turn();
            fixture.controller.showMenu();
            assertFalse(fixture.frame.isGameVisible());
            assertTrue(fixture.opponentSelection().isEmpty());
            fixture.controller.selectPiece("red-0");
            assertEquals(events, fixture.events);
            assertEquals(turn, fixture.game.turn());
            assertEquals(1, fixture.game.temporaryEffectDepth(), "No abandoned effect was executed or unwound");
            assertEquals(10, fixture.attacker().pathIndex());
            assertDoesNotThrow(() -> assertTrue(fixture.history.readEntries().isEmpty()));
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void leavingPendingRollDoesNotRunScheduledAiAction(boolean ultraBoost, @TempDir Path directory)
            throws Exception {
        onDesktop(directory, scriptedDraws(new int[]{6}, new int[]{5}), fixture -> {
            fixture.start(4, -1);
            if (ultraBoost) {
                engine.roll(fixture.game, new Random() {
                    @Override public int nextInt(int bound) { return 5; }
                });
                engine.move(fixture.game, "red-0");
                SurpriseFixture.apply(engine, fixture.game, "red-0", SurpriseOutcome.ULTRABOOST, new Random(1));
                engine.completeMove(fixture.game);
                assertTrue(fixture.game.isUltraNextRoll());
                assertEquals(1, fixture.game.pendingExtraRolls());
            }
            fixture.frame.showGame();
            var delay = assertDoesNotThrow(() -> (Timer) field("aiDelay").get(fixture.controller));
            assertTrue(delay.isRunning(), "The abandoned AI had an outstanding action");
            var events = List.copyOf(fixture.game.events());
            fixture.controller.showMenu();
            assertFalse(delay.isRunning());
            fixture.controller.roll();
            assertEquals(events, fixture.game.events());
            assertEquals(GameSession.Phase.ROLL, fixture.game.phase());
            assertEquals(ultraBoost, fixture.game.isUltraNextRoll());
            assertEquals(ultraBoost ? 1 : 0, fixture.game.pendingExtraRolls());
            assertDoesNotThrow(() -> assertTrue(fixture.history.readEntries().isEmpty()));
        });
    }

    private static Question predictedQuestion(Difficulty difficulty, Random prediction) {
        Question sample = question(difficulty, 0);
        return question(difficulty, AiMoveStrategy.answer(AiLevel.EASY, difficulty,
                sample.text(), sample.choices(), prediction));
    }

    @Test
    void nestedUltraBoostRevisitsSurpriseAndCancelsOnlyTheSuspendedSixBonus(@TempDir Path directory)
            throws Exception {
        onDesktop(directory, Difficulty.MEDIUM, scriptedDraws(
                new int[]{6, 3, 100, 6, 100, 6, 100, 6, 6, 100},
                new int[]{5, 1, 10, 0, 10, 0, 90, 0, 1, 60}), fixture -> {
            fixture.mark(9, "surprise", "");
            fixture.mark(10, "surprise", "");
            fixture.mark(PlayerColor.BLUE, 21, "surprise", "");
            fixture.start(4, 22);
            fixture.useHumanControls();
            fixture.frame.showGame();
            fixture.controller.roll();
            fixture.dismissRollAndSurprise(() -> fixture.controller.selectPiece("red-0"));
            assertEquals(1, fixture.game.pendingExtraRolls());

            var blue = fixture.game.findPiece("blue-0");
            fixture.dismissDialogs(() -> fixture.clickPiece(blue), "SURPRISE EFFECT", 3);
            assertEquals(1, fixture.game.temporaryEffectDepth());
            assertEquals(PlayerColor.BLUE, fixture.game.current().color());
            assertEquals(java.util.Set.of("red-0"), fixture.opponentSelection());
            fixture.dismissDialogs(() -> fixture.controller.selectPiece("red-0"), "SURPRISE EFFECT", 2);
            assertEquals(2, fixture.game.temporaryEffectDepth());
            assertEquals(PlayerColor.RED, fixture.game.current().color());
            assertTrue(fixture.game.isUltraNextRoll());
            assertEquals(0, fixture.game.pendingExtraRolls(), "The original roll is suspended");

            fixture.controller.roll();
            assertTrue(fixture.game.dice().ultraBoost());
            fixture.dismissSurprise(() -> fixture.controller.selectPiece("red-0"));
            assertEquals(List.of(
                    new GameEvent.TokenMoved("red-0", 4, 10, List.of()),
                    new GameEvent.TokenMoved("blue-0", 22, 21, List.of()),
                    new GameEvent.TokenMoved("red-0", 10, 9, List.of()),
                    new GameEvent.TokenMoved("red-0", 9, 10, List.of())), fixture.events);
            assertEquals(0, fixture.game.temporaryEffectDepth());
            assertEquals(PlayerColor.BLUE, fixture.game.current().color());
            assertEquals(GameSession.Phase.ROLL, fixture.game.phase());
            assertEquals(0, fixture.game.pendingExtraRolls());
            assertFalse(fixture.game.isUltraNextRoll());
            assertFalse(fixture.game.hasSkippedTurn(PlayerColor.RED));
            assertEquals(1, fixture.game.events().stream()
                    .filter(event -> event.contains("loses a pending extra roll")).count());
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void chainedTurnLossCoalescesAndOnlyTheAffectedPlayerSkips(boolean ai, @TempDir Path directory)
            throws Exception {
        onDesktop(directory, Difficulty.MEDIUM, scriptedDraws(
                new int[]{6, 3, 100, 6, 100, 6, 3, 6, 3, 6, 3},
                new int[]{5, 1, 10, 0, 60, 0, 0, 0, 0, 0, 0}), fixture -> {
            fixture.mark(10, "surprise", "");
            fixture.mark(PlayerColor.BLUE, 21, "surprise", "");
            fixture.start(4, 22);
            fixture.useHumanControls();
            @SuppressWarnings("unchecked")
            var roles = (Map<PlayerColor, AiLevel>) assertDoesNotThrow(
                    () -> field("playerControls").get(fixture.controller));
            roles.put(PlayerColor.BLUE, ai ? AiLevel.HARD : AiLevel.HUMAN);
            fixture.frame.setPlayerControls(roles);
            assertFalse(fixture.game.applyTurnLoss(PlayerColor.BLUE));
            fixture.frame.showGame();
            fixture.controller.roll();
            fixture.dismissRollAndSurprise(() -> fixture.controller.selectPiece("red-0"));
            assertEquals(1, fixture.game.pendingExtraRolls());

            fixture.dismissDialogs(() -> fixture.clickPiece(fixture.game.findPiece("blue-0")),
                    "SURPRISE EFFECT", 2);
            assertEquals(21, fixture.game.findPiece("blue-0").pathIndex());
            assertEquals(0, fixture.game.temporaryEffectDepth());
            assertEquals(PlayerColor.RED, fixture.game.current().color());
            assertFalse(fixture.game.hasSkippedTurn(PlayerColor.RED));
            assertTrue(fixture.game.hasSkippedTurn(PlayerColor.BLUE));
            assertEquals(1, fixture.game.consecutiveSixes());
            assertEquals(GameSession.Phase.ROLL, fixture.game.phase());

            fixture.controller.roll();
            fixture.controller.pass();
            assertEquals(PlayerColor.RED, fixture.game.current().color());
            assertFalse(fixture.game.hasSkippedTurn(PlayerColor.BLUE));
            fixture.controller.roll();
            fixture.controller.pass();
            assertEquals(PlayerColor.BLUE, fixture.game.current().color());
            assertEquals(1, fixture.game.events().stream().filter(e -> e.contains("Human forfeits")).count());

            if (ai) {
                var loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
                var poll = new Timer(25, event -> {
                    if (fixture.game.current().color() == PlayerColor.RED) loop.exit();
                });
                var deadline = new Timer(6000, event -> loop.exit());
                deadline.setRepeats(false);
                poll.start();
                deadline.start();
                try {
                    assertTrue(loop.enter());
                } finally {
                    poll.stop();
                    deadline.stop();
                }
            } else {
                fixture.controller.roll();
                fixture.controller.pass();
            }
            assertEquals(PlayerColor.RED, fixture.game.current().color(),
                    "The affected player can roll normally on their following turn");
            assertEquals(GameSession.Phase.ROLL, fixture.game.phase());
            assertTrue(fixture.game.events().stream().anyMatch(e -> e.contains("Human rolled")));
        });
    }

    @Test
    void controllerRecordsAndReloadsNestedSurpriseSequence(@TempDir Path directory) throws Exception {
        onDesktop(directory, Difficulty.MEDIUM, scriptedDraws(
                new int[]{6, 3, 100, 6, 100, 6, 3, 100},
                new int[]{5, 1, 10, 0, 60, 0, 1, 0}), fixture -> {
            fixture.mark(10, "surprise", "");
            fixture.mark(11, "surprise", "");
            fixture.mark(PlayerColor.BLUE, 21, "surprise", "");
            fixture.start(4, 22);
            fixture.useHumanControls();
            var game = fixture.game;
            var redRoute = game.board().path(PlayerColor.RED);
            var blueRoute = game.board().path(PlayerColor.BLUE);
            game.current().pieces().subList(1, 4).forEach(piece -> piece.place(game.board(), redRoute.size() - 1));
            fixture.restartReplayRecording();
            fixture.frame.showGame();

            fixture.controller.roll();
            fixture.dismissRollAndSurprise(() -> fixture.controller.selectPiece("red-0"));
            assertEquals(1, game.pendingExtraRolls());
            fixture.dismissDialogs(() -> fixture.clickPiece(game.findPiece("blue-0")), "SURPRISE EFFECT", 2);
            assertEquals(21, game.findPiece("blue-0").pathIndex());
            assertEquals(PlayerColor.RED, game.current().color());
            assertEquals(GameSession.Phase.ROLL, game.phase());
            assertEquals(0, game.pendingExtraRolls(), "The saved extra roll is now active");
            assertEquals(1, game.consecutiveSixes());

            fixture.controller.roll();
            fixture.dismissDialogs(() -> fixture.controller.selectPiece("red-0"), "SURPRISE EFFECT", 1);
            assertEquals(GameSession.Phase.FINISHED, game.phase());
            Replay replay = fixture.loadSavedReplay();
            var frames = replay.frames();
            assertEquals(List.of(Replay.Kind.START, Replay.Kind.ROLL, Replay.Kind.MOVE,
                    Replay.Kind.SURPRISE, Replay.Kind.OPPONENT, Replay.Kind.TURN, Replay.Kind.SURPRISE,
                    Replay.Kind.TURN, Replay.Kind.ROLL, Replay.Kind.MOVE, Replay.Kind.SURPRISE,
                    Replay.Kind.TURN, Replay.Kind.FINISH), frames.stream().map(Replay.Frame::kind).toList());
            assertEquals(List.of(PlayerColor.RED, PlayerColor.BLUE), replay.players().stream()
                    .map(Replay.Participant::color).toList());
            assertEquals(SurpriseOutcome.OPPONENT_BACKWARD, frames.get(3).surprise());
            assertEquals(1, frames.get(3).opponentDie(), "The die is recorded before target selection");
            assertThrows(IllegalStateException.class,
                    () -> engine.beginOpponentBackward(replay.project(3), "red-0", new Random(1)));
            var opponentMove = frames.get(4);
            assertEquals(0, opponentMove.currentPlayer(), "Opponent move belongs to the initiator's action");
            assertEquals(1, opponentMove.opponentDie());
            assertEquals(1, opponentMove.extraRolls());
            assertEquals(List.of(new Replay.Motion(4, List.of(blueRoute.get(22), blueRoute.get(21)), false)),
                    opponentMove.motions());
            assertEquals(21, opponentMove.positions().get(4));
            assertEquals(1, frames.get(5).currentPlayer());
            assertEquals(1, frames.get(6).currentPlayer());
            assertEquals(SurpriseOutcome.LOSE_NEXT_TURN, frames.get(6).surprise());
            assertEquals(0, frames.get(7).currentPlayer());
            assertEquals(GameSession.Phase.ROLL, frames.get(7).phase());
            assertEquals(0, frames.get(7).extraRolls());
            assertEquals(1, frames.get(7).sixes());
            assertEquals(0, frames.get(8).currentPlayer());
            assertEquals(1, frames.get(8).dice().regular());
            assertEquals(SurpriseOutcome.DIRECT_FINISH, frames.get(10).surprise());
            assertEquals(List.of(PlayerColor.RED, PlayerColor.BLUE), frames.get(12).ranking());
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
            fixture.mark(13, "surprise", "");
            fixture.start(9, landing + 1);
            Piece affected = fixture.game.findPiece("blue-0");
            Piece trigger = fixture.game.findPiece("red-1");
            trigger.place(fixture.game.board(), 7);
            engine.roll(fixture.game, new Random() {
                @Override public int nextInt(int bound) { return 5; }
            });
            engine.move(fixture.game, trigger.id());
            var choice = engine.beginOpponentBackward(fixture.game, trigger.id(), new Random() {
                @Override public int nextInt(int bound) { return 0; }
            });
            assertTrue(choice.targets().contains(affected.id()));
            assertEquals(square, engine.applyOpponentBackward(fixture.game, affected.id()).squareId());
            engine.beginOpponentEffect(fixture.game, affected.id());
            try {
                @SuppressWarnings("unchecked")
                var roles = (Map<PlayerColor, AiLevel>) field("playerControls").get(fixture.controller);
                roles.put(PlayerColor.RED, initiatorAi ? AiLevel.EASY : AiLevel.HUMAN);
                roles.put(PlayerColor.BLUE, ownerAi ? AiLevel.HARD : AiLevel.HUMAN);
                // NEW-02: the controller no longer keeps an initiator delegation for nested effects, so there is
                // no delegation state to stage here; an AI initiator is represented by RED's control above.

                long[] openedAt = {0};
                long deadline = System.nanoTime() + (waitMillis + 30_000) * 1_000_000L;
                boolean[] answeredManually = {false};
                var failure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
                Timer poll = new Timer(20, event -> {
                    for (var window : fixture.frame.getOwnedWindows()) {
                        if (!(window instanceof JDialog dialog) || !dialog.isShowing()
                                || !dialog.getTitle().equals(Messages.get("QUESTION SQUARE"))) continue;
                        try {
                            if (System.nanoTime() > deadline) fail("Question dialog did not complete");
                            if (uncovers(dialog)) {
                                assertFalse(initiatorAi, "nobody else is there to read the question");
                                continue;
                            }
                            var choices = components(dialog, JRadioButton.class);
                            assertEquals(4, choices.size());
                            if (openedAt[0] == 0) {
                                openedAt[0] = System.nanoTime();
                                assertEquals(ownerAi ? 0 : 4, choices.stream().filter(Component::isEnabled).count());
                                if (waitMillis > 0) {
                                    // Keep desktop input out of the unattended wait. Swing timers,
                                    // model changes and the scripted clicks must still run normally.
                                    var shield = dialog.getGlassPane();
                                    shield.addMouseListener(new java.awt.event.MouseAdapter() {});
                                    shield.setVisible(true);
                                    dialog.setFocusableWindowState(false);
                                }
                                var beforeTimeout = List.copyOf(fixture.game.events());
                                fixture.controller.timeOut();
                                assertEquals(beforeTimeout, fixture.game.events());
                                assertEquals(PlayerColor.BLUE, fixture.game.current().color());
                                assertEquals(1, fixture.game.temporaryEffectDepth());
                                assertEquals(landing, affected.pathIndex());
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
                assertNotEquals(0, openedAt[0], "Question dialog never opened");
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

    /** Presses SHOW QUESTION while the cheetah covers the question from the other people. */
    private static boolean uncovers(JDialog dialog) {
        var show = components(dialog, JButton.class).stream()
                .filter(button -> button.getText().equals(Messages.get("SHOW QUESTION"))).findFirst();
        show.ifPresent(button -> button.doClick(0));
        return show.isPresent();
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
        onDesktop(directory, new Random() {
            private int rolls;

            @Override public int nextInt(int bound) {
                return rolls++ == 0 ? 0 : draw;
            }
        }, test);
    }

    private void onDesktop(Path directory, Random dice, java.util.function.Consumer<DesktopFixture> test)
            throws Exception {
        onDesktop(directory, Difficulty.EASY, dice, test);
    }

    private void onDesktop(Path directory, Difficulty difficulty, Random dice,
                           java.util.function.Consumer<DesktopFixture> test) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires Swing dialogs and capture animation");
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            var frame = new GameFrame();
            try {
                test.accept(new DesktopFixture(frame, directory, difficulty, dice));
            } finally {
                frame.showMainMenu();
                frame.dispose();
            }
        });
    }

    private final class DesktopFixture {
        final GameFrame frame;
        final GameController controller;
        final Board board;
        final HistoryRepository history;
        final Map<String, Board.Cell> cells = new HashMap<>();
        final List<GameEvent> events = new ArrayList<>();
        GameSession game;
        Question easyQuestion;

        DesktopFixture(GameFrame frame, Path directory, Difficulty difficulty, Random dice) {
            this.frame = frame;
            board = engine.start(difficulty, List.of("Computer", "Human")).board();
            history = new HistoryRepository(directory.resolve("history.csv"));
            controller = new GameController(frame, engine, history, dice);
            frame.addNotify();
            for (var cell : board.cells()) {
                boolean special = cell.symbol().equals("question") || cell.symbol().equals("surprise");
                cells.put(cell.id(), special ? withSpecial(cell, "", "") : cell);
            }
        }

        void mark(int position, String symbol, String color) {
            mark(PlayerColor.RED, position, symbol, color);
        }

        void mark(PlayerColor player, int position, String symbol, String color) {
            String square = board.path(player).get(position);
            cells.put(square, withSpecial(cells.get(square), symbol, color));
        }

        void start(int attackerIndex, int victimIndex) {
            start(attackerIndex, victimIndex,
                    List.of(new Player("Computer", PlayerColor.RED), new Player("Human", PlayerColor.BLUE)));
        }

        void start(int attackerIndex, int victimIndex, List<Player> players) {
            game = new GameSession(board.withCells(cells), players);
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

        void useHumanControls() {
            try {
                @SuppressWarnings("unchecked")
                var roles = (Map<PlayerColor, AiLevel>) field("playerControls").get(controller);
                roles.put(PlayerColor.RED, AiLevel.HUMAN);
                frame.setPlayerControls(roles);
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
        }

        java.util.Set<?> opponentSelection() {
            try {
                var selection = BoardPanel.class.getDeclaredField("opponentSelectionIds");
                selection.setAccessible(true);
                return (java.util.Set<?>) selection.get(boardPanel());
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
        }

        void dismissSurprise(Runnable action) {
            dismissDialogs(action, "SURPRISE EFFECT", 1);
        }

        /** Opponent Backward: the window in which the human rolls the die, then the one with the result. */
        void dismissRollAndSurprise(Runnable action) {
            dismissDialogs(action, "SURPRISE EFFECT", 2);
        }

        void dismissDialogs(Runnable action, String title, int expectedCount) {
            var titles = new ArrayList<String>();
            var timer = new Timer(15, event -> {
                for (var window : frame.getOwnedWindows()) {
                    if (window instanceof JDialog dialog && dialog.isShowing()) {
                        titles.add(dialog.getTitle());
                        dialog.dispose();
                    }
                }
            });
            timer.start();
            try {
                action.run();
            } finally {
                timer.stop();
            }
            var expected = new ArrayList<>(java.util.Collections.nCopies(expectedCount, Messages.get(title)));
            if (game.phase() == GameSession.Phase.FINISHED) expected.add(Messages.get("CHEETAH LUDO  •  FINAL RANKINGS"));
            assertEquals(expected, titles, "Dialog order");
        }

        void useQuestions(Question easy, Question hard) {
            try {
                field("questions").set(controller, new QuestionBank(new Random(1),
                        List.of(easy, question(Difficulty.MEDIUM, 0), hard)));
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
        }

        void restartReplayRecording() {
            try {
                field("recorder").set(controller, new ReplayRecorder(game, Map.of()));
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
        }

        Replay loadSavedReplay() {
            try {
                var entries = history.readEntries();
                assertEquals(1, entries.size());
                return new ReplayRepository(history).load(entries.get(0)).orElseThrow();
            } catch (java.io.IOException ex) {
                throw new AssertionError(ex);
            }
        }

        void clickPiece(Piece piece) {
            try {
                var panel = boardPanel();
                int pixels = 22 + 40 * board.size();
                panel.setSize(pixels, pixels);
                var graphics = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_ARGB).createGraphics();
                try {
                    panel.paint(graphics);
                } finally {
                    graphics.dispose();
                }
                var position = Board.Position.parse(piece.squareId(game.board()));
                int x = 11 + 40 * (position.column() - 1) + 20;
                int y = 11 + 40 * (position.row() - 1) + 20;
                panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_CLICKED, 0, 0, x, y, 1, false));
            } catch (ReflectiveOperationException ex) {
                throw new AssertionError(ex);
            }
        }

        private BoardPanel boardPanel() throws ReflectiveOperationException {
            var boardField = GameFrame.class.getDeclaredField("boardPanel");
            boardField.setAccessible(true);
            return (BoardPanel) boardField.get(frame);
        }

        void playUntilHumanTurn(Runnable observe) {
            var loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
            long deadline = System.nanoTime() + 30_000_000_000L;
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
