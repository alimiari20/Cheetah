package view;

import java.util.Random;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import javax.sound.sampled.*;

/** Synthesized effects, two spoken lines (see spoken-lines.txt) and optional ambient music; no dependencies. */
final class D13Soundscape implements AutoCloseable {
  enum Cue {
    ROLL,
    MOVE,
    CAPTURE,
    HOME,
    SWAP,
    SKIP,
    WIN,
    CAUTION,
    DANGER,
    WELCOME,
    CHEETAH
  }

  static final int RATE = 22050;
  static final AudioFormat FORMAT = new AudioFormat(RATE, 16, 1, true, false);
  private final ExecutorService worker =
      Executors.newSingleThreadExecutor(
          r -> {
            Thread t = new Thread(r, "ludo-sound");
            t.setDaemon(true);
            return t;
          });
  private volatile boolean enabled = true, musicEnabled = false, closed = false;
  private volatile Clip music;
  private volatile int hushes;

  void setEnabled(boolean on) {
    enabled = on;
  }

  void cue(Cue cue) {
    play(() -> render(cue), () -> true);
  }

  /** The music of the story on the main menu. It ends with {@link #hush} or when {@code on} is false. */
  void story(BooleanSupplier on) {
    play(D13Soundscape::renderStory, on);
  }

  private void play(Supplier<byte[]> sound, BooleanSupplier on) {
    if (closed || !enabled) return;
    int asked = hushes;
    worker.execute(
        () -> {
          if (closed || !enabled || asked != hushes) return;
          byte[] pcm = sound.get();
          try (SourceDataLine line = AudioSystem.getSourceDataLine(FORMAT)) {
            line.open(FORMAT, 16384);
            line.start();
            for (int at = 0; at < pcm.length && asked == hushes && on.getAsBoolean(); at += 2048)
              line.write(pcm, at, Math.min(2048, pcm.length - at));
            if (asked == hushes && on.getAsBoolean()) line.drain();
            else line.flush();
          } catch (Exception | LinkageError silent) {
            // no sound now, for example no speaker yet; the next effect tries again
          }
        });
  }

  /** Ends the effects that were asked for until now, also the one that is being played. */
  void hush() {
    hushes++;
  }

  void setMusic(boolean on) {
    if (closed) return;
    musicEnabled = on;
    worker.execute(
        () -> {
          if (closed) return;
          if (!musicEnabled) {
            if (music != null) music.stop();
            return;
          }
          try {
            if (music == null) {
              Clip c = AudioSystem.getClip();
              byte[] pcm = ambient();
              c.open(FORMAT, pcm, 0, pcm.length);
              music = c;
            }
            if (musicEnabled && !closed) music.loop(Clip.LOOP_CONTINUOUSLY);
          } catch (Exception ignored) {
          }
        });
  }

  static byte[] render(Cue cue) {
    double duration =
        switch (cue) {
          case ROLL -> .70;
          case MOVE -> .21;
          case CAPTURE -> .35;
          case HOME -> .52;
          case SWAP -> .38;
          case SKIP -> .25;
          case WIN -> 1.7;
          case CAUTION -> .42;
          case DANGER -> .62;
          case WELCOME -> GREETING_AT + 1.9;
          case CHEETAH -> LINE_AT + 2.45;
        };
    double[] a = new double[(int) (RATE * duration)];
    switch (cue) {
      case ROLL -> {
        Random r = new Random(13);
        for (int i = 0; i < 9; i++) {
          double at = .025 + i * .068;
          for (int j = 0; j < RATE * .055; j++) {
            int k = (int) (at * RATE) + j;
            if (k < a.length) a[k] += (r.nextDouble() * 2 - 1) * .16 * Math.exp(-j / (RATE * .012));
          }
          tone(a, at, .045, 260 + i * 12, .08);
        }
      }
      case MOVE -> tone(a, 0, .19, 460, .19);
      case CAPTURE -> {
        tone(a, 0, .22, 150, .25);
        tone(a, .08, .24, 93, .17);
      }
      case HOME -> {
        tone(a, 0, .28, 523, .16);
        tone(a, .13, .34, 784, .15);
      }
      case SWAP -> {
        tone(a, 0, .23, 330, .16);
        tone(a, .09, .25, 660, .17);
      }
      case SKIP -> {
        tone(a, 0, .12, 330, .13);
        tone(a, .09, .14, 220, .13);
      }
      case WIN -> {
        double[] notes = {392, 523, 659, 784, 1047};
        for (int i = 0; i < notes.length; i++) tone(a, i * .18, .72, notes[i], .14);
        tone(a, .72, .88, 523, .10);
        tone(a, .72, .88, 659, .10);
      }
      case CAUTION -> {
        tone(a, 0, .18, 587, .15);
        tone(a, .19, .22, 587, .15);
      }
      case DANGER -> {
        for (int i = 0; i < 3; i++) tone(a, i * .18, i == 2 ? .26 : .16, i == 1 ? 698 : 932, .20);
      }
      case WELCOME -> {
        // a loudspeaker that was asleep swallows the first moment, so nothing important plays there
        double[] notes = {523, 659, 784, 1047};
        for (int i = 0; i < notes.length; i++) tone(a, .3 + i * .13, .5, notes[i], .24);
        for (double note : new double[] {523, 784, 1047}) tone(a, GREETING_AT + .1, 1.7, note, .025);
        recording(a, GREETING_AT, "welcome-to-ludo.wav");
      }
      case CHEETAH -> {
        growl(a, .05, 1.25, .5);
        recording(a, LINE_AT, "try-to-beat-me.wav");
      }
    }
    return pcm(a);
  }

  /** The music of the story (see CheetahStory): a calm day, a quiet night, a question, the chase and Home. */
  static byte[] renderStory() {
    double[] a = new double[(int) (RATE * CheetahStory.LENGTH / 1000.0)];
    double night = CheetahStory.start(1) / 1000.0, blame = CheetahStory.start(2) / 1000.0, chase = CheetahStory.start(3) / 1000.0, home = CheetahStory.start(4) / 1000.0;
    double[] day = {392, 523, 659, 784, 659, 523, 587, 698, 880, 698};
    for (int i = 0; i < day.length; i++) tone(a, .2 + i * .38, .8, day[i], .10);
    for (double note : new double[] {131, 196, 262}) tone(a, .2, 3.8, note, .05);

    double[] dark = {220, 262, 330, 262};
    for (int i = 0; i < dark.length; i++) tone(a, night + .3 + i * .6, 1.1, dark[i], .08);
    tone(a, night, 5, 110, .07);
    for (int i = 0; i < 6; i++) tone(a, night + CheetahStory.GRAB / 1000.0 + i * .09, .16, 784 + i * 110, .08);
    double wakes = night + CheetahStory.WAKE / 1000.0;
    for (double note : new double[] {466, 622, 932}) tone(a, wakes, .5, note, .11);
    growl(a, wakes + .25, 1.2, .25);

    double[] question = {294, 349, 440, 415, 294, 349, 440, 466};
    for (int i = 0; i < question.length; i++) tone(a, blame + .3 + i * .45, .65, question[i], .10);
    tone(a, blame + .3, 4.5, 147, .07);

    double[] run = {330, 392, 494, 392, 330, 392, 523, 392};
    growl(a, chase - .3, 1.1, .25);
    for (int i = 0; i < (home + 4.3 - chase) / .18; i++) {
      tone(a, chase + i * .18, .22, run[i % run.length] * (i / 16 % 2 == 0 ? 1 : 1.122), .10);
      if (i % 2 == 0) tone(a, chase + i * .18, .18, i % 8 < 4 ? 165 : 131, .13);
    }
    for (double note : new double[] {262, 392, 523, 659}) tone(a, home + 4.5, 1.8, note, .10);
    return pcm(a);
  }

  /** When the greeting is spoken, in seconds after its melody starts. */
  static final double GREETING_AT = 1.05;
  /** When the cheetah laughs, in seconds after it starts to growl; its words follow the laugh. */
  static final double LINE_AT = 1.35, WORDS_AT = LINE_AT + 1;

  /** A deep growl that swells and falls: a rough voice, a rattle about 26 times a second, and breath. */
  private static void growl(double[] a, double start, double length, double volume) {
    Random r = new Random(5);
    int off = (int) (start * RATE), n = (int) (length * RATE);
    double phase = 0, rattle = 0, breath = 0, wobble = 0;
    for (int i = 0; i < n && i + off < a.length; i++) {
      double at = i / (double) n;
      wobble += (r.nextDouble() * 2 - 1 - wobble) * .002;
      phase += (78 + 34 * Math.sin(Math.PI * at) + 260 * wobble) / RATE;
      rattle += (26 + 60 * wobble) / RATE;
      breath += (r.nextDouble() * 2 - 1 - breath) * .16;
      double voice = 0;
      for (int k = 1; k <= 9; k++) voice += Math.sin(2 * Math.PI * k * phase + k * k) / Math.pow(k, .7);
      double pulse = .35 + .65 * Math.pow(.5 + .5 * Math.sin(2 * Math.PI * rattle), 2);
      double swell = Math.min(1, at / .18) * Math.min(1, (1 - at) / .35);
      a[i + off] += volume * swell * pulse * Math.tanh(.7 * voice + 1.6 * breath);
    }
  }

  /** A recording that belongs to the game: 16 bit, mono, at RATE. Without it the rest of the effect still plays. */
  private static void recording(double[] a, double start, String name) {
    try (var file = D13Soundscape.class.getResourceAsStream(name);
        var in = AudioSystem.getAudioInputStream(new java.io.BufferedInputStream(file))) {
      byte[] pcm = in.readAllBytes();
      int off = (int) (start * RATE);
      for (int i = 0; i < pcm.length / 2 && i + off < a.length; i++)
        a[i + off] += (short) (pcm[2 * i] & 0xFF | pcm[2 * i + 1] << 8) / 32768.0;
    } catch (Exception missing) {
      // the growl and the words on the screen remain
    }
  }

  static byte[] ambient() {
    double[] a = new double[RATE * 16];
    double[][] chords = {
      {130.81, 164.81, 196}, {110, 130.81, 164.81}, {98, 123.47, 146.83}, {110, 138.59, 164.81}
    };
    for (int i = 0; i < 4; i++)
      for (int j = 0; j < 3; j++) tone(a, i * 4 + j * .18, 3.8 - j * .18, chords[i][j], .028);
    return pcm(a);
  }

  private static void tone(double[] a, double start, double length, double hz, double volume) {
    int off = (int) (start * RATE), n = (int) (length * RATE);
    for (int i = 0; i < n && i + off < a.length; i++) {
      double t = i / (double) RATE,
          env = Math.min(1, t / .012) * Math.pow(Math.max(0, 1 - t / length), 1.8);
      a[i + off] +=
          volume
              * env
              * (Math.sin(2 * Math.PI * hz * t) + .24 * Math.sin(2 * Math.PI * hz * 2.01 * t));
    }
  }

  private static byte[] pcm(double[] a) {
    byte[] bytes = new byte[a.length * 2];
    for (int i = 0; i < a.length; i++) {
      int s = (int) (Math.max(-1, Math.min(1, a[i])) * 32767);
      bytes[i * 2] = (byte) s;
      bytes[i * 2 + 1] = (byte) (s >> 8);
    }
    return bytes;
  }

  @Override
  public void close() {
    if (closed) return;
    closed = true;
    worker.execute(
        () -> {
          if (music != null) {
            music.stop();
            music.close();
          }
        });
    worker.shutdown();
  }
}
