package view;

import java.awt.Toolkit;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import model.ScreenThread;

/** The drawing thread of Swing, for the parts of the model that must not block it. */
public final class SwingThread implements ScreenThread {
    @Override public boolean isCurrent() { return SwingUtilities.isEventDispatchThread(); }

    @Override public void awaitSignal(Consumer<Runnable> work) {
        var loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        work.accept(() -> SwingUtilities.invokeLater(loop::exit));
        loop.enter();
    }
}
