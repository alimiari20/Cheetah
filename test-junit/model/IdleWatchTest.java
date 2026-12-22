package model;

import model.AwayRules.WhenIdle;
import model.IdleWatch.Signal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.*;

/** Player replacement bonus: when a silent player is asked, and when the computer takes over by itself. */
class IdleWatchTest {
    private static final int ASK = 15_000, TAKE_OVER = 10_000;

    @Test
    void asksExactlyOnceAfterTheAgreedSilence() {
        var watch = new IdleWatch(ASK, TAKE_OVER, WhenIdle.ASK);
        for (int second = 1; second < 15; second++) assertEquals(Signal.NONE, watch.tick(1000), "second " + second);
        assertFalse(watch.asking());
        assertEquals(Signal.ASK, watch.tick(1000));
        assertTrue(watch.asking());
        assertEquals(Signal.NONE, watch.tick(1000), "the question is already open");
    }

    @Test
    void aSignOfLifeStartsTheSilenceAgain() {
        var watch = new IdleWatch(ASK, TAKE_OVER, WhenIdle.ASK);
        silence(watch, 14);
        watch.activity();
        assertEquals(Signal.NONE, silence(watch, 14));
        assertEquals(Signal.ASK, watch.tick(1000));
    }

    @Test
    void takeOverCountsDownAndHappensOnlyAfterTheQuestion() {
        var watch = new IdleWatch(ASK, TAKE_OVER, WhenIdle.TAKE_OVER);
        assertEquals(Signal.ASK, silence(watch, 15));
        assertEquals(10, watch.secondsLeft());
        assertEquals(Signal.NONE, silence(watch, 9));
        assertEquals(1, watch.secondsLeft());
        assertEquals(Signal.TAKE_OVER, watch.tick(1000));
    }

    @Test
    void movingTheMouseDoesNotCloseAnOpenQuestionButAnAnswerDoes() {
        var watch = new IdleWatch(ASK, TAKE_OVER, WhenIdle.TAKE_OVER);
        silence(watch, 20);
        watch.activity();
        assertTrue(watch.asking());
        assertEquals(5, watch.secondsLeft());
        watch.reset();
        assertFalse(watch.asking());
        assertEquals(Signal.ASK, silence(watch, 15), "after WAIT the whole silence is needed again");
    }

    @Test
    void askNeverTakesOverAndWaitNeverAsks() {
        var ask = new IdleWatch(ASK, TAKE_OVER, WhenIdle.ASK);
        assertEquals(Signal.ASK, silence(ask, 15));
        for (int i = 0; i < 1000; i++) assertEquals(Signal.NONE, ask.tick(1000));
        var wait = new IdleWatch(ASK, TAKE_OVER, WhenIdle.WAIT);
        for (int i = 0; i < 1000; i++) assertEquals(Signal.NONE, wait.tick(1000));
        assertFalse(wait.asking());
    }

    @Test
    void aSleepingComputerIsNotASilentPlayerAndTimeNeverRunsBackwards() {
        var watch = new IdleWatch(ASK, TAKE_OVER, WhenIdle.TAKE_OVER);
        assertEquals(Signal.NONE, watch.tick(8 * 3_600_000L));
        assertEquals(Signal.NONE, watch.tick(-5_000));
        assertEquals(Signal.NONE, silence(watch, 13));
        assertEquals(Signal.ASK, watch.tick(1000));
    }

    @ParameterizedTest
    @EnumSource(AiLevel.class)
    void onlyAComputerCanReplaceAPlayer(AiLevel level) {
        if (level.automated()) assertEquals(level, new AwayRules(WhenIdle.ASK, level).substitute());
        else assertThrows(IllegalArgumentException.class, () -> new AwayRules(WhenIdle.ASK, level));
    }

    /** The last signal of so many silent seconds. */
    private static Signal silence(IdleWatch watch, int seconds) {
        Signal last = Signal.NONE;
        for (int i = 0; i < seconds; i++) last = watch.tick(1000);
        return last;
    }
}
