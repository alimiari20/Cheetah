package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.*;
import model.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The button that buys one answer of the computer with paws. */
@Timeout(120)
class PaidAnswerTest {
    private static final Question QUESTION = new Question("paid", Difficulty.HARD, "Reviews", "Who leads an inspection?",
            List.of("The moderator", "The customer", "The compiler", "The end user"), 0, "The moderator plans it.");
    @TempDir Path home;
    private ScreenPlayer player;
    private final AtomicReference<QuestionDialog.Result> result = new AtomicReference<>();
    private Wallet wallet;

    private static final class Wallet implements PaidAnswer {
        long paws;
        int payments, answer = 1;
        boolean broken;
        Wallet(long paws) { this.paws = paws; }
        @Override public int price() { return 10; }
        @Override public long paws() { return paws; }
        @Override public boolean pay() throws IOException {
            if (broken) throw new IOException("disk");
            if (paws < 10) return false;
            paws -= 10;
            payments++;
            return true;
        }
        @Override public int choose() { return answer; }
    }

    @BeforeEach
    void openTheGame() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        player = new ScreenPlayer(home);
    }

    @AfterEach
    void closeTheGame() throws Exception {
        if (player == null) return;
        ScreenPlayer.get(() -> { Accessibility.reset(); return null; });
        player.close();
    }

    @ParameterizedTest
    @CsvSource({"false, LET AI ANSWER · 10, You have 23 paws., You paid 10 paws.",
            "true, שהמחשב יענה · 10, יש לכם 23 נקודות., שילמתם 10 נקודות."})
    void theComputerAnswersOnceAndThePlayerReadsTheResult(boolean hebrew, String button, String before, String after) throws Exception {
        ScreenPlayer.get(() -> { Messages.apply(hebrew); return null; });
        ask(23);
        player.awaitText(before);
        ScreenPlayer.get(() -> {
            var buy = buy();
            assertEquals(button, buy.getText());
            buy.doClick(0);
            buy.doClick(0);
            assertEquals(0, wallet.payments, "nothing is paid before the answer");
            assertTrue(options().stream().noneMatch(Component::isEnabled));
            return null;
        });
        player.awaitText(after);
        Thread.sleep(1_800);
        assertTrue(player.dialogOpen(), "the player closes the result, not the clock");
        assertEquals(1, wallet.payments);
        assertEquals(13, wallet.paws);
        assertFalse(ScreenPlayer.get(() -> buy().isShowing()));
        player.press(ScreenPlayer.get(() -> Messages.get("APPLY MOVEMENT & CONTINUE  →")));
        player.await("the result", () -> result.get() != null);
        assertEquals(new QuestionDialog.Result(1, false), result.get());
    }

    @ParameterizedTest
    @CsvSource({"9, You need 1 more paw.", "4, You need 6 more paws.", "-1, 'To use paws, choose a player name in Game Setup.'"})
    void withoutEnoughPawsTheButtonSaysWhy(long paws, String why) throws Exception {
        ask(paws);
        player.awaitText(why);
        assertFalse(ScreenPlayer.get(() -> buy().isEnabled()));
        answerMyself();
        assertEquals(0, wallet.payments);
    }

    @Test
    void whenThePaymentFailsThePlayerCanStillAnswer() throws Exception {
        ask(23);
        wallet.broken = true;
        player.awaitText("You have 23 paws.");
        ScreenPlayer.get(() -> { buy().doClick(0); return null; });
        player.awaitText("No paws were taken.");
        assertEquals(23, wallet.paws);
        answerMyself();
    }

    @Test
    void aWindowThatClosesWhileTheComputerThinksCostsNothing() throws Exception {
        ask(23);
        player.awaitText("You have 23 paws.");
        ScreenPlayer.get(() -> { buy().doClick(0); GameDialog.top(player.frame).dispose(); return null; });
        Thread.sleep(1_200);
        assertEquals(23, wallet.paws);
        assertEquals(-1, result.get().selected());
    }

    @ParameterizedTest @ValueSource(ints = {100, 125, 150, 175})
    void bothButtonsShowAllTheirWords(int size) throws Exception {
        ScreenPlayer.get(() -> { Accessibility.set(Accessibility.Size.TEXT_SIZE, size); return null; });
        ask(23);
        player.awaitText("You have 23 paws.");
        for (var button : player.shown(UiKit.GlowButton.class)) {
            if (!button.getText().startsWith("LET AI") && !button.getText().equals("CHECK ANSWER")) continue;
            int icon = button.getIcon() == null ? 0 : button.getIcon().getIconWidth() + button.getIconTextGap();
            int room = button.getWidth() - button.getInsets().left - button.getInsets().right;
            assertTrue(room >= button.getFontMetrics(button.getFont()).stringWidth(button.getText()) + icon, button.getText());
        }
    }

    private void ask(long paws) throws Exception {
        wallet = new Wallet(paws);
        ScreenPlayer.begin(() -> result.set(QuestionDialog.askPaid(player.frame, QUESTION,
                new QuestionDialog.Absence("Dana", new IdleWatch(60_000, 60_000), () -> true, level -> 0, false), wallet)));
        player.await("the question", () -> options().size() == 4);
    }

    private void answerMyself() throws Exception {
        ScreenPlayer.get(() -> { options().get(0).setSelected(true); return null; });
        player.press("CHECK ANSWER");
        player.press("APPLY MOVEMENT & CONTINUE  →");
        player.await("the result", () -> result.get() != null);
        assertEquals(new QuestionDialog.Result(0, true), result.get());
    }

    private JButton buy() {
        return ScreenPlayer.all(player.front(), JButton.class).stream().filter(b -> b.getText().endsWith("· 10")).findFirst().orElseThrow();
    }

    private List<JRadioButton> options() { return ScreenPlayer.all(player.front(), JRadioButton.class); }
}
