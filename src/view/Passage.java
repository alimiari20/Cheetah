package view;

import java.awt.*;
import java.awt.image.BufferedImage;
import javax.swing.*;

/**
 * From one screen of the 2 vs 2 mode to the next without a cut: the picture of the old screen lies over the new one and
 * fades away. What is the same on both does not seem to move. It takes no clicks and no keys, and with reduced motion
 * there is no fading at all.
 */
final class Passage extends JComponent {
  static final int FADE = 340, LONGEST = 2500;
  private static final String CURRENT = "view.Passage";
  private final JFrame frame;
  private final BufferedImage before;
  private final long made = System.nanoTime();
  private long start;
  private final Timer motion = new Timer(25, event -> advance());

  private Passage(JFrame frame, BufferedImage before) {
    this.frame = frame;
    this.before = before;
  }

  /** Keeps the screen of now in sight until {@link #letGo}. */
  static void hold(Window window) {
    if (!(window instanceof JFrame frame) || !frame.isShowing() || PlayerMenuPage.still()) return;
    end(frame);
    JLayeredPane pane = frame.getLayeredPane();
    double scale = Math.max(1, frame.getGraphicsConfiguration().getDefaultTransform().getScaleX());
    var picture = new BufferedImage(Math.max(1, (int) Math.ceil(pane.getWidth() * scale)),
        Math.max(1, (int) Math.ceil(pane.getHeight() * scale)), BufferedImage.TYPE_INT_RGB);
    Graphics2D g = picture.createGraphics();
    g.scale(scale, scale);
    pane.paint(g);
    g.dispose();
    Passage passage = new Passage(frame, picture);
    passage.setBounds(0, 0, pane.getWidth(), pane.getHeight());
    pane.add(passage, Integer.valueOf(JLayeredPane.DRAG_LAYER));
    frame.getRootPane().putClientProperty(CURRENT, passage);
    passage.motion.start();
  }

  /** The next screen is there: the old one fades away. */
  static void letGo(Window window) {
    if (window instanceof JFrame frame && frame.getRootPane().getClientProperty(CURRENT) instanceof Passage passage
        && passage.start == 0) passage.start = System.nanoTime();
  }

  private static void end(JFrame frame) {
    if (frame.getRootPane().getClientProperty(CURRENT) instanceof Passage passage) passage.close();
  }

  private void close() {
    motion.stop();
    frame.getRootPane().putClientProperty(CURRENT, null);
    frame.getLayeredPane().remove(this);
    frame.getLayeredPane().repaint();
  }

  private void advance() {
    long now = System.nanoTime();
    if (start == 0 && now - made > LONGEST * 1_000_000L) start = now;    // the next screen never came
    if (PlayerMenuPage.still() || left() <= 0 || getParent().getWidth() != getWidth() || getParent().getHeight() != getHeight()) close();
    else if (start != 0) repaint();
  }

  private float left() {
    return start == 0 ? 1 : Math.max(0, 1 - (System.nanoTime() - start) / (FADE * 1_000_000f));
  }

  @Override public boolean contains(int x, int y) { return false; }

  @Override protected void paintComponent(Graphics graphics) {
    Graphics2D g = (Graphics2D) graphics.create();
    g.setComposite(AlphaComposite.SrcOver.derive(left()));
    g.drawImage(before, 0, 0, getWidth(), getHeight(), null);
    g.dispose();
  }
}
