package model;

import java.util.Objects;

/**
 * Notices that the player who must act does nothing. Only counts: the caller reports the time that passed and every
 * sign of life, and shows the question. Holds no Swing and no clock, so it can be tested without waiting.
 */
public final class IdleWatch {
    public enum Signal { NONE, ASK, TAKE_OVER }

    /** One report never counts for more, so waking the computer from sleep is not a long silence. */
    static final long LONGEST_STEP = 1_000;

    private final long askAfter, takeOverAfter;
    private final AwayRules.WhenIdle rule;
    private long silent;
    private boolean asking;

    public IdleWatch(long askAfter, long takeOverAfter, AwayRules.WhenIdle rule) {
        this.askAfter = askAfter;
        this.takeOverAfter = takeOverAfter;
        this.rule = Objects.requireNonNull(rule);
    }

    /** A key, a click or a mouse movement. An open question stays open: moving the mouse to it is not an answer. */
    public void activity() {
        if (!asking) silent = 0;
    }

    /** The question was answered, or somebody else must act now: starts from the beginning. */
    public void reset() {
        silent = 0;
        asking = false;
    }

    public boolean asking() { return asking; }

    public Signal tick(long millis) {
        if (rule == AwayRules.WhenIdle.WAIT) return Signal.NONE;
        silent += Math.max(0, Math.min(millis, LONGEST_STEP));
        if (!asking) {
            if (silent < askAfter) return Signal.NONE;
            silent = 0;
            asking = true;
            return Signal.ASK;
        }
        return takesOver() && silent >= takeOverAfter ? Signal.TAKE_OVER : Signal.NONE;
    }

    /** True when an unanswered question ends with the computer playing. */
    public boolean takesOver() { return rule == AwayRules.WhenIdle.TAKE_OVER; }

    /** Whole seconds until the computer takes over; only meaningful while asking. */
    public int secondsLeft() { return (int) Math.ceil(Math.max(0, takeOverAfter - silent) / 1000.0); }
}
