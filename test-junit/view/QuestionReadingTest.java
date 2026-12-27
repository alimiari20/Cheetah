package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.List;
import javax.swing.JLabel;
import javax.swing.JRadioButton;
import model.Difficulty;
import model.IdleWatch;
import model.Question;
import model.QuestionTranslation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** The question window with a voice that only writes down what it would say. */
@Timeout(120)
class QuestionReadingTest {
    private static final Question QUESTION = new Question("read", Difficulty.EASY, "Reviews", "Who leads an inspection?",
            List.of("The moderator", "The customer", "The compiler", "The end user"), 0, "The moderator plans it.",
            new QuestionTranslation("מי מוביל ביקורת?", List.of("המנחה", "הלקוח", "המהדר", "המשתמש"), "המנחה מתכנן אותה."));
    private static final List<String> READ = List.of("Who leads an inspection?", "Answer A: The moderator",
            "Answer B: The customer", "Answer C: The compiler", "Answer D: The end user");
    @TempDir Path home;
    private ScreenPlayer player;
    private SpeechReader before;
    private SpeechReaderTest.FakeVoice voice;

    @BeforeEach
    void openTheGame() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        player = new ScreenPlayer(home);
        speakWith("en");
    }

    @AfterEach
    void closeTheGame() throws Exception {
        if (player == null) return;
        voice.held = false;
        ScreenPlayer.get(() -> { Accessibility.reset(); return null; });
        player.close();
        SpeechReader.share(before);
    }

    // RQ-01
    @Test
    void theButtonReadsTheQuestionAndEveryAnswer() throws Exception {
        ask();
        player.press("READ");
        player.await("the whole question", () -> voice.said.equals(READ));
        player.await("the button to read again", () -> player.offers("READ"));
    }

    // RQ-02
    @Test
    void nothingIsReadToAPlayerWhoDidNotAskForIt() throws Exception {
        ask();
        answer();
        player.awaitText("CORRECT!");
        assertTrue(voice.said.isEmpty());
    }

    // RQ-03
    @Test
    void theAccessibilitySettingReadsByItself() throws Exception {
        readAloud();
        ask();
        player.await("the whole question", () -> voice.said.equals(READ));
    }

    // RQ-04
    @Test
    void afterTheAnswerTheResultAndTheReasonAreRead() throws Exception {
        readAloud();
        ask();
        player.await("the whole question", () -> voice.said.equals(READ));
        answer();
        player.await("the reason", () -> voice.said.size() == READ.size() + 2);
        assertEquals(List.of("Correct.", "The moderator plans it."), voice.said.subList(READ.size(), voice.said.size()));
    }

    // RQ-05
    @Test
    void theAnswerBeingReadIsFramedUntilTheVoiceStops() throws Exception {
        voice.heldAt = "Answer B: The customer";
        ask();
        player.press("READ");
        player.await("answer B", () -> voice.said.contains(voice.heldAt));
        player.await("a frame around B only", () -> framed().equals(List.of(1)));
        assertFalse(ScreenPlayer.get(() -> options().get(1).isSelected()), "reading an answer does not choose it");
        player.press("STOP");
        player.await("no frame", () -> framed().isEmpty());
        assertTrue(player.offers("READ"));
        assertFalse(voice.said.contains("Answer C: The compiler"));
    }

    // RQ-06
    @Test
    void closingTheQuestionEndsTheVoice() throws Exception {
        voice.heldAt = "Correct.";
        readAloud();
        ask();
        player.await("the whole question", () -> voice.said.equals(READ));
        answer();
        player.await("the result", () -> voice.said.contains("Correct."));
        player.press("APPLY MOVEMENT & CONTINUE  →");
        player.await("the game", () -> !player.dialogOpen());
        assertFalse(ScreenPlayer.get(SpeechReader.shared()::speaking));
    }

    // RQ-07
    @Test
    void theQuestionOfAComputerIsSilent() throws Exception {
        readAloud();
        ScreenPlayer.begin(() -> QuestionDialog.askRecorded(player.frame, QUESTION, 0));
        player.awaitText("CORRECT!");
        assertFalse(player.offers("READ"));
        assertTrue(voice.said.isEmpty());
    }

    // RQ-08
    @Test
    void aComputerWithoutAVoiceHasNoButton() throws Exception {
        SpeechReader.share(before);
        speakWith();
        ask();
        player.await("no button", () -> !player.offers("READ"));
        answer();
        player.awaitText("CORRECT!");
    }

    // RQ-09
    @Test
    void withoutAHebrewVoiceTheEnglishQuestionIsReadAndTheScreenSaysSo() throws Exception {
        ScreenPlayer.get(() -> { Messages.apply(true); return null; });
        ask();
        player.press(hebrew("READ"));
        player.awaitText(hebrew(QuestionVoice.NO_HEBREW_VOICE));
        player.await("the English question", () -> voice.said.equals(READ));
    }

    // RQ-10
    @Test
    void aHebrewVoiceReadsTheHebrewQuestion() throws Exception {
        SpeechReader.share(before);
        speakWith("en", "he");
        ScreenPlayer.get(() -> { Messages.apply(true); return null; });
        ask();
        player.press(hebrew("READ"));
        player.await("the Hebrew question", () -> voice.said.size() == 5);
        assertEquals("מי מוביל ביקורת?", voice.said.get(0));
        assertEquals("תשובה ב: הלקוח", voice.said.get(2));
    }

    // RQ-11
    @Test
    void aPlayerWhoListensIsNotAway() throws Exception {
        voice.held = true;
        var watch = new IdleWatch(600, 60_000);
        ScreenPlayer.get(() -> { player.frame.toFront(); return null; });
        readAloud();
        ScreenPlayer.begin(() -> QuestionDialog.askRecorded(player.frame, QUESTION, -1, null, null,
                new QuestionDialog.Absence("Dana", watch, () -> true, level -> 0, false)));
        player.await("the voice", () -> !voice.said.isEmpty());
        Thread.sleep(1_500);
        assertFalse(ScreenPlayer.get(watch::asking));
    }

    private void speakWith(String... languages) {
        voice = new SpeechReaderTest.FakeVoice(languages);
        before = SpeechReader.share(voice.reader());
    }

    private void readAloud() throws Exception {
        ScreenPlayer.get(() -> { Accessibility.set(Accessibility.Option.READ_ALOUD, true); return null; });
    }

    private void ask() throws Exception {
        ScreenPlayer.begin(() -> QuestionDialog.ask(player.frame, QUESTION));
        player.await("the question", () -> options().size() == 4);
    }

    private void answer() throws Exception {
        ScreenPlayer.get(() -> { options().get(0).setSelected(true); return null; });
        player.press("CHECK ANSWER");
    }

    private List<JRadioButton> options() { return ScreenPlayer.all(player.front(), JRadioButton.class); }

    private List<Integer> framed() {
        var options = options();
        return java.util.stream.IntStream.range(0, options.size())
                .filter(i -> options.get(i).isBorderPainted()
                        && options.get(i).getBorder() instanceof javax.swing.border.CompoundBorder).boxed().toList();
    }

    private static String hebrew(String text) throws Exception { return ScreenPlayer.get(() -> Messages.get(text)); }
}
