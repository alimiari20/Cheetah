package view;

import java.awt.AWTEvent;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;

/** Signs of life from the person at the computer: every key, click, wheel turn and mouse movement in the game. */
final class Activity {
    private Activity() {}

    /** Calls {@code onActivity} for every sign of life until the returned action runs. */
    static Runnable listen(Runnable onActivity) {
        AWTEventListener listener = event -> onActivity.run();
        Toolkit.getDefaultToolkit().addAWTEventListener(listener, AWTEvent.KEY_EVENT_MASK | AWTEvent.MOUSE_EVENT_MASK
                | AWTEvent.MOUSE_MOTION_EVENT_MASK | AWTEvent.MOUSE_WHEEL_EVENT_MASK);
        return () -> Toolkit.getDefaultToolkit().removeAWTEventListener(listener);
    }

    static long now() {
        return java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
    }
}
