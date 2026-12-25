package view;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.*;

/** The marbles and playing cards of Jackaroo, drawn as pixel art like the heroes, for the 2 vs 2 mode. */
final class JackarooArt {
  static final int HEART = 0, SPADE = 1, CLUB = 2;
  private static final String[][] SUITS = {
    {".XX...XX.", "XXXX.XXXX", "XXXXXXXXX", "XXXXXXXXX", ".XXXXXXX.", "..XXXXX..", "...XXX...", "....X...."},
    {"....X....", "...XXX...", "..XXXXX..", ".XXXXXXX.", "XXXXXXXXX", "XXXXXXXXX", "XX..X..XX", "...XXX..."},
    {"...XXX...", "...XXX...", ".X.XXX.X.", "XXXXXXXXX", "XXXXXXXXX", ".X..X..X.", "....X....", "...XXX..."}
  };
  /** O outline, D the colour, L light, W shine, S shade. */
  private static final String[] MARBLE = {
    "...OOOO...", ".OODDDDOO.", ".ODLLDDDO.", "ODLWLDDDSO", "ODLLDDDDSO",
    "ODDDDDDSSO", "ODDDDDDSSO", ".ODDDDSSO.", ".OOSSSSOO.", "...OOOO..."
  };
  private static final Color INK = new Color(0x120A10), HOLE = new Color(0x120805), HOLE_EDGE = new Color(0xC79A45);
  private static final Color GOLD = new Color(0xF0C661);

  private JackarooArt() {}

  /** One marble, or an empty hole when {@code color} is null. */
  static void marble(Graphics2D graphics, double cx, double cy, double size, Color color) {
    Graphics2D g = (Graphics2D) graphics.create();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
    int left = (int) Math.round(cx - size / 2), top = (int) Math.round(cy - size / 2);
    double unit = size / 10;
    for (int row = 0; row < 10; row++)
      for (int col = 0; col < 10; col++) {
        char part = MARBLE[row].charAt(col);
        if (part == '.') continue;
        g.setColor(color == null ? part == 'O' ? HOLE_EDGE : HOLE : shade(part, color));
        int x = (int) Math.round(col * unit), y = (int) Math.round(row * unit);
        g.fillRect(left + x, top + y, (int) Math.round((col + 1) * unit) - x, (int) Math.round((row + 1) * unit) - y);
      }
    g.dispose();
  }

  private static Color shade(char part, Color color) {
    return switch (part) {
      case 'O' -> INK;
      case 'L' -> Theme.blend(color, Color.WHITE, .42f);
      case 'W' -> Color.WHITE;
      case 'S' -> Theme.blend(color, Color.BLACK, .34f);
      default -> color;
    };
  }

  private static void suit(Graphics2D g, int suit, double cx, double cy, double size) {
    double unit = size / 9;
    Area shape = new Area();
    for (int row = 0; row < 8; row++)
      for (int col = 0; col < 9; col++)
        if (SUITS[suit][row].charAt(col) == 'X')
          shape.add(new Area(new Rectangle2D.Double(cx - size / 2 + col * unit, cy + (row - 4) * unit, unit, unit)));
    g.fill(shape);
  }

  /**
   * A card with a hero of the game around (cx, cy). It is drawn upright at twice the size and turned as one picture:
   * turned pixel by pixel, the hero would show gaps.
   */
  static void card(Graphics2D graphics, String value, int suit, int hero, Color outfit, double cx, double cy, double w, double turn) {
    int width = (int) Math.ceil(w * 2.4), height = (int) Math.ceil(w * 3.2);
    BufferedImage upright = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
    Graphics2D card = MenuStyle.smooth(upright.getGraphics());
    card.translate(width / 2.0, height / 2.0);
    front(card, value, suit, hero, outfit, w * 2);
    card.dispose();
    Graphics2D g = MenuStyle.smooth(graphics);
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    g.translate(cx, cy);
    g.rotate(turn);
    g.scale(.5, .5);
    g.translate(-width / 2.0, -height / 2.0);
    g.drawImage(upright, 0, 0, null);
    g.dispose();
  }

  private static void front(Graphics2D g, String value, int suit, int hero, Color outfit, double w) {
    double h = w * 1.4, arc = w * .14, edge = w * .03;
    g.setColor(new Color(0, 0, 0, 70));
    g.fill(new RoundRectangle2D.Double(-w / 2 + w * .03, -h / 2 + h * .045, w, h, arc, arc));
    g.setColor(INK);
    g.fill(new RoundRectangle2D.Double(-w / 2, -h / 2, w, h, arc, arc));
    g.setColor(new Color(0xFFFBF0));
    g.fill(new RoundRectangle2D.Double(-w / 2 + edge, -h / 2 + edge, w - 2 * edge, h - 2 * edge, arc - edge, arc - edge));
    g.setColor(Theme.blend(outfit, Color.WHITE, .80f));
    g.fill(new Rectangle2D.Double(-w * .3, -h / 2 + w * .12, w * .7, h - w * .24));
    boolean archer = hero == 2;   // the bow reaches further out than the other weapons
    BoardPanel.paintHero(g, hero, outfit, archer ? -w * .01 : w * .05, h * .03, w * (archer ? .66 : .74), false);
    g.setColor(suit == HEART ? new Color(0xC8203A) : new Color(0x1B2036));
    g.setFont(Theme.font(20, Font.BOLD).deriveFont((float) (w * .27)));   // fits the card, whatever the text size setting
    double left = -w * .41, base = -h / 2 + w * .31;
    g.drawString(value, (float) left, (float) base);
    suit(g, suit, left + Math.min(g.getFontMetrics().stringWidth(value), w * .2) / 2, base + w * .14, w * .16);
  }

  /** Three cards and a row of marbles, for the free side of the page where the teams are chosen. */
  static final class Decoration extends JComponent {
    @Override
    protected void paintComponent(Graphics graphics) {
      double w = Math.min(165, Math.min(getWidth() / 2.9, getHeight() / 2.6));
      if (w < 50) return;
      Graphics2D g = MenuStyle.smooth(graphics);
      double x = getWidth() / 2.0, y = getHeight() * .38;
      card(g, "J", SPADE, 0, Theme.player(model.PlayerColor.GREEN), x - w * .74, y + w * .13, w, -.22);
      card(g, "Q", HEART, 2, Theme.player(model.PlayerColor.RED), x, y, w, 0);
      card(g, "K", CLUB, 1, Theme.player(model.PlayerColor.BLUE), x + w * .74, y + w * .13, w, .22);
      model.PlayerColor[] colors = model.PlayerColor.values();
      for (int i = 0; i < 8; i++)
        marble(g, x + (i - 3.5) * w * .34, y + w * (i % 2 == 0 ? 1.28 : 1.39), w * .24, Theme.player(colors[i % 4]));
      g.dispose();
    }
  }

  /** What stands between the two teams while they are chosen: a card, "VS" and marbles. */
  static final class Versus extends JComponent {
    Versus() {
      setPreferredSize(new Dimension(150, 300));
      setMinimumSize(new Dimension(110, 200));
    }

    @Override
    protected void paintComponent(Graphics graphics) {
      Graphics2D g = MenuStyle.smooth(graphics);
      double x = getWidth() / 2.0, y = getHeight() / 2.0, w = getWidth() * .5;
      card(g, "J", SPADE, 0, Theme.player(model.PlayerColor.GREEN), x - w * .2, y - w * 1.35, w * .9, -.2);
      card(g, "K", HEART, 1, Theme.player(model.PlayerColor.RED), x + w * .2, y - w * 1.3, w * .9, .16);
      String versus = TeamBoard.t("VS", "נגד");
      double size = getWidth() * .32;
      double width = GameTitle.font(size).getStringBounds(versus, g.getFontRenderContext()).getWidth();
      GameTitle.paint(g, versus, size, x - width / 2, y + size * .5);
      model.PlayerColor[] colors = model.PlayerColor.values();
      for (int i = 0; i < 4; i++)
        marble(g, x + (i - 1.5) * w * .42, y + size * (i % 2 == 0 ? 1.15 : 1.35), w * .32, Theme.player(colors[i]));
      g.dispose();
    }
  }

  /** The two winners with the eight marbles of their team, all of them home. */
  static final class Winners extends JComponent {
    private final List<Color> colors;

    Winners(List<Color> colors) {
      this.colors = List.copyOf(colors);
      setPreferredSize(new Dimension(380, 170));
    }

    @Override
    protected void paintComponent(Graphics graphics) {
      Graphics2D g = MenuStyle.smooth(graphics);
      double x = getWidth() / 2.0;
      card(g, "K", HEART, 0, colors.get(0), x - 58, 66, 88, -.12);
      card(g, "K", SPADE, 1, colors.get(1), x + 58, 66, 88, .12);
      for (int i = 0; i < 8; i++) marble(g, x + (i - 3.5) * 32, 152, 26, colors.get(i / 4));
      g.dispose();
    }
  }

  /** The small gold plate beside the title of the mode. */
  static final class Mark extends JLabel {
    Mark() {
      super("", SwingConstants.CENTER);
      Messages.set(this, "LUDO X JACKAROO  ·  DELUXE");
      setFont(Theme.font(12, Font.BOLD));
      setForeground(new Color(0x3A1408));
      setBorder(BorderFactory.createEmptyBorder(4, 16, 4, 16));
    }

    @Override
    protected void paintComponent(Graphics graphics) {
      Graphics2D g = MenuStyle.smooth(graphics);
      int w = getWidth(), h = Math.min(getHeight(), getPreferredSize().height), y = (getHeight() - h) / 2;
      g.setColor(new Color(0x160A05));
      g.fillRoundRect(0, y, w, h, 10, 10);
      g.setColor(new Color(0xB07F2A));
      g.fillRoundRect(2, y + 2, w - 4, h - 4, 8, 8);
      g.setColor(new Color(0xFFE9A8));
      g.fillRoundRect(2, y + 2, w - 4, h - 7, 8, 8);
      g.setColor(GOLD);
      g.fillRoundRect(4, y + 5, w - 8, h - 10, 6, 6);
      g.dispose();
      super.paintComponent(graphics);
    }
  }

  /** The progress of a team as eight marble holes: every hero that reaches Home fills one in its own colour. */
  static final class MarbleBar extends JProgressBar {
    private static final int HOLES = 8;
    private List<Color> marbles = List.of();

    MarbleBar() {
      super(0, HOLES);
      setBorderPainted(false);
    }

    void setMarbles(List<Color> colors) {
      marbles = List.copyOf(colors);
      repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
      Graphics2D g = MenuStyle.smooth(graphics);
      int w = getWidth(), h = getHeight();
      g.setColor(Theme.Tone.BACKGROUND.color());
      g.fillRoundRect(0, 0, w, h, 10, 10);
      g.setColor(Theme.Tone.BORDER.color());
      g.drawRoundRect(0, 0, w - 1, h - 1, 10, 10);
      g.setFont(getFont());
      FontMetrics metrics = g.getFontMetrics();
      boolean leftToRight = getComponentOrientation().isLeftToRight();
      int text = metrics.stringWidth(getString());
      double step = (w - text - 42.0) / HOLES, size = Math.min(Math.min(20, h - 4), step - 1);
      for (int i = 0; i < HOLES; i++) {
        double x = 14 + step * (i + .5);
        marble(g, leftToRight ? x : w - x, h / 2.0, size, i < marbles.size() ? marbles.get(i) : null);
      }
      g.setColor(Theme.Tone.TEXT.color());
      g.drawString(getString(), leftToRight ? w - text - 14 : 14, (h + metrics.getAscent() - metrics.getDescent()) / 2);
      g.dispose();
    }
  }
}
