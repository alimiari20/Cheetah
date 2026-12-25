package view;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The computed sounds of the game, checked as numbers: no loudspeaker is needed. */
class SoundEffectsTest {

    @ParameterizedTest
    @EnumSource(D13Soundscape.Cue.class)
    void everySoundIsHeardShortAndNeverDistorted(D13Soundscape.Cue cue) {
        byte[] sound = D13Soundscape.render(cue);
        double seconds = sound.length / 2.0 / D13Soundscape.RATE;
        assertTrue(seconds > .1 && seconds < 8, seconds + " seconds");
        int loudest = loudest(sound);
        assertTrue(loudest > 1_500, "too quiet: " + loudest);
        assertTrue(loudest < Short.MAX_VALUE, "cut off at the loudest point");
        assertArrayEquals(sound, D13Soundscape.render(cue), "the same event always sounds the same");
    }

    @Test
    void noTwoEventsSoundAlike() {
        Set<Integer> sounds = new HashSet<>();
        for (var cue : D13Soundscape.Cue.values()) sounds.add(Arrays.hashCode(D13Soundscape.render(cue)));
        assertEquals(D13Soundscape.Cue.values().length, sounds.size());
    }

    @Test
    void theBackgroundMusicIsQuieterThanTheEffectsAndLoopsWithoutAClick() {
        byte[] music = D13Soundscape.ambient();
        assertEquals(16, music.length / 2 / D13Soundscape.RATE, "seconds");
        assertTrue(loudest(music) > 300);
        assertTrue(loudest(music) < loudest(D13Soundscape.render(D13Soundscape.Cue.MOVE)));
        assertTrue(Math.abs(sample(music, music.length / 2 - 1) - sample(music, 0)) < 200, "the end meets the beginning");
    }

    private static int sample(byte[] sound, int at) { return (short) (sound[2 * at] & 0xff | sound[2 * at + 1] << 8); }

    private static int loudest(byte[] sound) {
        int loudest = 0;
        for (int i = 0; i < sound.length / 2; i++) loudest = Math.max(loudest, Math.abs(sample(sound, i)));
        return loudest;
    }
}
