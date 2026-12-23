package model;

import controller.GameController;

import model.ControllerCheckpointTest.Match;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import view.GameFrame;
import view.SetupDialog;

import javax.swing.AbstractButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JRadioButton;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Player replacement bonus through the production {@link GameController}: a human leaves in every phase of a turn, the
 * computer continues with the same pieces, dice and question, and the human takes over exactly what the computer left.
 */
class PlayerReplacementTest {
    private static final PlayerColor R = PlayerColor.RED, B = PlayerColor.BLUE;
    private static final AiLevel H = AiLevel.HUMAN, E = AiLevel.EASY, MD = AiLevel.MEDIUM, HD = AiLevel.HARD;
    private static final int DRAW_OPPONENT_BACKWARD = 15, DRAW_LOSE_NEXT_TURN = 75;

    @Test
    void leavingBeforeTheRollChangesOnlyWhoDecides(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.EASY, List.of(H, H), m -> {}, t -> {
            var before = t.state();
            t.c.stepAway(R, AiLevel.SUBSTITUTE);
            assertEquals(before, t.state());
            assertEquals(MD, t.controls().get(R));
            t.ignored(t.c::roll);
            t.ignored(t.c::timeOut);
            t.ignored(t.c::pass);
            t.dice(5);
            t.m.aiCallback();
            assertEquals(6, t.m.game.dice().regular());
            assertEquals(R, t.m.game.current().color());
        });
    }

    @Test
    void leavingBetweenTheRollAndTheMoveKeepsTheDice(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.EASY, List.of(H, H), m -> m.piece(R, 0).place(m.game.board(), 3), t -> {
            t.dice(2);
            t.c.roll();
            String dice = t.m.game.dice().toString();
            t.c.stepAway(R, AiLevel.SUBSTITUTE);
            assertEquals(dice, t.m.game.dice().toString());
            t.ignored(() -> t.c.selectPiece("red-1"));
            t.m.aiCallback();
            assertEquals(6, t.m.piece(R, 0).pathIndex(), "the computer moved the three that the player rolled");
            assertEquals(B, t.m.game.current().color());
        });
    }

    @Test
    void theReturningPlayerContinuesFromTheComputersStateAndReadsWhatHappened(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.EASY, List.of(H, H), m -> m.piece(R, 0).place(m.game.board(), 3), t -> {
            t.c.stepAway(R, AiLevel.SUBSTITUTE);
            t.dice(2);
            t.m.aiCallback();
            t.m.aiCallback();
            assertEquals(B, t.m.game.current().color());
            var left = t.state();
            t.c.comeBack(R);
            assertEquals(left, t.state());
            assertEquals(H, t.controls().get(R));
            assertEquals(1, t.summaries.size());
            assertTrue(t.summaries.get(0).contains("Red"), t.summaries.get(0));
            t.dice(1);
            t.c.roll();
            t.m.aiCallback();
            t.c.pass();
            t.ignored(t.m::aiCallback);                 // the computer no longer plays for red
            t.dice(3);
            t.c.roll();
            assertEquals(4, t.m.game.dice().regular());
        });
    }

    @Test
    void comingBackInTheMiddleOfTheComputersTurnGivesTheOpenDiceToThePlayer(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.EASY, List.of(H, H), m -> m.piece(R, 0).place(m.game.board(), 3), t -> {
            t.c.stepAway(R, AiLevel.SUBSTITUTE);
            t.dice(2);
            t.m.aiCallback();
            t.c.comeBack(R);
            t.ignored(t.m::aiCallback);
            t.c.selectPiece(t.m.piece(R, 0).id());
            assertEquals(6, t.m.piece(R, 0).pathIndex());
        });
    }

    @Test
    void leavingAndReturningAtOnceSaysThatNothingChanged(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.EASY, List.of(H, H), m -> {}, t -> {
            t.c.stepAway(B, AiLevel.SUBSTITUTE);
            t.c.comeBack(B);
            assertEquals(1, t.summaries.size(), "the button always answers");
            assertTrue(t.summaries.get(0).contains("Nothing changed yet"), t.summaries.get(0));
            assertFalse(t.summaries.get(0).contains("Turns played"), t.summaries.get(0));
            assertEquals(Map.of(R, H, B, H), t.controls());
        });
    }

    @Test
    void theLastHumanPausesTheMatchInsteadOfLeavingItToComputers(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.EASY, List.of(H, E), m -> {}, t -> {
            assertFalse(t.c.canStepAway(R));
            t.c.stepAway(R, AiLevel.SUBSTITUTE);
            assertTrue(t.frame.isPaused());
            assertEquals(H, t.controls().get(R));
            assertTrue(t.m.game.clockPaused());
            t.frame.setPaused(false);
            assertFalse(t.m.game.clockPaused());
        });
    }

    @Test
    void theOtherHumanMustStayWhileOneIsAway(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.EASY, List.of(H, H), m -> {}, t -> {
            t.c.stepAway(R, AiLevel.SUBSTITUTE);
            assertFalse(t.c.canStepAway(B), "red is away, so blue must stay");
            t.c.stepAway(B, AiLevel.SUBSTITUTE);
            assertEquals(H, t.controls().get(B));
            t.c.comeBack(R);
            assertTrue(t.c.canStepAway(B));
        });
    }

    @Test
    void computersFinishedPlayersAndPlayersWhoAreAlreadyAwayCannotLeave(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.EASY, List.of(PlayerColor.RED, PlayerColor.GREEN, B), List.of(H, E, H),
                m -> { m.finishAllBut(B, 4, 0); }, t -> {
            t.ignored(() -> t.c.stepAway(PlayerColor.GREEN, AiLevel.SUBSTITUTE));
            t.ignored(() -> t.c.stepAway(B, AiLevel.SUBSTITUTE));
            t.ignored(() -> t.c.stepAway(PlayerColor.YELLOW, AiLevel.SUBSTITUTE));       // not in this match
            t.ignored(() -> t.c.comeBack(R));
            assertTrue(t.c.canStepAway(R), "blue finished but is still at the computer");
            t.c.stepAway(R, AiLevel.SUBSTITUTE);
            t.ignored(() -> t.c.stepAway(R, AiLevel.SUBSTITUTE));
            assertFalse(t.frame.isPaused());
        });
    }

    @Test
    void theCheckpointRemembersTheHumanAndTheSubstitute(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.EASY, List.of(H, H), m -> {}, t -> {
            t.c.stepAway(R, HD);
            ControllerCheckpointTest.drain();
            var stored = t.m.row().fields();
            assertEquals("HUMAN", stored.getProperty("seat.0.control"));
            assertEquals("{0=HARD}", stored.getProperty("delegated"));
            t.c.comeBack(R);
            ControllerCheckpointTest.drain();
            assertEquals("{}", t.m.row().fields().getProperty("delegated"));
        });
    }

    @Test
    void theHistoryOfTheMatchTellsWhoLeftAndWhoCameBack(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.EASY, List.of(H, H), m -> {}, t -> {
            String status = t.m.game.status();
            t.c.stepAway(R, AiLevel.SUBSTITUTE);
            t.c.comeBack(R);
            var events = t.m.game.events();
            assertTrue(events.get(events.size() - 2).endsWith("Red stepped away. Red · Regular plays for them."), events.toString());
            assertTrue(events.get(events.size() - 1).endsWith("Red is back."));
            assertEquals(status, t.m.game.status());
        });
    }

    /** The player leaves while the question is open: the computer answers the same question on the same square. */
    @Test
    void theComputerAnswersTheOpenQuestionOfAPlayerWhoLeaves(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.MEDIUM, List.of(H, H), m -> {
            m.piece(R, 0).place(m.game.board(), 3);
            m.mark(R, 6, "question");
        }, t -> {
            t.leaveQuestion = true;
            t.dice(2, 1);                                 // three steps, multiplier one
            t.c.roll();
            t.c.selectPiece(t.m.piece(R, 0).id());
            assertEquals(1, t.questions);
            assertEquals(1, t.handedOver, "LET AI ANSWER was offered");
            assertEquals(HD, t.controls().get(R), "the level chosen in the question");
            var answered = t.recorder().frames().stream().filter(f -> f.kind() == Replay.Kind.QUESTION).toList();
            assertEquals(1, answered.size());
            assertTrue(t.m.piece(R, 0).pathIndex() == 7 || t.m.piece(R, 0).pathIndex() == 5, "the answer moved the piece");
            t.c.comeBack(R);
            assertEquals(1, t.summaries.size());
            assertTrue(t.summaries.get(0).contains(answered.get(0).answer().correct() ? "1 / 1" : "0 / 1"), t.summaries.get(0));
        });
    }

    @Test
    void theOnlyHumanIsNotOfferedAComputerAnswer(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.MEDIUM, List.of(H, E), m -> {
            m.piece(R, 0).place(m.game.board(), 3);
            m.mark(R, 6, "question");
        }, t -> {
            t.leaveQuestion = true;
            t.dice(2, 1);
            t.c.roll();
            t.c.selectPiece(t.m.piece(R, 0).id());
            assertEquals(1, t.questions);
            assertEquals(0, t.handedOver);
            assertEquals(H, t.controls().get(R));
        });
    }

    /** Opponent Backward: the initiator leaves while the board waits for a target. */
    @Test
    void theComputerChoosesTheOpponentPieceForAPlayerWhoLeavesDuringTheChoice(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.MEDIUM, List.of(H, H), m -> {
            m.piece(R, 0).place(m.game.board(), 3);
            m.mark(R, 6, "surprise");
            m.piece(B, 0).place(m.game.board(), 13);
            m.requirePlain(B, 10);
        }, t -> {
            t.dice(2, 1);
            t.c.roll();
            t.dice(DRAW_OPPONENT_BACKWARD, 4);
            t.c.selectPiece(t.m.piece(R, 0).id());
            assertTrue(t.m.game.pendingOpponentBackwardSelection().isPresent());
            t.c.stepAway(R, AiLevel.SUBSTITUTE);
            assertTrue(t.m.game.pendingOpponentBackwardSelection().isPresent(), "leaving does not cancel the choice");
            t.ignored(() -> t.c.selectPiece(t.m.piece(B, 0).id()));
            t.m.aiCallback();
            assertTrue(t.m.game.pendingOpponentBackwardSelection().isEmpty());
            assertEquals(10, t.m.piece(B, 0).pathIndex());
            assertEquals(B, t.m.game.current().color());
            t.c.comeBack(R);
            assertTrue(t.summaries.get(0).contains("Opponent pieces pushed back"), t.summaries.get(0));
            assertFalse(t.summaries.get(0).contains("Surprise"), "the surprise itself happened before red left");
        });
    }

    /** A piece of an absent player is pushed onto a question in somebody else's turn: their substitute answers. */
    @Test
    void theSubstituteDecidesInsideAnotherPlayersTurn(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.MEDIUM, List.of(H, H), m -> {
            m.piece(R, 0).place(m.game.board(), 3);
            m.mark(R, 6, "surprise");
            m.piece(B, 0).place(m.game.board(), 13);
            m.mark(B, 10, "question");
        }, t -> {
            t.c.stepAway(B, AiLevel.SUBSTITUTE);
            t.dice(2, 1);
            t.c.roll();
            t.dice(DRAW_OPPONENT_BACKWARD, 4);
            t.c.selectPiece(t.m.piece(R, 0).id());
            t.c.selectPiece(t.m.piece(B, 0).id());
            assertEquals(1, t.questions);
            assertEquals(1, t.computerQuestions, "blue is away, so nobody at the computer is asked");
            assertEquals(H, t.controls().get(R));
            t.c.comeBack(B);
            assertEquals(1, t.summaries.size());
            assertTrue(t.summaries.get(0).contains("pushed back"), t.summaries.get(0));
            assertTrue(t.summaries.get(0).contains("Questions answered"), t.summaries.get(0));
        });
    }

    @Test
    void aSurpriseThatHappenedMeanwhileIsNamed(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.MEDIUM, List.of(H, H), m -> {
            m.piece(R, 0).place(m.game.board(), 3);
            m.mark(R, 6, "surprise");
        }, t -> {
            t.c.stepAway(R, AiLevel.SUBSTITUTE);
            t.dice(2, 1);
            t.m.aiCallback();
            t.dice(DRAW_LOSE_NEXT_TURN);
            t.m.aiCallback();
            t.c.comeBack(R);
            assertTrue(t.summaries.get(0).contains("lose the next turn"), t.summaries.get(0));
            assertTrue(t.m.game.hasSkippedTurn(R), "the penalty stays with the player who came back");
        });
    }

    @Test
    void aMatchThatEndsWithoutThePlayerIsSavedAsTheirsAndStillTellsThem(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.EASY, List.of(H, H), m -> m.finishAllBut(R, 3, m.end(R) - 2), t -> {
            t.c.stepAway(R, AiLevel.SUBSTITUTE);
            t.dice(1);
            t.m.aiCallback();
            t.m.aiCallback();
            assertEquals(GameSession.Phase.FINISHED, t.m.game.phase());
            assertEquals(1, t.finals);
            assertEquals(1, t.summaries.size(), "WHILE YOU WERE AWAY was opened from the final ranking");
            assertTrue(t.summaries.get(0).contains("Finished in place"));
            assertFalse(t.c.canStepAway(B));
            t.ignored(() -> t.c.comeBack(R));
            ControllerCheckpointTest.drain();
            assertEquals(0L, t.m.count("match_checkpoints"));
            assertEquals(List.of(List.of("HUMAN"), List.of("HUMAN")),
                    t.m.query("SELECT control FROM game_players ORDER BY place"), "history shows the humans of the match");
        });
    }

    @Test
    void leavingTheMatchForgetsWhoWasAway(@TempDir Path dir) throws Exception {
        match(dir, Difficulty.EASY, List.of(H, H), m -> {}, t -> {
            t.c.stepAway(R, AiLevel.SUBSTITUTE);
            t.c.showMenu();
            assertTrue(((Map<?, ?>) field(t.c, "awaySince")).isEmpty());
            assertFalse(t.c.canStepAway(B));
            t.c.stepAway(B, AiLevel.SUBSTITUTE);
            t.c.comeBack(R);
            assertEquals(List.of(), t.summaries);
        });
    }

    /**
     * Whole matches with humans who leave and return at random. After every step: nobody else's input is accepted, one
     * human is always there, and a change of control never touches the match itself.
     */
    @ParameterizedTest
    @CsvSource({"EASY,1", "EASY,2", "EASY,3", "MEDIUM,4", "MEDIUM,5", "HARD,6", "HARD,7"})
    void wholeMatchesWithPlayersComingAndGoing(Difficulty board, long seed, @TempDir Path dir) throws Exception {
        var colors = List.of(PlayerColor.values());
        match(dir, board, colors, List.of(H, H, H, E), m -> {
            // the last part of a match, where all rules meet: one piece on the way and full of special squares
            for (var color : colors) m.finishAllBut(color, 3, m.end(color) - 20);
            if (board != Difficulty.EASY) for (var color : colors) for (int back = 8; back < 18; back += 2) {
                m.mark(color, m.end(color) - back, back % 4 == 0 ? "surprise" : "question");
            }
        }, t -> {
            t.m.dice.strict = false;
            t.leaveQuestion = seed % 2 == 0;
            var random = new Random(seed);
            int steps = 0, changes = 0;
            while (t.m.game.phase() != GameSession.Phase.FINISHED && steps < 80) {
                steps++;
                if (random.nextInt(6) == 0) {
                    var color = colors.get(random.nextInt(4));
                    var before = t.state();
                    if (t.away().contains(color)) t.c.comeBack(color);
                    else if (t.c.canStepAway(color)) t.c.stepAway(color, AiLevel.SUBSTITUTE);
                    else continue;
                    assertEquals(before, t.state(), "changing who decides changed the match");
                    changes++;
                }
                var game = t.m.game;
                boolean ai = t.controls().get(game.current().color()).automated();
                if (ai) t.ignored(t.c::roll);
                else t.ignored(t.m::aiCallback);
                if (ai) t.m.aiCallback();
                else if (game.pendingOpponentBackwardSelection().isPresent())
                    t.c.selectPiece(game.pendingOpponentBackwardSelection().get().targets().iterator().next());
                else if (game.phase() == GameSession.Phase.ROLL) t.c.roll();
                else if (game.legalPieceIds().isEmpty()) t.c.pass();
                else t.c.selectPiece(game.legalPieceIds().iterator().next());
                t.check();
                assertTrue(t.controls().containsValue(H), "no human left");
                var expected = EnumSet.of(PlayerColor.values()[3]);
                expected.addAll(t.away());
                for (var c : colors) assertEquals(expected.contains(c), t.controls().get(c).automated(), c + " control");
            }
            System.out.println("whole match " + board + "/" + seed + ": " + steps + " steps, " + changes + " changes, "
                    + t.questions + " questions, " + t.summaries.size() + " summaries, " + t.m.game.phase());
            assertTrue(changes >= 2 && steps > 20, changes + " changes in " + steps + " steps");
        });
    }

    // ------------------------------------------------------------------------------------------------ driver

    private interface Play { void run(Table t) throws Exception; }
    private interface Act { void run() throws Exception; }

    private static void match(Path dir, Difficulty board, List<AiLevel> controls, ControllerCheckpointTest.Stage stage,
                              Play play) throws Exception {
        match(dir, board, List.of(R, B), controls, stage, play);
    }

    private static void match(Path dir, Difficulty board, List<PlayerColor> colors, List<AiLevel> controls,
                              ControllerCheckpointTest.Stage stage, Play play) throws Exception {
        java.nio.file.Files.createDirectories(dir);
        ControllerCheckpointTest.edt(frame -> {
            Match m = Match.staged(dir, frame, board, colors, controls, stage);
            m.pump.stop();
            var table = new Table(m);
            table.pump.start();
            try {
                table.open();
                play.run(table);
                table.check();
            } finally {
                table.pump.stop();
                m.close();
            }
        });
        ControllerCheckpointTest.drain();                 // closing the window saves once more, before the folder goes away
    }

    /** The people at the computer: they close notices, answer questions and read their summaries. */
    private static final class Table {
        final Match m;
        final GameFrame frame;
        final GameController c;
        final List<String> summaries = new ArrayList<>();
        final Map<JDialog, Long> seen = new IdentityHashMap<>();
        boolean leaveQuestion;
        int questions, computerQuestions, handedOver, finals;
        Throwable failure;
        final Timer pump = new Timer(10, e -> pump());

        Table(Match m) {
            this.m = m;
            frame = m.frame;
            c = m.controller;
        }

        void open() throws Exception {
            frame.setSeatsOpen(true);
            frame.setPlayerControls(controls());
            frame.render(m.game);
        }

        void dice(int... draws) { m.dice.load(draws); }

        @SuppressWarnings("unchecked")
        Map<PlayerColor, AiLevel> controls() throws Exception { return (Map<PlayerColor, AiLevel>) field(c, "playerControls"); }

        @SuppressWarnings("unchecked")
        Set<PlayerColor> away() throws Exception { return ((Map<PlayerColor, Integer>) field(c, "awaySince")).keySet(); }

        ReplayRecorder recorder() throws Exception { return (ReplayRecorder) field(c, "recorder"); }

        /** Everything that belongs to the match and nothing about who controls it. */
        List<Object> state() {
            var all = new ArrayList<>(m.snapshot());
            all.set(0, m.game.legalPieceIds());               // instead of the number of history lines
            return all;
        }

        void ignored(Act input) throws Exception {
            var before = m.snapshot();
            var who = Map.copyOf(controls());
            input.run();
            check();
            assertEquals(before, m.snapshot(), "an input that does not belong here changed the match");
            assertEquals(who, controls());
        }

        void check() {
            if (failure != null) throw new AssertionError(failure);
        }

        private void pump() {
            for (Window window : Window.getWindows()) {
                if (!(window instanceof JDialog dialog) || !dialog.isShowing()) continue;
                try {
                    boolean first = !seen.containsKey(dialog);
                    long opened = seen.computeIfAbsent(dialog, d -> System.nanoTime());
                    if (System.nanoTime() - opened > 15_000_000_000L) throw new AssertionError("stuck: " + text(dialog));
                    var radio = all(dialog, JRadioButton.class);
                    if (radio.size() == 4) { if (first) question(dialog, radio); }
                    else if ("WHILE YOU WERE AWAY".equals(dialog.getTitle())) { summaries.add(text(dialog)); dialog.dispose(); }
                    else if ("SURPRISE EFFECT".equals(dialog.getTitle())) dialog.dispose();
                    else if ("LEAVING FOR A MOMENT".equals(dialog.getTitle())) {
                        if (first) button(dialog, "Red · Pro", "Blue · Pro").doClick(0);
                    }
                    else if ("CHEETAH LUDO  •  FINAL RANKINGS".equals(dialog.getTitle())) {
                        if (first) {
                            finals++;
                            all(dialog, AbstractButton.class).stream().filter(b -> "WHILE YOU WERE AWAY".equals(b.getText()))
                                    .forEach(b -> javax.swing.SwingUtilities.invokeLater(() -> b.doClick(0)));   // later: this timer cannot fire inside itself
                        }
                        else if (System.nanoTime() - opened > 1_000_000_000L) {
                            dialog.dispose();
                        }
                    } else throw new AssertionError("Unexpected dialog " + dialog.getTitle() + ": " + text(dialog));
                } catch (Throwable error) {
                    if (failure == null) failure = error;
                    dialog.dispose();
                }
            }
        }

        private void question(JDialog dialog, List<JRadioButton> radio) {
            questions++;
            if (radio.stream().noneMatch(Component::isEnabled)) { computerQuestions++; return; }
            var leave = button(dialog, "LET AI ANSWER");
            if (leaveQuestion && leave != null) {
                handedOver++;
                javax.swing.SwingUtilities.invokeLater(() -> {              // later: this timer must also answer the next window
                    try {
                        leave.doClick(0);
                        assertTrue(controls().containsValue(HD), "the chosen level plays");
                        assertTrue(radio.stream().noneMatch(Component::isEnabled), "the player who left cannot answer any more");
                    } catch (Throwable error) { if (failure == null) failure = error; }
                });
                return;
            }
            radio.get(0).doClick(0);
            button(dialog, "CHECK ANSWER").doClick(0);
            button(dialog, "APPLY MOVEMENT & CONTINUE  →").doClick(0);
        }

        private static AbstractButton button(JDialog dialog, String... texts) {
            return all(dialog, AbstractButton.class).stream()
                    .filter(b -> List.of(texts).contains(b.getText()) && b.isVisible()).findFirst().orElse(null);
        }
    }

    private static String text(Container root) {
        return String.join(" | ", all(root, JLabel.class).stream().map(JLabel::getText).toList());
    }

    private static <T extends Component> List<T> all(Container root, Class<T> type) {
        var found = new ArrayList<T>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) found.add(type.cast(child));
            if (child instanceof Container container) found.addAll(all(container, type));
        }
        return found;
    }

    private static Object field(Object owner, String name) throws Exception {
        Field f = owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(owner);
    }
}
