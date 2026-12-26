package view;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;

/**
 * The scenery of the 2 vs 2 mode: the savanna at sunset, and under the moon in Dark Mode. The wooden board and the landscape
 * are pictures beside this class. A page is painted once for its size and then copied, so the heroes can move on top of it.
 */
final class SunsetScene {
  /** A page that shows the cheetah on its rock says with this property how far from the left it sits, from 0 to 1. */
  static final String CHEETAH = "SunsetScene.cheetah";

  /** Page pixels in one pixel of the landscape, and the size at which the landscape was drawn. */
  private static final int PIXEL = 3;
  private static final double WIDE = 2250, HIGH = 840;
  /** How far the landscape moves down at most, so that the sun starts below the heading of the page. */
  private static final double HEADING = 126, SUN_TOP = 115;
  /** Pixels of the board picture in one of its units. */
  private static final double BOARD_DETAIL = 1.5;

  private static final Map<String, BufferedImage> PICTURES = new HashMap<>();
  /** The last pages in screen pixels: the match, and a dialog above it. */
  private static final Map<List<Object>, BufferedImage> READY = new LinkedHashMap<>(8, .75f, true) {
    @Override
    protected boolean removeEldestEntry(Map.Entry<List<Object>, BufferedImage> eldest) {
      return size() > 3;
    }
  };

  private SunsetScene() {}

  /** The landscape behind one part of a window. {@code cheetah} is a place from 0 to 1, or null for the landscape alone. */
  static void paint(Graphics2D g, JComponent part, Double cheetah) {
    Rectangle page = page(part);
    copy(g, page, List.of("landscape", cheetah == null ? -1.0 : cheetah), scene -> {
      double down = Math.max(0, HEADING - SUN_TOP * page.height / HIGH);
      if (cheetah == null) landscape(scene, page, "sunset-savanna", .12, 900, down);      // beside the heading, not behind it
      else landscape(scene, page, "sunset-cheetah", cheetah, WIDE / 2, down);
      dusk(scene, page, .5);
    });
  }

  /** The page of the match: the landscape, the wooden board on its rock, and the cheetah that watches it. */
  static void paintMatch(Graphics2D g, JComponent part, BoardPanel board) {
    Rectangle page = page(part);
    Point corner = SwingUtilities.convertPoint(board, 0, 0, part);
    int left = corner.x - page.x, top = corner.y - page.y;
    copy(g, page, List.of("match", left, top, board.getWidth(), board.getHeight()), scene -> {
      SunsetBoard place = SunsetBoard.fit(board.getWidth(), board.getHeight());
      landscape(scene, page, "sunset-savanna", (left + place.cheetahMiddle()) / page.width, 900, top + place.y() - 6);
      Graphics2D d = (Graphics2D) scene.create();
      d.translate(left, top);
      BufferedImage wood = board();
      Point2D from = place.picture(0, 0);
      double size = place.scale() / BOARD_DETAIL;
      d.translate(from.getX(), from.getY());
      d.drawImage(reduced(wood, size * pixels(scene)), 0, 0, (int) Math.round(wood.getWidth() * size), (int) Math.round(wood.getHeight() * size), null);
      d.translate(-from.getX(), -from.getY());
      if (place.cheetah() > 0) cheetah(d, place);
      d.dispose();
      dusk(scene, page, .42);
    });
  }

  private static void cheetah(Graphics2D g, SunsetBoard place) {
    BufferedImage picture = picture("sunset-watcher");
    double size = place.cheetah() * place.scale() * PIXEL, foot = place.picture(0, SunsetBoard.CHEETAH_FOOT).getY();
    double width = picture.getWidth() * size, left = place.cheetahLeft();
    for (int i = 0; i < 6; i++) {
      double inset = width * (.10 + .03 * i);
      g.setColor(new Color(10, 4, 14, 26));
      g.fill(new Ellipse2D.Double(left + inset, foot - size * (6 - .4 * i), width - 1.6 * inset, size * (8.6 - i)));
    }
    int scale = (int) Math.ceil(size * pixels(g));
    g.drawImage(sharp(picture, 0, 0, picture.getWidth(), picture.getHeight(), scale), (int) Math.round(left),
        (int) Math.round(foot - picture.getHeight() * size), (int) Math.round(width), (int) Math.round(picture.getHeight() * size), null);
  }

  /** The window around this part, as seen from the part: every part of one window shows its piece of one picture. */
  private static Rectangle page(JComponent part) {
    Container root = SwingUtilities.getRootPane(part);
    if (root == null) return new Rectangle(0, 0, part.getWidth(), part.getHeight());
    Point corner = SwingUtilities.convertPoint(root, 0, 0, part);
    return new Rectangle(corner.x, corner.y, root.getWidth(), root.getHeight());
  }

  private interface Painter {
    void paint(Graphics2D g);
  }

  private static double pixels(Graphics2D g) {
    return Math.max(1, g.getTransform().getScaleX());
  }

  private static void copy(Graphics2D g, Rectangle page, List<Object> what, Painter painter) {
    if (page.width <= 0 || page.height <= 0) return;
    double scale = pixels(g);
    BufferedImage ready =
        READY.computeIfAbsent(
            List.of(what, page.width, page.height, scale, Theme.isDarkMode()),
            key -> {
              var image =
                  new BufferedImage(
                      (int) Math.ceil(page.width * scale), (int) Math.ceil(page.height * scale), BufferedImage.TYPE_INT_RGB);
              Graphics2D scene = MenuStyle.smooth(image.getGraphics());
              scene.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
              scene.scale(scale, scale);
              painter.paint(scene);
              scene.dispose();
              return image;
            });
    g.drawImage(ready, page.x, page.y, page.width, page.height, null);
  }

  /**
   * Covers the page with a landscape, so that its point {@code middle} is at {@code place} (0 to 1) of the width.
   * {@code down} moves it down with the board or below a heading; the sky above is then the first row of the picture.
   */
  private static void landscape(Graphics2D g, Rectangle page, String name, double place, double middle, double down) {
    double top = Math.max(0, down);
    double size = Math.max((page.height - top) / HIGH, page.width * Math.max(place / middle, (1 - place) / (WIDE - middle)));
    double x = place * page.width - middle * size, y = top + (page.height - top - HIGH * size) * .35;
    BufferedImage all = picture(name);
    double pixel = size * PIXEL;
    int first = Math.max(0, (int) (-x / pixel)), last = Math.min(all.getWidth(), (int) Math.ceil((page.width - x) / pixel) + 1);
    BufferedImage piece = sharp(all, first, 0, last - first, all.getHeight(), (int) Math.ceil(pixel * pixels(g)));
    if (y > 0) {
      g.setColor(new Color(all.getRGB(0, 0)));
      g.fillRect(0, 0, page.width, (int) Math.ceil(y) + 1);
    }
    var at = new java.awt.geom.AffineTransform(pixel * (last - first) / piece.getWidth(), 0, 0, pixel * all.getHeight() / piece.getHeight(), x + first * pixel, y);
    g.drawImage(piece, at, null);
  }

  /** Enlarges pixel art by whole pixels, so it stays sharp when it is then fitted to its place. */
  private static BufferedImage sharp(BufferedImage from, int x, int y, int w, int h, int scale) {
    int by = Math.max(1, Math.min(8, scale));
    var image = new BufferedImage(w * by, h * by, BufferedImage.TYPE_INT_ARGB_PRE);
    Graphics2D g = image.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
    g.drawImage(from, 0, 0, w * by, h * by, x, y, x + w, y + h, null);
    g.dispose();
    return image;
  }

  /** Halves a large picture first when it is shown at less than half its size, so thin lines do not break. */
  private static BufferedImage reduced(BufferedImage from, double size) {
    if (size >= .5) return from;
    var image = new BufferedImage(from.getWidth() / 2, from.getHeight() / 2, BufferedImage.TYPE_INT_ARGB_PRE);
    Graphics2D g = image.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.drawImage(from, 0, 0, image.getWidth(), image.getHeight(), null);
    g.dispose();
    return reduced(image, size * 2);
  }

  /** The corners and the top of the page fall into shadow. */
  private static void dusk(Graphics2D g, Rectangle page, double middle) {
    Color shade = new Color(Theme.isDarkMode() ? 0x02040F : 0x12040F);
    float reach = (float) (Math.hypot(page.width, page.height) * .59);
    g.setPaint(
        new RadialGradientPaint(
            new Point2D.Double(page.width * middle, page.height * .42),
            Math.max(1, reach),
            new float[] {0, .55f, 1},
            new Color[] {faint(shade, 0), faint(shade, 0), faint(shade, 205)}));
    g.fillRect(0, 0, page.width, page.height);
    g.setPaint(new GradientPaint(0, 0, faint(shade, 150), 0, 74, faint(shade, 0)));
    g.fillRect(0, 0, page.width, 74);
  }

  static Color faint(Color c, int alpha) {
    return new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha);
  }

  /** The dark glass card of the mode: a soft shadow and a thin edge that catches the light from above. */
  static void card(Graphics graphics, JComponent card, int arc) {
    Graphics2D g = MenuStyle.smooth(graphics);
    int w = card.getWidth(), h = card.getHeight() - 4;
    for (int i = 4; i > 0; i--) {
      g.setColor(new Color(0, 0, 0, 26));
      g.fill(new RoundRectangle2D.Double(1 - i * .3, i, w - 2 + i * .6, h, arc, arc));
    }
    g.setPaint(
        new GradientPaint(0, 0, faint(Theme.Tone.SURFACE.color(), 238), 0, h, faint(Theme.Tone.BACKGROUND.color(), 242)));
    g.fill(new RoundRectangle2D.Double(1, 1, w - 2, h - 1, arc, arc));
    g.setPaint(new GradientPaint(0, 0, Theme.Tone.PRIMARY_EDGE.color(), 0, h * .55f, Theme.Tone.BORDER.color()));
    g.setStroke(new BasicStroke(1.8f));
    g.draw(new RoundRectangle2D.Double(1, 1, w - 2.5, h - 1.5, arc, arc));
    g.dispose();
  }

  /** The board and its rock. The photo is stored without its transparent edge, which is a picture of its own. */
  private static BufferedImage board() {
    String name = "board" + suffix();
    BufferedImage ready = PICTURES.get(name);
    if (ready == null) PICTURES.put(name, ready = cutOut(read("sunset-board" + suffix() + ".jpg"), read("sunset-board-edge.png")));
    return ready;
  }

  private static BufferedImage cutOut(BufferedImage colors, BufferedImage edge) {
    int w = colors.getWidth(), h = colors.getHeight();
    var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    if (edge.getWidth() != w || edge.getHeight() != h) return image;
    int[] row = new int[w], cover = new int[w];
    for (int y = 0; y < h; y++) {
      colors.getRGB(0, y, w, 1, row, 0, w);
      edge.getRaster().getSamples(0, y, w, 1, 0, cover);
      for (int x = 0; x < w; x++) row[x] = cover[x] << 24 | row[x] & 0xFFFFFF;
      image.setRGB(0, y, w, 1, row, 0, w);
    }
    return image;
  }

  private static String suffix() {
    return Theme.isDarkMode() ? "-night" : "-day";
  }

  private static BufferedImage picture(String name) {
    return PICTURES.computeIfAbsent(name + suffix() + ".png", SunsetScene::read);
  }

  private static BufferedImage read(String file) {
    try (InputStream in = SunsetScene.class.getResourceAsStream(file)) {
      if (in != null) return ImageIO.read(in);
    } catch (IOException missing) {
      System.getLogger("SunsetScene").log(System.Logger.Level.WARNING, "No picture " + file, missing);
    }
    return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);   // the game can be played without its scenery
  }
}
