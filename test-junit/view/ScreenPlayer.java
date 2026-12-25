package view;

import static org.junit.jupiter.api.Assertions.fail;

import database.DatabaseManager;
import database.ProfileSync;
import java.awt.*;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;
import javax.swing.*;
import javax.swing.text.JTextComponent;
import model.HistoryRepository;

/**
 * Uses the real game window as a player does: waits for a screen, reads it and presses its buttons.
 * Everything is saved in a temporary profile, never in the profile of whoever runs the tests.
 */
final class ScreenPlayer implements AutoCloseable {
    private static final long PATIENCE = 20_000;
    final GameFrame frame;
    private final String realHome = System.getProperty("user.home");
    private final boolean hebrew = Messages.isHebrew(), dark = Theme.isDarkMode();
    private final boolean sound = FamilySettings.sound, music = FamilySettings.music, large = FamilySettings.large,
            reduced = FamilySettings.reduced, slow = FamilySettings.slow;

    ScreenPlayer(Path home) throws Exception {
        Preferences.userRoot();                                // Java keeps the first home it sees: not the temporary one
        System.setProperty("user.home", home.toString());
        DatabaseManager.start(home.resolve(".cheetah-ludo"));
        frame = get(() -> {
            Theme.install();
            Messages.apply(false);
            FamilySettings.sound = FamilySettings.music = false;
            FamilySettings.reduced = true;                    // heroes and dice arrive at once
            var window = new GameFrame();
            window.setSize(1280, 860);
            window.setVisible(true);
            window.showMainMenu();
            return window;
        });
    }

    @Override
    public void close() throws Exception {
        get(() -> {
            for (Window window : Window.getWindows()) if (window instanceof JDialog) window.dispose();
            frame.dispose();
            Messages.apply(hebrew);
            Theme.applyAppearance(dark);
            FamilySettings.sound = sound;
            FamilySettings.music = music;
            FamilySettings.large = large;
            FamilySettings.reduced = reduced;
            FamilySettings.slow = slow;
            return null;
        });
        var saved = new CountDownLatch(1);                    // the profile is deleted after this: finish writing first
        ProfileSync.submit(saved::countDown);
        saved.await(10, TimeUnit.SECONDS);
        System.setProperty("user.home", realHome);
    }

    HistoryRepository history() {
        return new HistoryRepository();
    }

    /** Runs this in the event thread and waits for its answer. It must not open a dialog. */
    static <T> T get(Callable<T> question) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) return question.call();
        var task = new FutureTask<>(question);
        SwingUtilities.invokeLater(task);
        return task.get();
    }

    /** Runs this in the event thread without waiting, because it may open a dialog that waits for the player. */
    static void begin(Runnable action) {
        SwingUtilities.invokeLater(action);
    }

    void await(String what, Callable<Boolean> happened) throws Exception {
        long end = System.currentTimeMillis() + PATIENCE;
        while (!get(happened)) {
            if (System.currentTimeMillis() > end) fail("Waited in vain for " + what + ". The screen shows " + get(this::texts));
            Thread.sleep(15);
        }
    }

    void awaitText(String part) throws Exception {
        await("\"" + part + "\"", () -> texts().stream().anyMatch(text -> text.contains(part)));
    }

    /** Presses a button of the uppermost window as soon as it is shown and enabled. */
    void press(String button) throws Exception {
        await("the button \"" + button + "\"", () -> button(button) != null);
        begin(() -> {
            var found = button(button);
            if (found != null) found.doClick(0);
        });
    }

    boolean offers(String button) throws Exception {
        return get(() -> button(button) != null);
    }

    private AbstractButton button(String text) {
        return all(front(), AbstractButton.class).stream()
                .filter(b -> b.isShowing() && b.isEnabled() && text.equals(b.getText())).findFirst().orElse(null);
    }

    /** What the player can use now: the uppermost dialog, or the game window when no dialog is open. */
    Container front() {
        JDialog own = null;
        for (Window window : Window.getWindows())
            if (window instanceof JDialog dialog && !(dialog instanceof GameDialog) && dialog.isShowing()) own = dialog;
        if (own != null) return own;
        var inside = GameDialog.top(frame);
        return inside != null ? inside.getRootPane() : frame.getContentPane();
    }

    boolean dialogOpen() throws Exception {
        return get(() -> front() != frame.getContentPane());
    }

    /** Every text of the uppermost window. */
    List<String> texts() {
        var found = new ArrayList<String>();
        for (Component part : all(front(), Component.class)) {
            if (!part.isShowing()) continue;
            if (part instanceof JLabel label && label.getText() != null) found.add(label.getText());
            if (part instanceof AbstractButton button && button.getText() != null) found.add(button.getText());
            if (part instanceof JTextComponent area) found.add(area.getText());
        }
        return found;
    }

    <T> List<T> shown(Class<T> type) throws Exception {
        return get(() -> all(front(), type).stream().filter(part -> ((Component) part).isShowing()).toList());
    }

    static <T> List<T> all(Container root, Class<T> type) {
        var found = new ArrayList<T>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) found.add(type.cast(child));
            if (child instanceof Container container) found.addAll(all(container, type));
        }
        return found;
    }
}
