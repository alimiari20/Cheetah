package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.*;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.*;
import javax.swing.text.JTextComponent;
import model.AiLevel;
import model.Difficulty;
import model.IdleWatch;
import model.PlayerColor;
import model.Question;
import model.QuestionBank;
import model.QuestionTranslation;
import model.TeamMatch;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** People who share the screen: nobody sees or hears the question before its player has pressed SHOW QUESTION. */
@Timeout(120)
class QuestionCurtainTest {
    private static final Question QUESTION = new Question("curtain", Difficulty.EASY, "Walkthroughs", "Who leads an inspection?",
            List.of("The moderator", "The customer", "The compiler", "The end user"), 0, "The moderator plans it.",
            new QuestionTranslation("מי מוביל ביקורת?", List.of("המנחה", "הלקוח", "המהדר", "המשתמש"), "המנחה מתכנן אותה."));
    private static final List<String> SECRETS = List.of("inspection", "moderator", "customer", "compiler", "end user",
            "Walkthroughs", "ביקורת", "המנחה", "הלקוח", "המהדר", "המשתמש");
    @TempDir Path home;
    private ScreenPlayer player;
    private SpeechReader before;
    private SpeechReaderTest.FakeVoice voice;
    private boolean watched = true;
    private final AtomicReference<QuestionDialog.Result> result = new AtomicReference<>();

    @BeforeEach
    void openTheGame() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        player = new ScreenPlayer(home);
        voice = new SpeechReaderTest.FakeVoice("en", "he");
        before = SpeechReader.share(voice.reader());
    }

    @AfterEach
    void closeTheGame() throws Exception {
        if (player == null) return;
        set(Accessibility::reset);
        player.close();
        SpeechReader.share(before);
    }

    // QC-01
    @ParameterizedTest @ValueSource(booleans = {false, true})
    void theQuestionIsNeitherShownNorReadableNorHeardBeforeTheButton(boolean hebrew) throws Exception {
        set(() -> Messages.apply(hebrew));
        set(() -> Accessibility.set(Accessibility.Option.READ_ALOUD, true));
        ask("Raghad", new IdleWatch(60_000, 60_000), 0);
        player.awaitText(hebrew ? "Raghad, מוכנים לענות?" : "Raghad, ready to answer?");
        assertNothingLeaks();
        pressKey(java.awt.event.KeyEvent.VK_S);
        Thread.sleep(300);
        assertTrue(voice.said.isEmpty(), "nothing is read aloud: " + voice.said);
        assertNothingLeaks();

        player.press(text(QuestionCurtain.SHOW));
        player.awaitText(hebrew ? "מי מוביל ביקורת?" : "Who leads an inspection?");
        player.await("the voice", () -> voice.said.size() == 5);
        assertFalse(player.offers(text(QuestionCurtain.SHOW)));
        set(() -> options().get(0).setSelected(true));
        player.press(text("CHECK ANSWER"));
        player.press(text("APPLY MOVEMENT & CONTINUE  →"));
        player.await("the answer", () -> result.get() != null);
        assertEquals(new QuestionDialog.Result(0, true), result.get());
    }

    // QC-02
    @Test
    void withNobodyElseAtTheScreenTheQuestionOpensAtOnce() throws Exception {
        watched = false;
        ask("Raghad", new IdleWatch(60_000, 60_000), 0);
        player.awaitText("Who leads an inspection?");
        assertFalse(player.offers(QuestionCurtain.SHOW));
    }

    // QC-03
    @Test
    void aComputerSkipsTheCover() throws Exception {
        ScreenPlayer.begin(() -> result.set(QuestionDialog.askRecorded(player.frame, QUESTION, 1)));
        player.awaitText("Who leads an inspection?");
        assertFalse(player.offers(QuestionCurtain.SHOW));
        player.await("the answer", () -> result.get() != null);
    }

    // QC-04
    @Test
    void aPlayerWhoLeftIsAskedOnTheCoverAndThenTheComputerAnswers() throws Exception {
        FrontWindow.prepare();                               // the time stands still while another program is in front
        set(() -> Accessibility.set(Accessibility.Option.READ_ALOUD, true));
        set(() -> player.frame.toFront());
        ask("Raghad", new IdleWatch(500, 2_500), 1);
        player.awaitText("Raghad, are you still here?");
        assertNothingLeaks();
        player.await("the answer of the computer", () -> result.get() != null);
        assertEquals(new QuestionDialog.Result(1, false), result.get());
        assertTrue(voice.said.isEmpty());
        assertFalse(player.dialogOpen());
    }

    // QC-07
    @Test
    void theTeamGameCoversItsQuestionsToo() throws Exception {
        ScreenPlayer.begin(() -> result.set(QuestionDialog.askTeam(player.frame, QUESTION, "Lana", (index, saved, failed) -> saved.run())));
        player.awaitText("Lana, ready to answer?");
        assertNothingLeaks();
        player.press(QuestionCurtain.SHOW);
        player.awaitText("Who leads an inspection?");
        set(() -> options().get(2).setSelected(true));
        player.press("CHECK ANSWER");
        player.press("OK");
        player.await("the answer", () -> result.get() != null);
        assertEquals(new QuestionDialog.Result(2, false), result.get());
    }

    // QC-12
    @ParameterizedTest @ValueSource(ints = {1, 2})
    void theTeamGameCoversTheQuestionOnlyWhenPeopleShareTheScreen(int people) throws Exception {
        var colors = List.of(PlayerColor.values());
        var controls = new java.util.EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
        for (int i = 0; i < 4; i++) controls.put(colors.get(i), i < people ? AiLevel.HUMAN : AiLevel.EASY);
        var match = new TeamMatch(List.of("Raghad", "Lana", "Ada", "Dana"), colors,
                Map.of(colors.get(0), 1, colors.get(1), 2, colors.get(2), 1, colors.get(3), 2), controls);
        assertEquals(colors.get(0), match.game.session().current().color());
        var mode = ScreenPlayer.get(() -> new D13Mode(player.frame, match, new QuestionBank(new Random(1))));
        set(() -> mode.start(false));
        player.await("the opening save", () -> !mode.isBusy());
        match.pending = QUESTION;
        var ask = D13Mode.class.getDeclaredMethod("resolveEffect");
        ask.setAccessible(true);
        ScreenPlayer.begin(() -> {
            try { ask.invoke(mode); } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
        });
        player.awaitText(people > 1 ? "ready to answer?" : "Who leads an inspection?");
        assertEquals(people > 1, player.offers(QuestionCurtain.SHOW));
        set(mode::close);
    }

    // QC-08: the chosen answer shows as always, only the question is covered
    @Test
    void theChosenAnswerIsNotDisguised() throws Exception {
        ask("Raghad", new IdleWatch(60_000, 60_000), 0);
        player.press(QuestionCurtain.SHOW);
        player.awaitText("Select one answer to continue.");
        assertTrue(ScreenPlayer.get(() -> options().stream().allMatch(o -> o.getIcon() == null && o.getSelectedIcon() == null)));
    }

    // QC-09
    @Test
    void theCheetahRunsAwayFirstAndAClosedWindowEndsItsDash() throws Exception {
        set(() -> FamilySettings.reduced = false);
        ask("Raghad", new IdleWatch(60_000, 60_000), 0);
        player.press(QuestionCurtain.SHOW);
        player.awaitText("Who leads an inspection?");
        set(() -> GameDialog.top(player.frame).dispose());
        ask("Lana", new IdleWatch(60_000, 60_000), 0);
        player.awaitText("Lana, ready to answer?");
        set(() -> {
            ScreenPlayer.all(player.front(), JButton.class).stream().filter(b -> QuestionCurtain.SHOW.equals(b.getText()))
                    .findFirst().orElseThrow().doClick(0);
            assertNothingLeaksNow();
            GameDialog.top(player.frame).dispose();
        });
        Thread.sleep(CheetahPeek.DUCK + CheetahPeek.DASH + 200);
        assertFalse(player.dialogOpen());
        assertTrue(voice.said.isEmpty());
    }

    // QC-10: the answers fill the window as they do without the cover
    @ParameterizedTest @ValueSource(booleans = {false, true})
    void theQuestionIsLaidOutAsWithoutTheCover(boolean hebrew) throws Exception {
        set(() -> Messages.apply(hebrew));
        watched = false;
        ask("Raghad", new IdleWatch(60_000, 60_000), 0);
        player.await("the question", () -> options().size() == 4);
        var expected = ScreenPlayer.get(() -> options().stream().map(Component::getSize).toList());
        set(() -> GameDialog.top(player.frame).dispose());
        watched = true;
        ask("Raghad", new IdleWatch(60_000, 60_000), 0);
        player.press(text(QuestionCurtain.SHOW));
        player.await("the question", () -> options().size() == 4);
        assertEquals(expected, ScreenPlayer.get(() -> options().stream().map(Component::getSize).toList()));
    }

    // QC-11: the colour and the word tell how hard it is; after the answer green and red only mean right and wrong
    @ParameterizedTest @org.junit.jupiter.params.provider.EnumSource(Difficulty.class)
    void theColourFollowsTheDifficulty(Difficulty difficulty) throws Exception {
        var question = new Question("colour", difficulty, "Walkthroughs", QUESTION.text(), QUESTION.choices(), 0, "Because.");
        ScreenPlayer.begin(() -> result.set(QuestionDialog.askTeam(player.frame, question, "Lana", (index, saved, failed) -> saved.run())));
        player.awaitText("ready to answer?");
        player.awaitText(difficulty.name());
        assertEquals(DifficultyLook.color(difficulty), edge());
        player.press(QuestionCurtain.SHOW);
        player.awaitText(difficulty.name() + " QUESTION");
        set(() -> Messages.apply(true));
        player.awaitText("שאלה ברמה");
        set(() -> Messages.apply(false));
        assertEquals(DifficultyLook.color(difficulty), edge());
        set(() -> options().get(0).setSelected(true));
        player.press("CHECK ANSWER");
        player.awaitText("CORRECT!");
        assertEquals(Theme.Tone.BORDER.color(), edge());
    }

    private Color edge() throws Exception { return player.shown(DifficultyLook.Card.class).get(0).edge(); }

    // QC-05
    @Test
    void aNewLanguageAndLookOnTheCoverReachTheQuestion() throws Exception {
        ask("Raghad", new IdleWatch(60_000, 60_000), 0);
        player.awaitText("ready to answer?");
        set(() -> { Messages.apply(true); Theme.applyAppearance(!Theme.isDarkMode()); });
        player.press(text(QuestionCurtain.SHOW));
        player.awaitText("מי מוביל ביקורת?");
        assertTrue(ScreenPlayer.get(() -> options().get(1).getText().contains("הלקוח")));
        assertEquals(Theme.Tone.TEXT.color(), ScreenPlayer.get(() -> options().get(1).getForeground()));
        assertEquals(ComponentOrientation.RIGHT_TO_LEFT, ScreenPlayer.get(() -> options().get(1).getComponentOrientation()));
    }

    // QC-06
    @ParameterizedTest @CsvSource({"100, false", "175, false", "100, true", "175, true"})
    void theLongestNameFits(int size, boolean wideFont) throws Exception {
        set(() -> Accessibility.set(Accessibility.Option.READABLE_FONT, wideFont));
        set(() -> Accessibility.set(Accessibility.Size.TEXT_SIZE, size));
        ask("Alexandria-Montgomery-Li", new IdleWatch(60_000, 60_000), 0);
        player.awaitText("ready to answer?");
        var parts = player.shown(JComponent.class).stream().filter(part -> part instanceof CheetahPeek
                || part instanceof JLabel label && (label.getText().contains("ready") || label.getText().contains("Alexandria"))
                || part instanceof JButton button && QuestionCurtain.SHOW.equals(button.getText())).toList();
        // The fonts of a Mac and of Linux are wider: there the name can have its own line at the normal size too.
        assertTrue(parts.size() == 4 || size == 100 && parts.size() == 3, "with large text the name has its own line");
        for (var part : parts) {
            assertEquals(new Rectangle(part.getSize()), ScreenPlayer.get(part::getVisibleRect), "completely on the screen");
            assertTrue(part.getHeight() >= part.getPreferredSize().height && part.getWidth() >= part.getPreferredSize().width,
                    part.getClass() + " has its size");
        }
    }

    // QC-13
    @ParameterizedTest @ValueSource(booleans = {false, true})
    void aNameOfWideLettersIsDrawnSmallerAndGrowsBackWithTheTextSize(boolean wideFont) throws Exception {
        String wide = "W".repeat(18);                        // fits at the normal size in every font, but not in large text
        set(() -> Accessibility.set(Accessibility.Option.READABLE_FONT, wideFont));
        set(() -> Accessibility.set(Accessibility.Size.TEXT_SIZE, 175));
        ask(wide, new IdleWatch(60_000, 60_000), 0);
        player.awaitText("ready to answer?");
        JLabel name = player.shown(JLabel.class).stream().filter(label -> label.getText().contains(wide)).findFirst().orElseThrow();
        assertTrue(name.getPreferredSize().width <= name.getWidth(), "the whole name is shown");
        assertTrue(name.getFont().getSize() < Theme.font(22, Font.BOLD).getSize(), "it was too long for large text");
        float large = name.getFont().getSize2D();
        set(() -> Accessibility.set(Accessibility.Size.TEXT_SIZE, 100));
        player.await("the normal size", () -> name.getFont().getSize() == 22);
        set(() -> Accessibility.set(Accessibility.Size.TEXT_SIZE, 175));
        player.await("the large size again", () -> name.getFont().getSize2D() == large);
        assertTrue(name.getPreferredSize().width <= name.getWidth());
    }

    /** Looks at every part of the window and at what a screen reader would find, also at parts that are not visible. */
    private void assertNothingLeaks() throws Exception {
        set(this::assertNothingLeaksNow);
    }

    private void assertNothingLeaksNow() {
            for (Component part : ScreenPlayer.all(player.frame.getRootPane(), Component.class)) {
                String shown = part instanceof JLabel label ? label.getText()
                        : part instanceof AbstractButton button ? button.getText()
                        : part instanceof JTextComponent area ? area.getText() : "";
                var spoken = part.getAccessibleContext();
                String all = shown + "\n" + (spoken == null ? "" : spoken.getAccessibleName() + "\n" + spoken.getAccessibleDescription());
                for (String secret : SECRETS) assertFalse(all.contains(secret), secret + " in " + part.getClass() + ": " + all);
            }
    }

    private void ask(String name, IdleWatch watch, int computerAnswer) {
        var absence = new QuestionDialog.Absence(name, watch, () -> true, (AiLevel level) -> computerAnswer, watched);
        ScreenPlayer.begin(() -> result.set(QuestionDialog.askRecorded(player.frame, QUESTION, -1, null, null, absence)));
    }

    private void pressKey(int key) throws Exception {
        set(() -> {
            var target = player.front();
            target.dispatchEvent(new java.awt.event.KeyEvent(target, java.awt.event.KeyEvent.KEY_PRESSED,
                    System.currentTimeMillis(), 0, key, 's'));
        });
    }

    private List<JRadioButton> options() { return ScreenPlayer.all(player.front(), JRadioButton.class); }

    private static String text(String source) throws Exception { return ScreenPlayer.get(() -> Messages.get(source)); }

    private static void set(Runnable change) throws Exception { ScreenPlayer.get(() -> { change.run(); return null; }); }
}
