package view;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.condition.OS;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Some tests need the game in front of the other programs, because the turn timer stands still behind them.
 * On Windows and Linux a new window comes to the front by itself. A Mac may keep another program there until a
 * person clicks the window, and nobody sits at the Mac of GitHub.
 */
public final class FrontWindow {
    private static final long PATIENCE = TimeUnit.SECONDS.toMillis(3);
    private static String refusal;

    private FrontWindow() {}

    /**
     * Brings this program to the front on a Mac. Where the Mac refuses, the test is skipped and says which program stays
     * in front. Elsewhere this does nothing, so a window without focus still fails the test. Not for the event thread.
     */
    public static void prepare() throws Exception {
        if (!OS.MAC.isCurrentOs()) return;
        if (refusal == null && !comesToTheFront())
            refusal = "This Mac does not give a new window the focus. In front stays: "
                    + systemEvents("get name of first process whose frontmost is true");
        assumeTrue(refusal == null, refusal);
    }

    private static boolean comesToTheFront() throws Exception {
        var window = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            window[0] = new JFrame("Cheetah Ludo tests");
            window[0].setSize(300, 200);
            window[0].setVisible(true);
        });
        try {
            for (int attempt = 0; attempt < 3; attempt++) {
                SwingUtilities.invokeAndWait(() -> {
                    if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_REQUEST_FOREGROUND))
                        Desktop.getDesktop().requestForeground(true);
                    window[0].toFront();
                    window[0].requestFocus();
                });
                if (becomesActive(window[0])) return true;
                systemEvents("set frontmost of (first process whose unix id is " + ProcessHandle.current().pid() + ") to true");
                if (becomesActive(window[0])) return true;
            }
            return false;
        } finally {
            SwingUtilities.invokeAndWait(window[0]::dispose);
        }
    }

    private static boolean becomesActive(JFrame window) throws InterruptedException {
        long end = System.currentTimeMillis() + PATIENCE;
        while (!window.isActive()) {
            if (System.currentTimeMillis() > end) return false;
            Thread.sleep(20);
        }
        return true;
    }

    /** Asks macOS itself. GitHub's Mac allows this; on any other Mac it would ask the person for a permission. */
    private static String systemEvents(String request) throws InterruptedException {
        if (System.getenv("CI") == null) return "unknown";
        try {
            var process = new ProcessBuilder("/usr/bin/osascript", "-e", "tell application \"System Events\" to " + request)
                    .redirectErrorStream(true).start();
            if (!process.waitFor(15, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return "unknown";
            }
            return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        } catch (IOException missing) {
            return "unknown";
        }
    }
}
