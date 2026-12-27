package view;

import model.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** Player replacement bonus on the screen: the silent player on the board and in a question, buttons, texts, setup. */
class AwayPlayerViewTest {
    private static final PlayerColor R = PlayerColor.RED, G = PlayerColor.GREEN;
    private final GameEngine engine = new GameEngine(new BoardRepository());

    // ------------------------------------------------------------------------------------------ silence on the board

    /** The whole point: 30 seconds belong to the player, whether they move the mouse or only think. */
    @Test
    void nothingInterruptsTheThirtySecondsOfAPlayerWhoThinks() throws Exception {
        table(t -> {
            t.silent(300);
            assertFalse(t.prompt().isVisible());
            t.missTurn();
            assertEquals(G, t.game.current().color(), "the turn passes as always");
            t.silent(300);
            assertFalse(t.prompt().isVisible());
            t.act();
            assertEquals(R, t.game.current().color());
            t.silent(300);
            assertFalse(t.prompt().isVisible(), "one missed turn is not absence");
        });
    }

    @Test
    void afterTwoMissedTurnsInARowTheNextTurnAsksAndThenTheRegularComputerPlays() throws Exception {
        table(t -> {
            t.redMissesTwoTurns();
            t.silent(1);
            assertFalse(t.prompt().isVisible(), "who is back and rolls at once is not asked");
            t.silent(1);
            assertTrue(t.prompt().isVisible());
            assertTrue(t.texts().contains("Red, are you still here?"), t.texts().toString());
            assertEquals(List.of("I'M HERE, WAIT", "Red · Beginner", "Red · Regular", "Red · Pro"),
                    all(t.prompt(), JButton.class).stream().map(AbstractButton::getText).toList());
            t.silent(1);
            assertTrue(t.texts().contains("No answer? Red · Regular takes over in 14 seconds."), t.texts().toString());
            t.silent(13);
            assertEquals(List.of(), t.calls);
            t.silent(1);
            assertEquals(List.of("stepAway RED MEDIUM"), t.calls);
            assertFalse(t.prompt().isVisible());
        });
    }

    @Test
    void anyActionBetweenTheMissedTurnsStartsTheCountAgain() throws Exception {
        table(t -> {
            t.missTurn();
            t.act();
            t.act();                                         // red plays this one
            t.act();
            t.missTurn();
            t.act();
            assertEquals(R, t.game.current().color());
            t.silent(300);
            assertFalse(t.prompt().isVisible(), "missed, played, missed: not two in a row");
        });
    }

    @Test
    void anAnsweredQuestionIsAlsoASignOfThePlayer() throws Exception {
        table(t -> {
            t.missTurn();
            t.act();
            t.frame.playerActed(R);
            t.missTurn();
            t.act();
            t.silent(300);
            assertFalse(t.prompt().isVisible());
        });
    }

    /** A six gives another roll in the same turn, and a forced move can also run out: still one missed turn. */
    @Test
    void severalTimeoutsInOneTurnCountOnce() throws Exception {
        table(t -> {
            t.turnTimeRunsOut();
            t.turnTimeRunsOut();
            assertEquals(Map.of(R, 1), field(t.frame, "missedTurns").get(t.frame));
        });
    }

    @Test
    void waitGivesTheFullTimeAndThePlayerIsNotAskedAgainInThisTurn() throws Exception {
        table(t -> {
            t.redMissesTwoTurns();
            t.silent(2);
            field(t.frame, "turnElapsed").setLong(t.frame, 20_000);
            t.press("I'M HERE, WAIT");
            assertFalse(t.prompt().isVisible());
            assertEquals(0L, field(t.frame, "turnElapsed").get(t.frame));
            t.silent(300);
            assertFalse(t.prompt().isVisible());
            assertEquals(List.of(), t.calls);
        });
    }

    @Test
    void theLevelChosenInTheQuestionPlaysForThePlayerWhoseTurnItIs() throws Exception {
        for (var choice : Map.of("Red · Beginner", "EASY", "Red · Regular", "MEDIUM", "Red · Pro", "HARD").entrySet()) {
            table(t -> {
                t.redMissesTwoTurns();
                t.silent(2);
                t.press(choice.getKey());
                assertEquals(List.of("stepAway RED " + choice.getValue()), t.calls);
                assertFalse(t.prompt().isVisible());
            });
        }
    }

    @Test
    void theLastHumanIsNeverAskedOrReplaced() throws Exception {
        table(t -> {
            t.redMissesTwoTurns();
            t.silent(2);
            assertTrue(t.prompt().isVisible());
            t.mayLeave.clear();                              // the other human left meanwhile
            t.silent(1);
            assertFalse(t.prompt().isVisible());
            t.silent(300);
            assertEquals(List.of(), t.calls);
        });
    }

    /** Two pauses must not fight: with everybody away the game stops, and nobody is replaced before or after it. */
    @Test
    void whenEverybodyIsAwayTheGamePausesInsteadOfAsking() throws Exception {
        for (int humans : new int[]{2, 3, 4}) {
            table(t -> {
                t.seats(humans);
                int turns = Math.max(3, humans);
                for (int i = 0; i < turns; i++) {
                    assertFalse(t.frame.isPaused(), humans + " humans, after " + i);
                    t.silent(20);
                    assertFalse(t.prompt().isVisible());
                    t.missTurn();
                }
                assertTrue(t.frame.isPaused(), humans + " humans");
                assertEquals(List.of(), t.calls);
                t.frame.setPaused(false);
                t.silent(300);
                assertFalse(t.prompt().isVisible(), "somebody pressed CONTINUE: the count starts again");
            });
        }
    }

    /** Three of four are away and one plays: the player who is there is not stopped, and the others are replaced. */
    @Test
    void onePresentPlayerIsNotPausedByThreeAbsentOnes() throws Exception {
        table(t -> {
            t.seats(4);
            for (int round = 0; round < 2; round++) {
                for (int absent = 0; absent < 3; absent++) t.missTurn();
                assertFalse(t.frame.isPaused());
                t.act();
            }
            t.silent(17);
            assertEquals(List.of("stepAway RED MEDIUM"), t.calls);
        });
    }

    @Test
    void thePromptClosesWhenThePlayerActsPausesOrTheTurnChanges() throws Exception {
        table(t -> {
            t.redMissesTwoTurns();
            t.silent(2);
            t.frame.setPaused(true);
            assertFalse(t.prompt().isVisible());
            t.silent(100);
            assertFalse(t.prompt().isVisible(), "a paused game is not a silent player");
            t.frame.setPaused(false);
            t.silent(2);
            assertTrue(t.prompt().isVisible());
            t.roll(6);
            assertFalse(t.prompt().isVisible(), "rolling is an answer");
            t.silent(100);
            assertFalse(t.prompt().isVisible());
            t.frame.showMainMenu();
            assertFalse(((Timer) field(t.frame, "idleTimer").get(t.frame)).isRunning());
        });
    }

    @Test
    void theComputersTurnAndAnotherWindowAreNotSilence() throws Exception {
        table(t -> {
            t.redMissesTwoTurns();
            t.frame.render(t.game, true);
            t.silent(100);
            t.frame.render(t.game, false);
            t.active = false;
            t.silent(100);
            assertFalse(t.prompt().isVisible());
            assertEquals(List.of(), t.calls);
        });
    }

    @Test
    void theTurnTimeDoesNotEndWhileTheComputerIsAboutToTakeOver() throws Exception {
        table(t -> {
            t.redMissesTwoTurns();
            t.silent(2);
            t.turnTimeRunsOut();
            assertEquals(R, t.game.current().color(), "the countdown on the screen decides, not the turn time");
            t.silent(15);
            assertEquals(List.of("stepAway RED MEDIUM"), t.calls);
        });
    }

    @Test
    void aScreenThatWasLeftListensToNothingAndAClosedMatchShowsNothing() throws Exception {
        table(t -> {
            int with = Toolkit.getDefaultToolkit().getAWTEventListeners().length;
            for (int i = 0; i < 5; i++) { t.frame.showMainMenu(); t.frame.showGame(); }
            assertEquals(with, Toolkit.getDefaultToolkit().getAWTEventListeners().length);
            t.frame.showMainMenu();
            assertEquals(with - 1, Toolkit.getDefaultToolkit().getAWTEventListeners().length);
            t.frame.setSeatsOpen(false);
            t.frame.showGame();
            t.frame.render(t.game, false);
            t.redMissesTwoTurns();
            t.silent(100);
            assertFalse(t.prompt().isVisible());
            assertEquals(0, all(t.frame, SeatButton.class).size());
            assertFalse(((JMenuItem) field(t.frame, "playersMenuItem").get(t.frame)).isEnabled());
        });
    }

    // ------------------------------------------------------------------------------------------ cards and windows

    @Test
    void everyHumanHasAButtonOnTheCardAndAnAbsentOneComesBackWithIt() throws Exception {
        table(t -> {
            assertEquals(2, all(t.frame, SeatButton.class).size());
            t.whenDialogOpens(dialog -> {
                assertTrue(t.frame.isPaused(), "nobody plays behind the choice");
                all(dialog, JButton.class).stream().filter(b -> b.getText().endsWith(" · Pro")).findFirst().orElseThrow().doClick(0);
            });
            t.click(all(t.frame, SeatButton.class).get(0));
            t.checkDialog();
            assertFalse(t.frame.isPaused());
            assertEquals(1, t.calls.size());
            assertTrue(t.calls.get(0).matches("stepAway (RED|GREEN) HARD"), t.calls.toString());
            t.calls.clear();
            t.whenDialogOpens(Window::dispose);
            t.click(all(t.frame, SeatButton.class).get(0));
            assertEquals(List.of(), t.calls, "closing the choice changes nothing");
            t.mayLeave.clear();
            t.click(all(t.frame, SeatButton.class).get(0));
            assertEquals(1, t.calls.size(), "the last player is not offered a choice, the controller explains and pauses");
            t.calls.clear();
            t.frame.setPlayerControls(Map.of(R, AiLevel.HARD, G, AiLevel.HUMAN), Set.of(R));
            t.frame.render(t.game, true);
            var back = all(t.frame, SeatButton.class).stream()
                    .filter(b -> b.getAccessibleContext().getAccessibleName().equals("Red: take your pieces back")).toList();
            assertEquals(1, back.size());
            t.click(back.get(0));
            assertEquals(List.of("comeBack RED"), t.calls);
            t.frame.setPaused(true);
            t.click(back.get(0));
            assertEquals(1, t.calls.size(), "nothing changes behind the pause");
            t.frame.setPlayerControls(Map.of(R, AiLevel.HARD, G, AiLevel.HUMAN));
            t.frame.render(t.game, true);
            assertEquals(1, all(t.frame, SeatButton.class).size(), "a real computer player has no button");
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void theCardButtonStaysInsideTheCardWithALongName(boolean hebrew) throws Exception {
        table(t -> {
            Messages.apply(hebrew);
            var game = engine.start(Difficulty.EASY, List.of("A very long player name", "Green"));
            for (var away : List.of(Set.<PlayerColor>of(), Set.of(R))) {
                t.frame.setPlayerControls(Map.of(R, away.isEmpty() ? AiLevel.HUMAN : AiLevel.HARD, G, AiLevel.HUMAN), away);
                t.frame.render(game, !away.isEmpty());
                for (var button : all(t.frame, SeatButton.class)) {
                    var card = button.getParent();
                    card.setSize(card.getPreferredSize());
                    card.doLayout();
                    assertTrue(new Rectangle(card.getSize()).contains(button.getBounds()), "" + button.getBounds());
                    assertTrue(button.getX() > 100, "room for the counts");
                    assertTrue(button.getY() > 60, "below the heroes");
                    card.paint(new BufferedImage(234, 96, BufferedImage.TYPE_INT_ARGB).createGraphics());
                }
            }
        });
    }

    @Test
    void thePlayersWindowOffersOnlyWhatIsPossible() throws Exception {
        table(t -> {
            var controls = Map.of(R, AiLevel.HARD, G, AiLevel.HUMAN);
            t.whenDialogOpens(dialog -> {
                var buttons = all(dialog, JButton.class);
                Messages.refresh(dialog);
                assertTrue(all(dialog, JLabel.class).stream().map(JLabel::getText).toList().containsAll(List.of("Red · Pro", "Green")));
                assertTrue(buttons.stream().filter(b -> b.getText().equals("I'M BACK")).allMatch(Component::isEnabled));
                assertFalse(buttons.stream().filter(b -> b.getText().equals("STEP AWAY")).findFirst().orElseThrow().isEnabled(),
                        "the last human cannot leave");
                buttons.stream().filter(b -> b.getText().equals("I'M BACK")).findFirst().orElseThrow().doClick(0);
            });
            assertEquals(R, SeatsDialog.choose(t.frame, t.game, controls, Set.of(R), c -> false));
            t.checkDialog();
            t.whenDialogOpens(Window::dispose);
            assertNull(SeatsDialog.choose(t.frame, t.game, controls, Set.of(R), c -> true), "closing changes nothing");
        });
    }

    @Test
    void choosingInThePlayersWindowResumesTheGameAndChangesTheSeat() throws Exception {
        table(t -> {
            t.whenDialogOpens(dialog -> {
                assertTrue(t.frame.isPaused(), "nobody plays behind the window");
                all(dialog, JButton.class).stream().filter(b -> b.getText().equals("STEP AWAY")).findFirst().orElseThrow().doClick(0);
                t.whenDialogOpens(levels -> all(levels, JButton.class).stream()
                        .filter(b -> b.getText().equals("Red · Beginner")).findFirst().orElseThrow().doClick(0));
            });
            ((JMenuItem) field(t.frame, "playersMenuItem").get(t.frame)).doClick(0);
            t.checkDialog();
            assertFalse(t.frame.isPaused());
            assertEquals(List.of("stepAway RED EASY"), t.calls);
        });
    }

    /** Somebody presses SWAP and is already gone: the choice does not hold the match. */
    /** The window opened under the mouse: the second click of a double click must not choose, and time does not either. */
    @Test
    void theChoiceWaitsForAPressAndIgnoresADoubleClick() throws Exception {
        table(t -> {
            boolean[] seen = {false, false};
            int[] looks = {0};
            Timer look = new Timer(100, null);
            look.addActionListener(e -> {
                for (Window w : Window.getWindows()) {
                    if (!(w instanceof JDialog dialog) || !dialog.isShowing()) continue;
                    if (looks[0]++ == 0) seen[0] = dialog.getGlassPane().isVisible();
                    if (looks[0] < 25) return;
                    seen[1] = !dialog.getGlassPane().isVisible();
                    dialog.dispose();
                }
            });
            look.start();
            try { assertNull(SubstituteChoice.choose(t.frame, "Red")); } finally { look.stop(); }
            assertTrue(seen[0], "a click right after opening is taken by the glass pane");
            assertTrue(seen[1], "and then the window works and is still open");
        });
    }

    @Test
    void theChoiceCanBeLeftWithoutChoosing() throws Exception {
        table(t -> {
            t.whenDialogOpens(dialog -> all(dialog, JButton.class).stream()
                    .filter(b -> b.getText().equals("STAY IN THE GAME")).findFirst().orElseThrow().doClick(0));
            assertNull(SubstituteChoice.choose(t.frame, "Red"));
            t.checkDialog();
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {100, 125, 150, 175})
    void theChoiceShowsEveryWordAtEveryTextSize(int size) throws Exception {
        table(t -> {
            int before = Accessibility.size(Accessibility.Size.TEXT_SIZE);
            Accessibility.set(Accessibility.Size.TEXT_SIZE, size);
            try {
                for (boolean hebrew : new boolean[]{false, true}) {
                    Messages.apply(hebrew);
                    t.whenDialogOpens(dialog -> {
                        var shown = all(dialog, JLabel.class).stream().map(JLabel::getText).toList();
                        for (String title : hebrew ? List.of("מתחיל", "רגיל", "מקצועי") : List.of("Beginner", "Regular", "Pro")) {
                            assertTrue(shown.stream().anyMatch(s -> s.startsWith("Max") && s.endsWith(" · " + title)), title + shown);
                        }
                        for (JLabel label : all(dialog, JLabel.class)) {
                            assertTrue(label.getHeight() >= label.getPreferredSize().height || label.getText().startsWith("<html>"),
                                    label.getText() + " " + label.getSize() + " needs " + label.getPreferredSize());
                            assertTrue(label.getText().startsWith("<html>") || label.getWidth() >= label.getPreferredSize().width,
                                    label.getText() + " " + label.getSize() + " needs " + label.getPreferredSize());
                            if (label.getText().startsWith("<html>")) {
                                var html = (javax.swing.text.View) label.getClientProperty("html");
                                html.setSize(label.getWidth(), 0);
                                assertTrue(html.getPreferredSpan(javax.swing.text.View.Y_AXIS) <= label.getHeight() + 1,
                                        label.getText() + " is cut at " + label.getSize());
                            }
                        }
                    });
                    SubstituteChoice.choose(t.frame, "Maximiliana Longname");
                    t.checkDialog();
                }
            } finally {
                Accessibility.set(Accessibility.Size.TEXT_SIZE, before);
            }
        });
    }

    @Test
    void theSummaryListsOnlyWhatHappened() {
        var quiet = new ReturnSummary("Dana", R, AiLevel.EASY, 2, 1, 0, 0, Map.of(), 0, 0, 0, 0, 0, 1, 3, 0);
        assertEquals(List.of("Turns played 2", "Moves 1", "Now at Home 1 / 4", "Now in the castle 3 / 4"), rows(quiet));
        var full = new ReturnSummary("Dana", R, AiLevel.EASY, 9, 8, 2, 1, Map.of(SurpriseOutcome.LOSE_NEXT_TURN, 2),
                1, 2, 3, 4, 1, 4, 0, 2);
        assertEquals(List.of("Turns played 9", "Moves 8", "Questions answered correctly 2 / 3",
                "Surprise: lose the next turn ×2", "Your pieces that were captured 1",
                "Your pieces pushed back by opponents 2", "Opponent pieces captured 3", "Opponent pieces pushed back 4",
                "Pieces that reached Home 1", "Now at Home 4 / 4", "Now in the castle 0 / 4", "Finished in place 2"), rows(full));
    }

    private static List<String> rows(ReturnSummary summary) {
        return ReturnSummaryDialog.rows(summary).stream().map(row -> row.label() + " " + row.value()).toList();
    }

    // ------------------------------------------------------------------------------------------ silence in a question

    @Test
    void aSilentQuestionIsAnsweredByTheComputerWhenAgreed() throws Exception {
        table(t -> {
            t.answersDialogsAsActive = true;
            var watch = new IdleWatch(300, 300);
            var asked = new ArrayList<String>();
            var handOvers = new ArrayList<Integer>();
            var result = t.ask(new QuestionDialog.Absence("Red", watch, () -> true, level -> { handOvers.add(level.ordinal()); return 2; }, false),
                    asked, 8_000);
            assertEquals(List.of(AiLevel.MEDIUM.ordinal()), handOvers);
            assertEquals(2, result.selected());
            assertTrue(asked.stream().anyMatch(s -> s.startsWith("Red, are you still here? The AI answers in")), asked.toString());
        });
    }

    @Test
    void aSilentQuestionOfTheLastPlayerOnlyAsksAndLeavesTheAnswerToThem() throws Exception {
        table(t -> {
            t.answersDialogsAsActive = true;
            var asked = new ArrayList<String>();
            var result = t.ask(new QuestionDialog.Absence("Red", new IdleWatch(300, 300), () -> false,
                    level -> { throw new AssertionError("nobody may replace the last player"); }, false), asked, 1_800);
            assertEquals(-1, result.selected());
            assertTrue(asked.contains("Red, are you still here?"), asked.toString());
            assertTrue(asked.stream().noneMatch(s -> s.startsWith("LET AI ANSWER")));
        });
    }

    // ------------------------------------------------------------------------------------------ setup and language


    /** Every choice of the setup form can be reached at every text size; what does not fit is scrolled to. */
    @ParameterizedTest
    @ValueSource(ints = {100, 125, 150, 175})
    void theSetupFormCutsNothingOffWithBiggerText(int size) throws Exception {
        table(t -> {
            int before = Accessibility.size(Accessibility.Size.TEXT_SIZE);
            Accessibility.set(Accessibility.Size.TEXT_SIZE, size);
            try {
                t.frame.setSize(1024, 700);
                t.frame.showSetup();
                t.frame.addNotify();
                t.frame.validate();
                var page = all(t.frame, SetupPage.class).get(0);
                Messages.refresh(page);
                t.frame.validate();
                var box = ((JButton[]) field(page, "modeButtons").get(page))[2];      // the last choice of the form
                var form = box.getParent().getParent().getParent().getParent();       // row, card, stack, form
                var where = SwingUtilities.convertRectangle(box.getParent(), box.getBounds(), form);
                assertTrue(new Rectangle(form.getSize()).contains(where), where + " in " + form.getSize());
                assertFalse(where.intersects(form.getComponent(1).getBounds()), "the start button covers it");
            } finally {
                Accessibility.set(Accessibility.Size.TEXT_SIZE, before);
            }
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"LEAVING FOR A MOMENT", "Who plays for Dana?", "SWAP", "STAY IN THE GAME",
            "The same pieces and the same place. They are yours again when you press I'M BACK.", "OR LET THE AI PLAY FOR YOU:",
            "Easy level: moves at random", "Medium level: captures and looks for safe squares",
            "Hard level: also protects the pieces", "Beginner", "Regular", "Pro", "Dana · Beginner", "Dana · Regular", "Dana · Pro",
            "Dana, are you still here?","Dana, are you still here? The AI answers in 7 seconds.",
            "No answer? Dana · Regular takes over in 7 seconds.",
            "I'M HERE, WAIT", "LET AI ANSWER", "You have 12 paws. The AI knows the answer.", "You need 4 more paws.", "You need 1 more paw.",
            "To use paws, choose a player name in Game Setup.", "The AI answered. You paid 10 paws.",
            "The payment did not work. No paws were taken.", "#07  Dana bought an answer for 10 paws.", "I'M BACK",
            "PLAYERS", "CLOSE", "STEP AWAY", "Dana: take your pieces back", "Dana: step away, the AI plays for you",
            "The AI is playing", "WHO IS PLAYING?", "Players (step away / come back)",
            "The AI can play for a player who steps away. At least one player must stay.",
            "You are the only player here, so the game waits until you come back.",
            "Dana stepped away. Dana · Pro plays for them.", "#07  Dana stepped away. Dana · Beginner plays for them.", "Dana is back.",
            "#12  Dana is back.", "WHILE YOU WERE AWAY", "Welcome back, Dana!", "Played for you: Dana · Pro", "CONTINUE THE GAME",
            "Nothing changed yet: the AI had no turn.", "Your pieces are where you left them.",
            "Turns played", "Moves", "Questions answered correctly", "Surprise: direct finish", "Surprise: opponent moves back",
            "Surprise: return to the castle", "Surprise: three squares back", "Surprise: lose the next turn",
            "Surprise: UltraBoost roll", "Your pieces that were captured", "Your pieces pushed back by opponents",
            "Opponent pieces captured", "Opponent pieces pushed back", "Pieces that reached Home", "Now at Home",
            "Now in the castle", "Finished in place"})
    void everyNewTextIsHebrewInAHebrewGame(String english) throws Exception {
        table(t -> {
            Messages.apply(true);
            String hebrew = Messages.get(english).replace("Dana", "").replaceAll("[\\p{Punct}·\\d\\s\\u200e\\u200f\\u2066-\\u2069]", "");
            assertTrue(hebrew.matches("[\\u0590-\\u05ff־„”]+"), english + " -> " + Messages.get(english));
        });
    }

    @Test
    void theRulesExplainIt() throws Exception {
        table(t -> {
            Messages.apply(true);
            Field rule = RulesDialog.class.getDeclaredField("AWAY_RULE");
            rule.setAccessible(true);
            String text = (String) rule.get(null);
            assertNotEquals(text, Messages.get(text));
            assertTrue(Messages.get(text).contains("חזרתי"), "the rules name the button that the player sees");
        });
    }

    // ------------------------------------------------------------------------------------------------ driver

    private interface Play { void run(Table t) throws Exception; }
    private interface OnDialog { void open(JDialog dialog) throws Exception; }

    private void table(Play play) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        try {
            SwingUtilities.invokeAndWait(() -> {
                Theme.install();
                Messages.apply(false);
                var table = new Table();
                var focus = KeyboardFocusManager.getCurrentKeyboardFocusManager();
                try {
                    KeyboardFocusManager.setCurrentKeyboardFocusManager(new DefaultKeyboardFocusManager() {
                        @Override public Window getActiveWindow() { return table.activeWindow(); }
                    });
                    table.open();
                    play.run(table);
                    table.checkDialog();
                } catch (Exception failure) {
                    throw new AssertionError(failure);
                } finally {
                    KeyboardFocusManager.setCurrentKeyboardFocusManager(focus);
                    Messages.apply(false);
                    table.frame.showMainMenu();
                    table.frame.dispose();
                }
            });
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof Error error) throw error;
            throw failure;
        }
    }

    private final class Table {
        final GameFrame frame = new GameFrame();
        GameSession game = engine.start(Difficulty.EASY, List.of("Red", "Green"));
        final List<String> calls = new ArrayList<>();
        final Set<PlayerColor> mayLeave = EnumSet.of(R, G);
        boolean active = true, answersDialogsAsActive;
        private Throwable dialogFailure;

        Window activeWindow() {
            if (answersDialogsAsActive) {
                for (Window w : Window.getWindows()) if (w instanceof JDialog && w.isShowing()) return w;
            }
            return active ? frame : null;
        }

        void open() throws Exception {
            Field actions = field(frame, "actions");
            actions.set(frame, Proxy.newProxyInstance(GameFrame.class.getClassLoader(), new Class<?>[]{actions.getType()},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "canStepAway" -> mayLeave.contains((PlayerColor) args[0]);
                        case "stepAway" -> { calls.add("stepAway " + ((PlayerColor) args[0]).name() + " " + ((AiLevel) args[1]).name()); yield null; }
                        case "comeBack" -> { calls.add(method.getName() + " " + ((PlayerColor) args[0]).name()); yield null; }
                        case "timeOut" -> { if (passOnTimeOut) { engine.timeOut(game); frame.render(game, false); } yield null; }
                        case "roll" -> { engine.roll(game, die(face)); frame.render(game, false); yield null; }
                        default -> null;
                    }));
            assertEquals(R, game.current().color());
            frame.setPlayerControls(Map.of(R, AiLevel.HUMAN, G, AiLevel.HUMAN));
            frame.setSeatsOpen(true);
            frame.showGame();
            frame.render(game, false);
        }

        private boolean passOnTimeOut;
        private int face = 1;

        /** Another match with so many humans. */
        void seats(int humans) {
            game = engine.start(Difficulty.EASY, List.of("Red", "Green", "Yellow", "Blue").subList(0, humans));
            var controls = new java.util.EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
            game.players().forEach(p -> controls.put(p.color(), AiLevel.HUMAN));
            frame.setPlayerControls(controls);
            frame.setSeatsOpen(true);
            frame.render(game, false);
        }

        /** The time of this turn runs out and the next player is on turn. */
        void missTurn() throws Exception {
            passOnTimeOut = true;
            try { turnTimeRunsOut(); } finally { passOnTimeOut = false; }
        }

        /** The roll button, as the player presses it. */
        void roll(int shown) throws Exception {
            face = shown;
            ((JButton) field(frame, "rollButton").get(frame)).doClick(0);
        }

        /** The player on turn rolls a number that moves nothing out of the castle, and the turn passes. */
        void act() throws Exception {
            roll(1);
            engine.pass(game);
            frame.render(game, false);
        }

        void redMissesTwoTurns() throws Exception {
            for (int i = 0; i < 2; i++) { missTurn(); act(); }
            assertEquals(R, game.current().color());
        }

        AwayPrompt prompt() throws Exception { return (AwayPrompt) field(frame, "awayPrompt").get(frame); }

        List<String> texts() throws Exception { return all(prompt(), JLabel.class).stream().map(JLabel::getText).toList(); }

        void press(String text) throws Exception {
            all(prompt(), JButton.class).stream().filter(b -> b.getText().equals(text)).findFirst()
                    .orElseThrow(() -> new AssertionError("no button " + text)).doClick(0);
        }

        /** So many seconds without a key, click or mouse movement, one tick of the watch for each. */
        void silent(int seconds) throws Exception {
            Timer watch = (Timer) field(frame, "idleTimer").get(frame);
            for (int i = 0; i < seconds; i++) {
                field(frame, "idleTick").setLong(frame, Activity.now() - 1000);
                if (watch.isRunning()) watch.getActionListeners()[0].actionPerformed(null);
            }
        }

        void mouse() throws Exception {
            var event = new MouseEvent(frame, MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0, 5, 5, 0, false);
            for (var listener : Toolkit.getDefaultToolkit().getAWTEventListeners(AWTEvent.MOUSE_MOTION_EVENT_MASK)) {
                listener.eventDispatched(event);
            }
        }

        void click(SeatButton button) {
            for (int id : new int[]{MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED}) {
                button.dispatchEvent(new MouseEvent(button, id, System.currentTimeMillis(), 0, 5, 5, 1, false, MouseEvent.BUTTON1));
            }
        }

        void turnTimeRunsOut() throws Exception {
            field(frame, "turnElapsed").setLong(frame, 29_990);
            field(frame, "lastTick").setLong(frame, Activity.now() - 100);
            ((Timer) field(frame, "turnTimer").get(frame)).getActionListeners()[0].actionPerformed(null);
        }

        void whenDialogOpens(OnDialog action) {
            Timer look = new Timer(20, null);
            look.addActionListener(e -> {
                for (Window w : Window.getWindows()) {
                    if (!(w instanceof JDialog dialog) || !dialog.isShowing()) continue;
                    look.stop();
                    try { action.open(dialog); } catch (Throwable failure) { dialogFailure = failure; }
                    dialog.dispose();
                }
            });
            look.start();
        }

        void checkDialog() { if (dialogFailure != null) throw new AssertionError(dialogFailure); }

        /** Shows a question that nobody touches and records every text on it; closed after {@code limit} milliseconds. */
        QuestionDialog.Result ask(QuestionDialog.Absence absence, List<String> seen, int limit) throws Exception {
            var question = new Question("Q-1", Difficulty.EASY, "QA", "Which one?", List.of("a", "b", "c", "d"), 2, "Because.");
            var method = QuestionDialog.class.getDeclaredMethod("askRecorded", JFrame.class, Question.class, int.class,
                    GameSession.class, GameSession.PendingQuestion.class, QuestionDialog.Absence.class);
            method.setAccessible(true);
            long end = System.nanoTime() + limit * 1_000_000L;
            Timer look = new Timer(40, null);
            look.addActionListener(e -> {
                for (Window w : Window.getWindows()) {
                    if (!(w instanceof JDialog dialog) || !dialog.isShowing()) continue;
                    all(dialog, JLabel.class).forEach(l -> seen.add(l.getText()));
                    all(dialog, JButton.class).stream().filter(Component::isVisible).forEach(b -> seen.add(b.getText()));
                    if (System.nanoTime() > end) dialog.dispose();
                }
            });
            look.start();
            try { return (QuestionDialog.Result) method.invoke(null, frame, question, -1, null, null, absence); }
            finally { look.stop(); }
        }
    }

    private static Random die(int face) {
        return new Random() { @Override public int nextInt(int bound) { return face - 1; } };
    }

    private static Field field(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <T extends Component> List<T> all(Container root, Class<T> type) {
        var found = new ArrayList<T>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) found.add(type.cast(child));
            if (child instanceof Container container) found.addAll(all(container, type));
        }
        return found;
    }
}
