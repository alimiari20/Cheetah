package view;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import javax.swing.*;
import model.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** A Ludo 13 match on its real screen: every step is pressed by a player and read back from the saved match. */
class TeamMatchScreenTest {
    private static final List<String> NAMES = List.of("Maya", "Omar", "Adam", "Noa");
    private static final Map<PlayerColor, AiLevel> HUMANS = seats(), COMPUTERS = seats(RED, GREEN, YELLOW, BLUE);
    @TempDir Path home;
    private ScreenPlayer player;

    @BeforeEach
    void openTheGame() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        player = new ScreenPlayer(home);
    }

    @AfterEach
    void closeTheGame() throws Exception {
        if (player != null) player.close();
    }

    // ------------------------------------------------------------------------------------ from the menu to a match

    @Test
    void aNewMatchKeepsTheTypedNamesAndCanBeResumedAfterLeaving() throws Exception {
        ScreenPlayer.begin(() -> D13Mode.open(player.frame));
        player.press("New match");
        player.await("the setup page", () -> !ScreenPlayer.all(player.front(), D13MatchSetup.class).isEmpty());
        ScreenPlayer.get(() -> {
            var setup = ScreenPlayer.all(player.front(), D13MatchSetup.class).get(0);
            setup.fields[0].setText("Maya");
            setup.teamFields[0].setText("Tigers");
            return null;
        });
        ScreenPlayer.begin(() -> ScreenPlayer.all(player.front(), D13MatchSetup.class).get(0).start.doClick(0));
        player.await("the board", () -> page() != null && page().roll.isEnabled());
        var saved = onlySavedMatch();
        assertTrue(saved.containsValue("Maya"));
        assertEquals("Tigers", TeamMatch.teamName(saved, 1));

        pressBesideTheBoard("Pause [Esc]");
        player.press("Save & exit");
        player.press("LEAVE MATCH");
        player.await("the menu", () -> page() == null);
        assertEquals(saved.getProperty("id"), onlySavedMatch().getProperty("id"), "leaving keeps the match");

        ScreenPlayer.begin(() -> D13Mode.open(player.frame));
        player.press("Resume");
        player.awaitText("Continue a saved match");
        player.awaitText("Tigers");
        player.press("Resume");
        player.await("the same board", () -> page() != null && page().roll.isEnabled());
        assertEquals(saved, onlySavedMatch(), "opening a match plays nothing");
    }

    @Test
    void resumeWithoutASavedMatchSaysSoAndReturnsToTheFirstPage() throws Exception {
        ScreenPlayer.begin(() -> D13Mode.open(player.frame));
        player.press("Resume");
        player.awaitText("No saved matches.");
        player.press("OK");
        player.awaitText("Two teams, eight heroes each.");
        ScreenPlayer.get(() -> { GameDialog.top(player.frame).goBack(); return null; });
        player.await("the menu", () -> GameDialog.top(player.frame) == null);
        assertNull(ScreenPlayer.get(this::page));
    }

    // ------------------------------------------------------------------------------------------- a player's turn

    @Test
    void rollingShowsTheFaceItsMovesAndSavesTheRoll() throws Exception {
        play(position(HUMANS, RED, null, Map.of("red-0", 4)));
        player.press("Roll [R]");
        player.await("the saved roll", () -> onlySavedMatch().getProperty("revision").equals("2"));
        var face = D13Game.Face.valueOf(onlySavedMatch().getProperty("face"));
        player.awaitText(FamilySettings.title(face));
        player.awaitText(FamilySettings.describe(face));
        assertFalse(ScreenPlayer.get(() -> page().roll.isEnabled()), "one roll in a turn");
    }

    @Test
    void theChosenMoveIsExplainedConfirmedAndSaved() throws Exception {
        play(position(HUMANS, RED, D13Game.Face.K, Map.of("red-0", 4)));
        player.awaitText("Choose a move · 4");
        player.awaitText("Choose a glowing hero or a move above.");
        var moves = moves();
        choose(moves.stream().filter(a -> a.involves("red-0")).findFirst().orElseThrow());
        player.awaitText("The bright outline shows where your hero goes. Press the gold button.");
        player.press("Move selected hero");
        player.await("the saved move", () -> onlySavedMatch().getProperty("red-0").equals("17"));
        assertEquals("RED", onlySavedMatch().getProperty("action.actor"));
        player.awaitText("K · Red Knight: 13 steps forward");
        assertEquals("GREEN", onlySavedMatch().getProperty("current"), "the next player's turn");
    }

    @Test
    void pressingAHeroOnTheBoardKeepsOnlyItsMoves() throws Exception {
        var mode = play(position(HUMANS, RED, D13Game.Face.A, Map.of("red-0", 4)));
        player.awaitText("Choose a move · 5");
        ScreenPlayer.get(() -> { mode.select("red-0"); return null; });
        player.awaitText("Moves for selected hero · 2");
        assertTrue(moves().stream().allMatch(a -> a.involves("red-0")));
        assertNull(ScreenPlayer.get(() -> list().getSelectedValue()), "two moves: the player chooses");
        player.press("Show all moves");
        player.awaitText("Choose a move · 5");
        ScreenPlayer.get(() -> { mode.select("red-1"); return null; });
        player.awaitText("Moves for selected hero · 1");
        assertNotNull(ScreenPlayer.get(() -> list().getSelectedValue()), "a single move is chosen at once");
        ScreenPlayer.get(() -> { mode.select("green-0"); return null; });
        player.awaitText("Moves for selected hero · 1");
    }

    @Test
    void pointingAtAHeroWithOneMoveShowsWhereItGoes() throws Exception {
        var mode = play(position(HUMANS, RED, D13Game.Face.K, Map.of("red-0", 4)));
        player.awaitText("Choose a move · 4");
        assertEquals(List.of(), highlighted());
        ScreenPlayer.get(() -> { mode.hover("red-0"); return null; });
        assertEquals(List.of(square("red-0", 17)), highlighted());
        ScreenPlayer.get(() -> { mode.hover(null); return null; });
        assertEquals(List.of(), highlighted());
        ScreenPlayer.get(() -> { mode.hover("green-0"); return null; });
        assertEquals(List.of(), highlighted(), "nothing to show for another team");
    }

    @Test
    void helpMeChooseSelectsTheBestMoveButLeavesTheDecisionToThePlayer() throws Exception {
        var match = position(HUMANS, RED, D13Game.Face.K, Map.of("red-0", 4));
        play(match);
        player.press("Help me choose");
        player.awaitText("Suggested move selected. Press the gold button if you want to play it.");
        assertEquals(ScreenPlayer.get(match.game::bestAction), ScreenPlayer.get(() -> list().getSelectedValue()));
        assertEquals("1", onlySavedMatch().getProperty("revision"), "nothing was played yet");
    }

    @Test
    void aTurnWithoutAnyMoveIsEndedByThePlayer() throws Exception {
        play(position(HUMANS, RED, D13Game.Face.TWO, Map.of()));
        player.awaitText("No move this turn");
        player.awaitText("No move available. Press End turn.");
        assertFalse(player.offers("Help me choose"));
        player.press("End turn");
        player.await("the next turn", () -> onlySavedMatch().getProperty("current").equals("GREEN"));
        assertEquals("Maya · Pass", onlySavedMatch().getProperty("event"));
    }

    @Test
    void aCaptureIsAnnouncedBeforeAndAfterTheMove() throws Exception {
        int[] meeting = meeting(2);
        play(position(HUMANS, RED, D13Game.Face.TWO, Map.of("red-0", meeting[0], "green-0", meeting[1])));
        player.awaitText("Heroes sent back: 1 · Confirm to move");
        player.press("Move selected hero");
        player.awaitText("Captured 1 · 2 · Red Knight");
        player.await("the saved capture", () -> onlySavedMatch().getProperty("green-0").equals("-1"));
        assertEquals("1", onlySavedMatch().getProperty("capturesRED"));
    }

    @Test
    void helpingThePartnerIsShownWhenAllOwnHeroesAreHome() throws Exception {
        int last = last();
        play(position(HUMANS, RED, null, Map.of("red-0", last, "red-1", last, "red-2", last, "red-3", last)));
        player.awaitText("Helping: ");
        player.awaitText("Roll to help your teammate.");
        player.awaitText("Maya · 4/4");
    }

    // --------------------------------------------------------------------------------------------- star questions

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theAnswerToAStarQuestionMovesTheHeroForwardOrBack(boolean right) throws Exception {
        int star = star();
        var match = position(HUMANS, RED, D13Game.Face.TWO, Map.of("red-0", star - 2));
        var mode = play(match);
        player.press("Move selected hero");
        player.press("SHOW QUESTION");
        assertTrue(ScreenPlayer.get(mode::isBusy));
        int answer = right ? match.pending.correctIndex() : (match.pending.correctIndex() + 1) % 4;
        player.press("CHECK ANSWER");
        player.awaitText("Please select A, B, C or D.");
        ScreenPlayer.get(() -> {
            ScreenPlayer.all(player.front(), JRadioButton.class).get(answer).setSelected(true);
            return null;
        });
        player.press("CHECK ANSWER");
        player.awaitText(right ? "✓  CORRECT!  MOVE 1 SQUARES FORWARD" : "✕  INCORRECT. MOVE 1 SQUARES BACK.");
        player.press("OK");
        player.await("the next turn", () -> page().roll.isEnabled());
        var saved = onlySavedMatch();
        assertEquals(star + (right ? 1 : -1), Integer.parseInt(saved.getProperty("red-0")));
        assertEquals("1", saved.getProperty("askedRED"));
        assertEquals(right ? "1" : "0", saved.getProperty("rightRED", "0"));
    }

    @Test
    void theComputerAnswersItsOwnStarQuestion() throws Exception {
        int star = star();
        var match = position(seats(RED), RED, D13Game.Face.TWO, Map.of("red-0", star - 2));
        play(match);
        player.await("the next player", () -> onlySavedMatch().getProperty("current").equals("GREEN") && page().roll.isEnabled());
        var saved = onlySavedMatch();
        assertEquals("1", saved.getProperty("askedRED"));
        int went = Integer.parseInt(saved.getProperty("red-0")) - star;
        assertEquals(saved.containsKey("rightRED") && !saved.getProperty("rightRED").equals("0") ? 1 : -1, went);
    }

    // ------------------------------------------------------------------------------------- computers and the end

    @Test
    void theComputerRollsAndMovesUntilAHumanIsNext() throws Exception {
        play(position(seats(RED), RED, null, Map.of("red-0", 4)));
        player.await("the human's turn", () -> page().roll.isEnabled());
        assertEquals("GREEN", onlySavedMatch().getProperty("current"));
        assertTrue(Integer.parseInt(onlySavedMatch().getProperty("revision")) >= 3, "a roll and then a move or a pass");
    }

    @Test
    void theComputerPassesWhenItHasNoMove() throws Exception {
        play(position(seats(RED), RED, D13Game.Face.TWO, Map.of()));
        player.awaitText("Robot Cheetah has no move; passing turn.");
        player.await("the human's turn", () -> page().roll.isEnabled());
        assertEquals("Maya · Pass", onlySavedMatch().getProperty("event"));
    }

    @Test
    void theWinningMoveOpensTheVictoryPageAndARematchKeepsTheTeams() throws Exception {
        var winning = nearlyWon(HUMANS);
        play(winning);
        player.press("Move selected hero");
        player.awaitText("★   VICTORY   ★");
        player.awaitText("Tigers");
        player.awaitText("Maya & Adam");
        player.press("Rematch");
        player.await("a new match", () -> page() != null && page().roll.isEnabled());
        assertEquals(1, player.history().teamEntries(true).size());
        var next = onlySavedMatch();
        assertNotEquals(player.history().teamEntries(true).get(0).getProperty("id"), next.getProperty("id"));
        assertEquals("Tigers", TeamMatch.teamName(next, 1));
        assertEquals("-1", next.getProperty("red-0"), "everybody starts again in the castle");
    }

    @Test
    void theComputersFinishTheMatchAndTheMenuIsOneStepAway() throws Exception {
        play(nearlyWon(COMPUTERS));
        player.awaitText("★   VICTORY   ★");
        player.press("Main menu");
        player.await("the menu", () -> page() == null);
        assertEquals("1", player.history().teamEntries(true).get(0).getProperty("winner"));
        assertEquals(List.of(), player.history().teamEntries(false));
    }

    // ---------------------------------------------------------------------------------- pause, settings and rules

    @Test
    void changingTheSeatsWhilePausedHandsThemToTheComputer() throws Exception {
        play(position(HUMANS, GREEN, null, Map.of("red-0", 4)));
        pressBesideTheBoard("Pause [Esc]");
        player.press("Change seats");
        player.await("the seats", () -> seatBoxes().size() == 4);
        ScreenPlayer.get(() -> {
            seatBoxes().get(0).setSelectedItem(AiLevel.HARD);
            return null;
        });
        player.press("OK");
        player.await("the change", () -> onlySavedMatch().getProperty("event").equals("Seats changed"));
        assertEquals("HARD", onlySavedMatch().getProperty("aiRED"));
        assertEquals("HARD", onlySavedMatch().getProperty("replacement.RED"));
        assertEquals("HUMAN", onlySavedMatch().getProperty("aiGREEN"));
        player.awaitText("Maya · 0/4 Robot");
    }

    @Test
    void cancellingTheSeatsOrResumingChangesNothing() throws Exception {
        play(position(HUMANS, RED, null, Map.of("red-0", 4)));
        var before = onlySavedMatch();
        pressBesideTheBoard("Pause [Esc]");
        assertFalse(ScreenPlayer.get(() -> page().roll.isEnabled() && !page().isPaused()), "nobody plays behind the pause");
        player.press("Change seats");
        player.press("Cancel");
        pressBesideTheBoard("Pause [Esc]");
        player.press("Resume");
        player.await("the game", () -> !page().isPaused() && page().roll.isEnabled() && GameDialog.top(player.frame) == null);
        assertEquals(before, onlySavedMatch());
    }

    @Test
    void restartingAsksFirstAndKeepsTheOldMatch() throws Exception {
        play(position(HUMANS, RED, null, Map.of("red-0", 4)));
        String old = onlySavedMatch().getProperty("id");
        pressBesideTheBoard("Pause [Esc]");
        player.press("Restart");
        player.press("CANCEL");
        player.await("the game", () -> GameDialog.top(player.frame) == null);
        assertEquals(old, onlySavedMatch().getProperty("id"));
        pressBesideTheBoard("Pause [Esc]");
        player.press("Restart");
        player.press("NEW MATCH");
        player.await("two matches", () -> player.history().teamEntries(false).size() == 2);
        assertTrue(player.history().teamEntries(false).stream().anyMatch(p -> p.getProperty("id").equals(old)));
    }

    @Test
    void theListOfMovesIsShownOnlyAfterTheRoll() throws Exception {
        play(position(HUMANS, RED, null, Map.of()));
        player.await("the roll button", () -> page().roll.isEnabled());
        assertFalse(player.offers("Help me choose"), "nothing to choose yet");
        assertTrue(ScreenPlayer.all(page(), JList.class).stream().noneMatch(c -> c.isShowing()));
        ScreenPlayer.begin(() -> page().roll.doClick(0));
        player.await("the moves", () -> ScreenPlayer.all(page(), JList.class).stream().anyMatch(c -> c.isShowing()));
    }

    @Test
    void everyPlayerIsReadableInEveryColorProfileAndTheTurnIsMarked() throws Exception {
        play(position(HUMANS, RED, null, Map.of()));
        try {
            for (var profile : Accessibility.Profile.values()) for (boolean dark : new boolean[]{false, true})
                ScreenPlayer.get(() -> {
                    Accessibility.setProfile(profile);
                    Theme.applyAppearance(dark);
                    var players = ScreenPlayer.all(page(), TeamBoard.Chip.class);
                    assertEquals(4, players.size());
                    assertEquals(1, players.stream().filter(p -> p.getText().startsWith("▶")).count(), "not by color alone");
                    for (var one : players)
                        assertTrue(TeamBoard.Chip.contrast(one.plate(), one.getForeground()) >= 4.5, profile + " " + dark + " " + one.getText());
                    return null;
                });
        } finally {
            ScreenPlayer.get(() -> { Accessibility.reset(); Theme.applyAppearance(false); return null; });
        }
    }

    @Test
    void withTheLargestTextThePlayersStandBelowEachOther() throws Exception {
        play(position(HUMANS, RED, null, Map.of()));
        try {
            ScreenPlayer.get(() -> { Accessibility.set(Accessibility.Size.TEXT_SIZE, 175); return null; });
            player.await("names that are not cut", () -> ScreenPlayer.all(page(), TeamBoard.Chip.class).stream()
                    .allMatch(p -> p.getWidth() >= p.getPreferredSize().width && p.getHeight() >= p.getPreferredSize().height));
            pressBesideTheBoard("Pause [Esc]");
            player.await("every button of the pause", () -> {
                var pause = GameDialog.top(player.frame);
                if (pause == null) return false;
                Rectangle all = new Rectangle(pause.getRootPane().getSize());
                var buttons = ScreenPlayer.all(pause.getRootPane(), JButton.class).stream()
                        .filter(b -> !(b.getParent() instanceof JComboBox) && !b.getText().isEmpty()).toList();
                return buttons.size() == 6 && buttons.stream().allMatch(b -> b.getWidth() > b.getFontMetrics(b.getFont()).stringWidth(b.getText()) + 8
                        && b.getHeight() >= b.getFontMetrics(b.getFont()).getHeight()
                        && all.contains(SwingUtilities.convertRectangle(b.getParent(), b.getBounds(), pause.getRootPane())));
            });
            player.press("Resume");
        } finally {
            ScreenPlayer.get(() -> { Accessibility.reset(); return null; });
        }
    }

    @Test
    void theRulesExplainEveryFaceOfTheDie() throws Exception {
        play(position(HUMANS, RED, null, Map.of()));
        pressBesideTheBoard("Pause [Esc]");
        player.press("Learn");
        player.await("the rules", () -> !ScreenPlayer.all(player.front(), JTabbedPane.class).isEmpty());
        String dice = ScreenPlayer.get(() -> {
            var pages = ScreenPlayer.all(player.front(), JTabbedPane.class).get(0);
            assertEquals(4, pages.getTabCount());
            var page = (JScrollPane) pages.getComponentAt(pages.indexOfTab("Dice meanings"));
            return ((JTextArea) page.getViewport().getView()).getText();
        });
        for (var face : D13Game.Face.values()) assertTrue(dice.contains(face.symbol() + " — " + FamilySettings.describe(face)));
        ScreenPlayer.get(() -> { GameDialog.top(player.frame).goBack(); return null; });
        player.press("Resume");
        player.await("the game", () -> page().roll.isEnabled() && GameDialog.top(player.frame) == null);
    }

    @Test
    void theSettingsApplyOnlyWhenTheyAreConfirmed() throws Exception {
        var saved = Theme.preferences();
        var before = new HashMap<String, String>();
        for (String key : saved.keys()) before.put(key, saved.get(key, null));
        try {
            play(position(HUMANS, RED, null, Map.of()));
            boolean large = FamilySettings.large;
            for (String answer : List.of("Cancel", "OK")) {
                pressBesideTheBoard("Pause [Esc]");
                player.press("Settings");
                player.await("the settings", () -> ScreenPlayer.all(player.front(), JCheckBox.class).size() == 6);
                ScreenPlayer.get(() -> {
                    ScreenPlayer.all(player.front(), JCheckBox.class).get(2).setSelected(!large);
                    return null;
                });
                player.press(answer);
                player.press("Resume");
                player.await("the game", () -> GameDialog.top(player.frame) == null);
                assertEquals(answer.equals("OK") != large, FamilySettings.large, answer);
            }
            assertEquals(!large, saved.getBoolean("team.large", large), "remembered for the next time");
            assertEquals(large ? 72 : 86, ScreenPlayer.get(() -> list().getFixedCellHeight()));
        } finally {
            saved.clear();
            before.forEach(saved::put);
            saved.flush();
        }
    }

    @Test
    void aMatchThatCannotBeSavedIsClosedWithAnExplanation() throws Exception {
        var match = position(HUMANS, RED, null, Map.of("red-0", 4));
        play(match);
        var stolen = TeamMatch.restore(onlySavedMatch());
        TeamMatch.save(player.history().teamDatabase(), stolen.frame("Elsewhere", new QuestionBank(new Random(1))));
        player.press("Roll [R]");                              // this step was already saved from another window
        player.awaitText("Could not save. Reopen the last saved turn from Resume.");
        player.press("OK");
        player.await("the menu", () -> page() == null);
        assertEquals("Elsewhere", onlySavedMatch().getProperty("event"), "the saved match is not overwritten");
    }

    // --------------------------------------------------------------------------------------------------- positions

    private static Map<PlayerColor, AiLevel> seats(PlayerColor... computers) {
        var seats = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
        for (var color : PlayerColor.values())
            seats.put(color, List.of(computers).contains(color) ? AiLevel.HARD : AiLevel.HUMAN);
        return seats;
    }

    /** A match in which these heroes stand on these squares, all others in the castle; face null: before the roll. */
    static TeamMatch position(Map<PlayerColor, AiLevel> seats, PlayerColor turn, D13Game.Face face, Map<String, Integer> heroes) {
        var start = new TeamMatch(NAMES, List.of(RED, GREEN, YELLOW, BLUE), D13Game.defaultTeams(), seats, List.of("Tigers", ""));
        var state = start.frame("Start", new QuestionBank(new Random(1)));
        state.setProperty("revision", "0");
        state.setProperty("current", turn.name());
        if (face != null) {
            state.setProperty("phase", GameSession.Phase.SELECT_PIECE.name());
            state.setProperty("face", face.name());
            state.setProperty("bonus", "" + (face == D13Game.Face.SIX));
        }
        heroes.forEach((hero, at) -> state.setProperty(hero, "" + at));
        for (var owner : start.game.session().players()) {
            long home = owner.pieces().stream()
                    .filter(hero -> heroes.getOrDefault(hero.id(), -1) == hero.route(start.game.session().board()).size() - 1).count();
            state.setProperty("home" + owner.color(), "" + home);
        }
        return TeamMatch.restore(state);
    }

    /** Red needs a two for the last hero of its team. */
    static TeamMatch nearlyWon(Map<PlayerColor, AiLevel> seats) {
        var heroes = new HashMap<String, Integer>();
        for (int i = 0; i < 4; i++) {
            heroes.put("red-" + i, last() - (i == 0 ? 2 : 0));
            heroes.put("yellow-" + i, last());
        }
        return position(seats, RED, D13Game.Face.TWO, heroes);
    }

    private static GameSession board() { return position(HUMANS, RED, null, Map.of()).game.session(); }
    private static int last() { return board().findPiece("red-0").route(board().board()).size() - 1; }
    private static String square(String hero, int at) { return board().findPiece(hero).route(board().board()).get(at); }

    /** The first star of red's route that a hero can reach by two steps from outside the castle. */
    static int star() {
        var board = board().board();
        for (int i = 3; ; i++) if ("star".equals(board.cell(square("red-0", i)).symbol())) return i;
    }

    /** A square of red's route and the same place on green's, with an unprotected square that many steps after it. */
    private static int[] meeting(int steps) {
        var board = board().board();
        var green = board().findPiece("green-0").route(board);
        for (int i = 1; ; i++) {
            String target = square("red-0", i + steps);
            if (!board.isSafe(target) && !"star".equals(board.cell(target).symbol()) && green.contains(target))
                return new int[] {i, green.indexOf(target)};
        }
    }

    // -------------------------------------------------------------------------------------------------- the screen

    private D13Mode play(TeamMatch match) throws Exception {
        var mode = ScreenPlayer.get(() -> {
            var opened = new D13Mode(player.frame, match, new QuestionBank(new Random(1)));
            opened.start(false);
            return opened;
        });
        player.await("the first save", () -> !player.history().teamEntries(false).isEmpty() || !player.history().teamEntries(true).isEmpty());
        return mode;
    }

    /** The game ignores these buttons until the last step is saved; then the die can be rolled as well. */
    private void pressBesideTheBoard(String button) throws Exception {
        player.await("the player's turn", () -> page().roll.isEnabled());
        player.press(button);
    }

    private List<JComboBox<?>> seatBoxes() {
        var boxes = new ArrayList<JComboBox<?>>();
        for (JComboBox<?> box : ScreenPlayer.all(player.front(), JComboBox.class))
            if (box.getItemAt(0) instanceof AiLevel) boxes.add(box);
        return boxes;
    }

    private TeamBoard page() {
        return ScreenPlayer.all(player.frame.getContentPane(), TeamBoard.class).stream().findFirst().orElse(null);
    }

    @SuppressWarnings("unchecked")
    private JList<D13Game.Action> list() {
        return (JList<D13Game.Action>) ScreenPlayer.all(page(), JList.class).get(0);
    }

    private List<D13Game.Action> moves() throws Exception {
        return ScreenPlayer.get(() -> Collections.list(((DefaultListModel<D13Game.Action>) list().getModel()).elements()));
    }

    private void choose(D13Game.Action move) throws Exception {
        ScreenPlayer.get(() -> { list().setSelectedValue(move, true); return null; });
    }

    private Collection<String> highlighted() throws Exception {
        return ScreenPlayer.get(() -> {
            var field = BoardPanel.class.getDeclaredField("tutorialHighlights");
            field.setAccessible(true);
            @SuppressWarnings("unchecked") var squares = (Collection<String>) field.get(page().board);
            return List.copyOf(squares);
        });
    }

    private Properties onlySavedMatch() throws Exception {
        var saved = player.history().teamEntries(false);
        assertEquals(1, saved.size());
        return saved.get(0);
    }
}
