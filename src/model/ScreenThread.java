package model;

import java.util.ServiceLoader;
import java.util.function.Consumer;

/** What the model must know about the thread that draws the game. The view supplies it, so the model needs no Swing. */
public interface ScreenThread {
    /** True when the caller runs on the thread that draws the game, which must never wait for a file or the database. */
    boolean isCurrent();

    /** Starts work on another thread and returns when that work runs the given signal. The screen stays alive meanwhile. */
    void awaitSignal(Consumer<Runnable> work);

    static ScreenThread get() { return Installed.SCREEN; }

    /** Named in META-INF/services/model.ScreenThread. */
    final class Installed {
        private Installed() {}
        private static final ScreenThread SCREEN =
                ServiceLoader.load(ScreenThread.class, ScreenThread.class.getClassLoader()).findFirst().orElseThrow();
    }
}
