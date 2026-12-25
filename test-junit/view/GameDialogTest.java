package view;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** Pages and prompts open inside the one game window, and nothing under them can be used until they close. */
class GameDialogTest {
    private GameFrame frame;
    private boolean hebrew;

    @BeforeEach
    void open() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        FrontWindow.prepare();
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            hebrew = Messages.isHebrew();
            Messages.apply(false);
            frame = new GameFrame();
            frame.setSize(1200, 800);
            frame.setVisible(true);
            frame.requestFocus();
        });
        for (int i = 0; i < 100 && !onEdt(() -> frame.isActive()); i++) Thread.sleep(20);
        assertTrue(onEdt(() -> frame.isActive()));
    }

    @AfterEach
    void close() throws Exception {
        if (frame != null) SwingUtilities.invokeAndWait(() -> {
            frame.dispose();
            Messages.apply(hebrew);
        });
    }

    @Test
    void whoStartsIsAPageOfTheGameWindowAndItsArrowGoesBack() throws Exception {
        var result = new AtomicReference<Integer>();
        whileOpen(() -> result.set(FirstPlayerDialog.chooseStarter(frame, List.of("A", "B"), new Random(1))), dialog -> {
            assertNoOtherWindow();
            assertSame(frame, SwingUtilities.getWindowAncestor(dialog.getRootPane()));
            assertEquals(frame.getLayeredPane().getSize(), dialog.getRootPane().getSize(), "a page fills the window");
            assertFalse(frame.isActive(), "the game below stands still");
            assertTrue(dialog.isActive());
            button(dialog, "← BACK").doClick(0);
        });
        assertEquals(-1, result.get());
        assertNull(GameDialog.top(frame));
        assertTrue(onEdt(() -> frame.isActive()));
    }

    @Test
    void theArrowAlsoGoesBackWhenTheStarterIsKnown() throws Exception {
        var result = new AtomicReference<Integer>();
        whileOpen(() -> result.set(FirstPlayerDialog.chooseStarter(frame, List.of("A", "B"), new Random(1))), dialog -> {
            for (int i = 0; i < 400 && !button(dialog, "START GAME  →").isEnabled(); i++) {
                key(dialog.getContentPane(), KeyEvent.VK_ENTER);
                pump(20);
            }
            assertTrue(button(dialog, "START GAME  →").isEnabled(), "Enter rolls the dice");
            button(dialog, "← BACK").doClick(0);
        });
        assertEquals(-1, result.get());
    }

    @Test
    void aQuestionCannotBeLeftWithTheXOfTheWindowOrTheKeyboard() throws Exception {
        var question = new model.Question("q", model.Difficulty.EASY, "General", "2 + 2?", List.of("4", "5", "6", "7"), 0, "Four.");
        var correct = new AtomicReference<Boolean>();
        whileOpen(() -> correct.set(QuestionDialog.ask(frame, question)), dialog -> {
            assertNoOtherWindow();
            assertTrue(all(dialog, JButton.class).stream().noneMatch(b -> b.getText().contains("BACK")), "no way back");
            frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING));
            key(dialog.getContentPane(), KeyEvent.VK_ESCAPE);
            assertTrue(dialog.isShowing());
            all(dialog, JRadioButton.class).get(0).doClick(0);
            button(dialog, "CHECK ANSWER").doClick(0);
            button(dialog, "APPLY MOVEMENT & CONTINUE  →").doClick(0);
        });
        assertTrue(correct.get());
    }

    @Test
    void theShortcutsOfTheGameDoNothingUnderAPrompt() throws Exception {
        int[] below = {0};
        SwingUtilities.invokeAndWait(() -> frame.getRootPane().registerKeyboardAction(e -> below[0]++,
                KeyStroke.getKeyStroke(KeyEvent.VK_F7, 0), JComponent.WHEN_IN_FOCUSED_WINDOW));
        whileOpen(() -> frame.showSurprise("Move forward 3 squares."), dialog -> {
            key(dialog.getContentPane(), KeyEvent.VK_F7);
            var outside = all(frame.getContentPane(), JButton.class).stream().filter(Component::isShowing).findFirst().orElseThrow();
            outside.requestFocusInWindow();                 // for example after a click beside the prompt
            pump(200);
            KeyboardFocusManager.getCurrentKeyboardFocusManager().dispatchEvent(new KeyEvent(outside, KeyEvent.KEY_PRESSED,
                    System.currentTimeMillis(), 0, KeyEvent.VK_F7, KeyEvent.CHAR_UNDEFINED));
            assertEquals(0, below[0]);
            pump(200);
            assertSame(dialog.getContentPane(), frame.getMostRecentFocusOwner(), "the prompt takes the keys back");
            button(dialog, "APPLY SURPRISE EFFECT  →").doClick(0);
        });
        SwingUtilities.invokeAndWait(() -> key(frame.getRootPane(), KeyEvent.VK_F7));
        assertEquals(1, below[0], "and work again after it");
    }

    @Test
    void enterPressesTheMainButton() throws Exception {
        var answer = new AtomicReference<Integer>();
        whileOpen(() -> answer.set(Dialogs.showConfirmDialog(frame, "Sure?", "Question bank", JOptionPane.YES_NO_OPTION)), dialog -> {
            key(dialog.getContentPane(), KeyEvent.VK_ENTER);
            release(dialog.getContentPane(), KeyEvent.VK_ENTER);
        });
        assertEquals(JOptionPane.YES_OPTION, answer.get());
    }

    @Test
    void enterInThePasswordFieldLogsIn() throws Exception {
        var entered = new AtomicReference<String>();
        var open = new AtomicReference<Boolean>();
        whileOpen(() -> open.set(AdminLoginDialog.showLogin(frame, "Admin Login", "Administrator password", "password", value -> {
            entered.set(new String(value));
            return true;
        }, 5, 5)), dialog -> {
            var field = all(dialog, JPasswordField.class).get(0);
            field.setText("secret");
            key(field, KeyEvent.VK_ENTER);
            release(field, KeyEvent.VK_ENTER);
            for (int i = 0; i < 100 && dialog.isShowing(); i++) pump(20);
        });
        assertEquals("secret", entered.get());
        assertTrue(open.get());
    }

    @Test
    void aPromptOverAPageReturnsToThePage() throws Exception {
        var answer = new AtomicReference<Integer>();
        whileOpen(() -> frame.showRules(), page -> {
            SwingUtilities.invokeLater(() -> {
                var prompt = GameDialog.top(frame);
                assertNotSame(page, prompt);
                assertFalse(page.isActive());
                button(prompt, "No").doClick(0);
            });
            answer.set(Dialogs.showConfirmDialog(page, "Sure?", "Question bank", JOptionPane.YES_NO_OPTION));
            assertSame(page, GameDialog.top(frame));
            page.goBack();
        });
        assertEquals(JOptionPane.NO_OPTION, answer.get());
    }

    @Test
    void thePauseScreenReturnsAfterThePlayersPage() throws Exception {
        SwingUtilities.invokeAndWait(() -> frame.setPaused(true));
        whileOpen(() -> frame.showRules(), page -> {
            assertFalse(frame.getGlassPane().isVisible(), "the page lies over the pause screen");
            page.goBack();
        });
        assertTrue(onEdt(() -> frame.getGlassPane().isVisible()));
        assertTrue(frame.isPaused());
    }

    @Test
    void aSmallerWindowKeepsThePromptInside() throws Exception {
        whileOpen(() -> frame.showSurprise("Move forward 3 squares."), dialog -> {
            frame.setSize(900, 680);
            pump(300);
            var area = SwingUtilities.convertRectangle(dialog.getRootPane().getParent(), dialog.getRootPane().getBounds(), frame.getLayeredPane());
            assertTrue(new Rectangle(frame.getLayeredPane().getSize()).contains(area), area.toString());
            dialog.dispose();
        });
    }

    @Test
    void aPromptThatClosesWithAnOpenListLeavesNothingBehind() throws Exception {
        int before = onEdt(() -> frame.getLayeredPane().getComponentCount());
        whileOpen(() -> frame.showSurprise("Move forward 3 squares."), dialog -> {
            all(dialog, JComboBox.class).get(0).showPopup();
            pump(100);
            dialog.dispose();
            assertNull(GameDialog.top(frame));
        });
        assertEquals(before, onEdt(() -> frame.getLayeredPane().getComponentCount()));
    }

    // ----

    private interface Check { void run(GameDialog dialog); }

    /** Opens it, runs the check inside it and waits until it has closed. */
    private void whileOpen(Runnable open, Check check) throws Exception {
        var failure = new AtomicReference<Throwable>();
        SwingUtilities.invokeAndWait(() -> {
            SwingUtilities.invokeLater(() -> {
                try {
                    check.run(GameDialog.top(frame));
                } catch (Throwable problem) {
                    failure.set(problem);
                }
                while (GameDialog.top(frame) != null) GameDialog.top(frame).dispose();
            });
            open.run();
        });
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    private void assertNoOtherWindow() {
        for (Window window : Window.getWindows())
            if (window != frame && window.isShowing()) assertTrue(window instanceof GameDialog d
                    && SwingUtilities.getWindowAncestor(d.getRootPane()) == frame, "another window: " + window);
    }

    private static void pump(int millis) {
        var loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        var timer = new Timer(millis, e -> loop.exit());
        timer.setRepeats(false);
        timer.start();
        loop.enter();
    }

    private static void key(Component target, int code) {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().redispatchEvent(target,
                new KeyEvent(target, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, code, KeyEvent.CHAR_UNDEFINED));
    }

    private static void release(Component target, int code) {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().redispatchEvent(target,
                new KeyEvent(target, KeyEvent.KEY_RELEASED, System.currentTimeMillis(), 0, code, KeyEvent.CHAR_UNDEFINED));
    }

    private static <T> T onEdt(java.util.function.Supplier<T> read) throws Exception {
        var value = new AtomicReference<T>();
        SwingUtilities.invokeAndWait(() -> value.set(read.get()));
        return value.get();
    }

    private static JButton button(Container root, String text) {
        return all(root, JButton.class).stream().filter(b -> text.equals(b.getText())).findFirst()
                .orElseThrow(() -> new AssertionError("Button missing: " + text));
    }

    private static <T extends Component> List<T> all(Component root, Class<T> type) {
        var found = new ArrayList<T>();
        if (type.isInstance(root)) found.add(type.cast(root));
        if (root instanceof Container parent) for (Component child : parent.getComponents()) found.addAll(all(child, type));
        return found;
    }
}
