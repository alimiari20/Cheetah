package view;

import java.io.Closeable;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import javax.swing.SwingUtilities;

/**
 * Reads texts aloud, one part after the other. The voice comes from an {@link Engine}, one for each kind of computer
 * (Strategy pattern). Its methods belong to the event thread; the voice is made and played beside it.
 */
final class SpeechReader {
    static final String ENGLISH = "en", HEBREW = "he";

    /** The voices of one kind of computer. */
    interface Engine {
        /** The languages this computer can speak, such as "en"; empty without any voice. */
        Set<String> languages() throws IOException;
        Voice start(List<String> texts, String language) throws IOException;
    }

    /** The spoken texts, each as a WAV file. Closing it also ends a {@link #next} that still waits. */
    interface Voice extends Closeable {
        /** The next text, or null after the last one. */
        byte[] next() throws IOException;
    }

    /** Plays one WAV file and returns at its end, or as soon as {@code stopped} is true. */
    interface Output {
        void play(byte[] wav, BooleanSupplier stopped) throws IOException;
    }

    /** Called in the event thread. */
    interface Listener {
        void part(int index);
        /** Hebrew was wanted, but this computer has no Hebrew voice: the English text is read. */
        void englishInstead();
        void failed();
        /** Always the last call: the end was reached, or the reading was stopped. */
        void finished();
    }

    private static SpeechReader shared = new SpeechReader(SystemSpeech.engine(), SystemSpeech::play);

    /** The reader of the game. */
    static SpeechReader shared() { return shared; }

    /** For tests: another reader. Returns the one before it. */
    static SpeechReader share(SpeechReader reader) {
        var before = shared;
        shared = reader;
        return before;
    }

    private final Engine engine;
    private final Output output;
    private volatile Set<String> languages;                              // null until the computer was asked
    private Job job;

    /** An {@code engine} of null is a computer that cannot speak. */
    SpeechReader(Engine engine, Output output) {
        this.engine = engine;
        this.output = output;
        if (engine == null) languages = Set.of();
    }

    /** False when this computer is known to have no voice. */
    boolean available() { return languages == null || !languages.isEmpty(); }

    boolean speaking() { return job != null; }

    /** Asks the computer for its voices, once, and calls {@code then} when the answer is known. */
    void prepare(Runnable then) {
        if (languages != null) {
            then.run();
            return;
        }
        run(() -> {
            languages();
            SwingUtilities.invokeLater(then);
        });
    }

    /** Reads these texts instead of the ones being read. {@code hebrew} is null for texts to be read in English. */
    void read(List<String> english, List<String> hebrew, Listener listener) {
        stop();
        job = new Job(List.copyOf(english), hebrew == null ? null : List.copyOf(hebrew), listener);
        run(job);
    }

    void stop() {
        if (job == null) return;
        var stopped = job;
        job = null;
        stopped.cancel();
        stopped.listener.finished();
    }

    private synchronized Set<String> languages() {
        if (languages == null) {
            try {
                languages = Set.copyOf(engine.languages());
            } catch (IOException | RuntimeException noVoice) {
                languages = Set.of();
            }
        }
        return languages;
    }

    private static void run(Runnable work) {
        var thread = new Thread(work, "question-reader");
        thread.setDaemon(true);
        thread.start();
    }

    private final class Job implements Runnable {
        private final List<String> english, hebrew;
        private final Listener listener;
        private Voice voice;
        private volatile boolean cancelled;

        Job(List<String> english, List<String> hebrew, Listener listener) {
            this.english = english;
            this.hebrew = hebrew;
            this.listener = listener;
        }

        @Override public void run() {
            try {
                boolean inHebrew = hebrew != null && languages().contains(HEBREW);
                if (hebrew != null && !inHebrew && languages().contains(ENGLISH)) tell(listener::englishInstead);
                if (!inHebrew && !languages().contains(ENGLISH)) throw new IOException("No voice for this language");
                var made = engine.start(inHebrew ? hebrew : english, inHebrew ? HEBREW : ENGLISH);
                synchronized (this) { voice = made; }
                if (cancelled) return;
                for (int i = 0; i < english.size() && !cancelled; i++) {
                    byte[] sound = made.next();
                    if (sound == null) throw new IOException("The voice ended too early");
                    int part = i;
                    tell(() -> listener.part(part));
                    output.play(sound, () -> cancelled);
                }
            } catch (IOException | RuntimeException failure) {
                tell(listener::failed);
            } finally {
                close();
                tell(() -> {
                    job = null;
                    listener.finished();
                });
            }
        }

        /** Nothing is told any more after a stop. */
        private void tell(Runnable news) {
            SwingUtilities.invokeLater(() -> { if (job == this) news.run(); });
        }

        void cancel() {
            cancelled = true;
            close();
        }

        private synchronized void close() {
            if (voice == null) return;
            try {
                voice.close();
            } catch (IOException ignored) {
                // the voice is not needed any more
            }
        }
    }
}
