package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Reading aloud with a voice that only writes down what it would say, and once with the real voice of the computer. */
@Timeout(60)
class SpeechReaderTest {
    private static final List<String> ENGLISH = List.of("question", "first", "second"), HEBREW = List.of("שאלה", "אחת", "שתיים");

    /** Says a text by writing it down. A held voice speaks until it is stopped. */
    static final class FakeVoice implements SpeechReader.Engine {
        final List<String> said = new CopyOnWriteArrayList<>();
        final Set<String> languages;
        volatile boolean held, broken;
        volatile String heldAt;
        volatile int closed;

        FakeVoice(String... languages) { this.languages = Set.of(languages); }

        SpeechReader reader() {
            return new SpeechReader(this, (wav, stopped) -> {
                String text = new String(wav, StandardCharsets.UTF_8);
                said.add(text);
                while ((held || text.equals(heldAt)) && !stopped.getAsBoolean()) Thread.onSpinWait();
            });
        }

        @Override public Set<String> languages() { return languages; }

        @Override public SpeechReader.Voice start(List<String> texts, String language) {
            var left = new ArrayDeque<>(texts);
            return new SpeechReader.Voice() {
                @Override public byte[] next() throws IOException {
                    if (broken) throw new IOException("broken");
                    return left.isEmpty() ? null : left.remove().getBytes(StandardCharsets.UTF_8);
                }
                @Override public void close() { closed++; }
            };
        }
    }

    private static final class Log implements SpeechReader.Listener {
        final List<String> news = new CopyOnWriteArrayList<>();
        final CountDownLatch end = new CountDownLatch(1), begun = new CountDownLatch(1);
        @Override public void part(int index) { news.add("part " + index); begun.countDown(); }
        @Override public void englishInstead() { news.add("english"); }
        @Override public void failed() { news.add("failed"); }
        @Override public void finished() { news.add("finished"); end.countDown(); }
    }

    // SR-01
    @Test
    void everyPartIsReadInOrder() throws Exception {
        var voice = new FakeVoice("en", "he");
        var reader = voice.reader();
        var log = read(reader, null);
        assertTrue(log.end.await(10, TimeUnit.SECONDS));
        assertEquals(ENGLISH, voice.said);
        assertEquals(List.of("part 0", "part 1", "part 2", "finished"), log.news);
        assertFalse(speaking(reader));
        assertTrue(voice.closed > 0);
    }

    // SR-02
    @Test
    void hebrewIsReadWithAHebrewVoice() throws Exception {
        var voice = new FakeVoice("en", "he");
        var log = read(voice.reader(), HEBREW);
        assertTrue(log.end.await(10, TimeUnit.SECONDS));
        assertEquals(HEBREW, voice.said);
        assertFalse(log.news.contains("english"));
    }

    // SR-03
    @Test
    void withoutAHebrewVoiceTheEnglishTextIsReadAndThisIsTold() throws Exception {
        var voice = new FakeVoice("en");
        var log = read(voice.reader(), HEBREW);
        assertTrue(log.end.await(10, TimeUnit.SECONDS));
        assertEquals(ENGLISH, voice.said);
        assertEquals("english", log.news.get(0));
    }

    // SR-04
    @Test
    void aStopEndsTheReadingAtOnce() throws Exception {
        var voice = new FakeVoice("en");
        voice.held = true;
        var reader = voice.reader();
        var log = read(reader, null);
        assertTrue(log.begun.await(10, TimeUnit.SECONDS));
        SwingUtilities.invokeAndWait(reader::stop);
        assertFalse(speaking(reader));
        assertEquals(List.of("part 0", "finished"), log.news);
        Thread.sleep(150);
        SwingUtilities.invokeAndWait(() -> {});
        assertEquals(List.of("question"), voice.said, "nothing more is said");
        assertEquals(2, log.news.size(), "nothing more is told");
    }

    // SR-05
    @Test
    void aNewReadingReplacesTheOldOne() throws Exception {
        var voice = new FakeVoice("en");
        voice.held = true;
        var reader = voice.reader();
        var first = read(reader, null);
        assertTrue(first.begun.await(10, TimeUnit.SECONDS));
        voice.held = false;
        var second = read(reader, null);
        assertTrue(second.end.await(10, TimeUnit.SECONDS));
        assertEquals(1, first.news.stream().filter("finished"::equals).count());
        assertEquals("finished", second.news.get(second.news.size() - 1));
    }

    // SR-06
    @Test
    void aBrokenVoiceIsToldAndEnds() throws Exception {
        var voice = new FakeVoice("en");
        voice.broken = true;
        var log = read(voice.reader(), null);
        assertTrue(log.end.await(10, TimeUnit.SECONDS));
        assertEquals(List.of("failed", "finished"), log.news);
    }

    // SR-07
    @Test
    void aComputerWithoutAVoiceIsNoticed() throws Exception {
        assertFalse(new SpeechReader(null, (wav, stopped) -> {}).available());
        var silent = new FakeVoice().reader();
        assertTrue(silent.available(), "not known yet");
        var known = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> silent.prepare(known::countDown));
        assertTrue(known.await(10, TimeUnit.SECONDS));
        assertFalse(silent.available());
    }

    // SR-08
    @Test
    void theClearVoicesOfAMacAreChosen() {
        var voices = SystemSpeech.Mac.voices("""
                Albert              en_US    # Hello! My name is Albert.
                Bad News            en_US    # Hello! My name is Bad News.
                Carmit              he_IL    # שלום, שמי כרמית.
                Eddy (English (UK)) en_GB    # Hello! My name is Eddy.
                Samantha            en_US    # Hello! My name is Samantha.
                """);
        assertEquals("Samantha", voices.get("en"));
        assertEquals("Carmit", voices.get("he"));
        assertEquals("Bad News", SystemSpeech.Mac.voices("Bad News            en_US    # Hello!").get("en"));
        assertTrue(SystemSpeech.Mac.voices("nothing useful").isEmpty());
    }

    // SR-09
    @Test
    void theRealVoiceOfThisComputerMakesASoundForEveryText() throws Exception {
        var engine = SystemSpeech.engine();
        assumeTrue(engine != null, "No voice is known for this system");
        assumeTrue(engine.languages().contains("en"), "No English voice on this computer");
        try (var voice = engine.start(List.of("What is \"testing\"; $x `1 & 'y'?", "-o Answer A: yes"), "en")) {
            for (int i = 0; i < 2; i++) {
                byte[] wav = voice.next();
                assertEquals("RIFF", new String(wav, 0, 4, StandardCharsets.US_ASCII));
                var sound = javax.sound.sampled.AudioSystem.getAudioInputStream(new java.io.ByteArrayInputStream(wav));
                assertTrue(sound.getFrameLength() / sound.getFormat().getFrameRate() > .3, "longer than a click");
            }
            assertNull(voice.next());
        }
    }

    private static Log read(SpeechReader reader, List<String> hebrew) throws Exception {
        var log = new Log();
        SwingUtilities.invokeAndWait(() -> reader.read(ENGLISH, hebrew, log));
        return log;
    }

    private static boolean speaking(SpeechReader reader) throws Exception {
        return ScreenPlayer.get(reader::speaking);
    }
}
