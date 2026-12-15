package model;

import controller.TutorialPlayback;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** Raghad Tarabeh / Iteration 3: order of the tutorial, its buttons, and no effect on a real game (bonus). */
class TutorialTest {
    private final TutorialScript script = new TutorialScript();
    private final TutorialPlayback playback = new TutorialPlayback(script);

    // UT-RT-79
    @Test
    void theNineChaptersComeInOrder() {
        assertEquals(9, script.chapters().size());
        assertEquals(0, script.chapterStart(0));
        for (int i = 1; i < 9; i++) assertTrue(script.chapterStart(i) > script.chapterStart(i - 1));
        var chapters = script.shots().stream().map(TutorialScript.Shot::chapter).toList();
        assertEquals(chapters.stream().sorted().toList(), chapters);
        assertEquals(IntStream.range(0, 9).boxed().toList(), chapters.stream().distinct().toList());
        assertEquals(script.duration(), script.shots().stream().mapToInt(TutorialScript.Shot::duration).sum());
    }

    // UT-RT-80
    @Test
    void everyStepHasAnEnglishAndAHebrewText() {
        for (var shot : script.shots()) {
            assertFalse(shot.caption().in(false).isBlank());
            assertTrue(shot.caption().in(true).matches("(?s).*[א-ת].*"), shot.caption().english());
        }
    }

    // UT-RT-81
    @Test
    void nextAndPreviousStopAtTheFirstAndLastChapter() {
        playback.chapter(4, 0);
        assertEquals(4, playback.frame().shot().chapter());
        playback.chapter(5, 0);
        assertEquals(5, playback.frame().shot().chapter());
        playback.chapter(4, 0);
        assertEquals(script.chapterStart(4), playback.position());
        playback.chapter(-1, 0);
        assertEquals(0, playback.position());
        playback.chapter(99, 0);
        assertEquals(script.chapterStart(8), playback.position());
    }

    // UT-RT-82
    @Test
    void pauseKeepsTheTimeAndPlayContinuesFromThere() {
        playback.play(0);
        playback.pause(seconds(2));
        playback.tick(seconds(60));
        assertFalse(playback.playing());
        assertEquals(2_000, playback.position());
        playback.play(seconds(60));
        playback.tick(seconds(61));
        assertEquals(3_000, playback.position());
    }

    // UT-RT-83
    @Test
    void theTutorialStopsAtTheEndAndCanBeWatchedAgain() {
        playback.play(0);
        playback.tick(seconds(10_000));
        assertEquals(script.duration(), playback.position());
        assertFalse(playback.playing());
        assertEquals(8, playback.frame().shot().chapter());
        playback.play(seconds(10_000));
        assertEquals(0, playback.position());
        assertTrue(playback.playing());
    }

    // UT-RT-84
    @Test
    void theTutorialHeroesAreCopiesSoNothingIsKept() {
        for (var shot : script.shots()) {
            var first = shot.project(false);
            var hero = Replay.piece(first, 0);
            int shown = hero.pathIndex();
            hero.place(shot.board(), 1);
            var second = shot.project(false);
            assertNotSame(first, second);
            assertEquals(shown, Replay.piece(second, 0).pathIndex());
            assertTrue(second.ranking().isEmpty(), "a tutorial scene is never a finished game, so it cannot be saved");
            assertNotEquals(GameSession.Phase.FINISHED, second.phase());
        }
    }

    private static long seconds(long value) { return TimeUnit.SECONDS.toNanos(value); }
}
