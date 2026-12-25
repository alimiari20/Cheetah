package view;

import java.util.Random;
import java.util.concurrent.*;
import javax.sound.sampled.*;

/** Original synthesized effects and optional ambient music; no external assets or dependencies. */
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
    DANGER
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
  private volatile boolean unavailable;

  void setEnabled(boolean on) {
    enabled = on;
  }

  void cue(Cue cue) {
    if (closed || !enabled) return;
    if (unavailable) return;
    worker.execute(
        () -> {
          if (closed || !enabled) return;
          byte[] pcm = render(cue);
          try (SourceDataLine line = AudioSystem.getSourceDataLine(FORMAT)) {
            line.open(FORMAT, 4096);
            line.start();
            line.write(pcm, 0, pcm.length);
            line.drain();
          } catch (Exception ex) {
            unavailable = true;
          }
        });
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
    }
    return pcm(a);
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
