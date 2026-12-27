package view;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.*;

/** The playing cards of Jackaroo and the paws of the cheetah, drawn as pixel art like the heroes, for the 2 vs 2 mode. */
final class JackarooArt {
  static final int HEART = 0, SPADE = 1, CLUB = 2;
  private static final String[][] SUITS = {
    {".XX...XX.", "XXXX.XXXX", "XXXXXXXXX", "XXXXXXXXX", ".XXXXXXX.", "..XXXXX..", "...XXX...", "....X...."},
    {"....X....", "...XXX...", "..XXXXX..", ".XXXXXXX.", "XXXXXXXXX", "XXXXXXXXX", "XX..X..XX", "...XXX..."},
    {"...XXX...", "...XXX...", ".X.XXX.X.", "XXXXXXXXX", "XXXXXXXXX", ".X..X..X.", "....X....", "...XXX..."}
  };
  private static final String[] PAW = {
    "...X...X...", "..XXX.XXX..", "..XXX.XXX..", "X..X...X..X", "XX..XXX..XX", "XX.XXXXX.XX", "..XXXXXXX..", "..XXXXXXX..",
    "..XXX.XXX.."
  };
  private static final Color INK = new Color(0x120A10);

  private JackarooArt() {}

  /** The paw of the cheetah in the colour of a player, or a faint one for an empty place when {@code color} is null. */
  static void paw(Graphics2D graphics, double cx, double cy, double size, Color color) {
    Graphics2D g = (Graphics2D) graphics.create();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
    int unit = Math.max(1, (int) Math.round(size / PAW[0].length()));
    int left = (int) Math.round(cx - PAW[0].length() * unit / 2.0), top = (int) Math.round(cy - PAW.length * unit / 2.0);
    if (color != null) print(g, left, top + unit, unit, Theme.blend(color, Color.BLACK, .55f));
    Color empty = Theme.blend(Theme.Tone.BACKGROUND.color(), Theme.Tone.BORDER.color(), .55f);
    print(g, left, top, unit, color == null ? empty : Theme.blend(color, Color.WHITE, .10f));
    g.dispose();
  }

  private static void print(Graphics2D g, int left, int top, int unit, Color color) {
    g.setColor(color);
    for (int row = 0; row < PAW.length; row++)
      for (int col = 0; col < PAW[row].length(); col++)
        if (PAW[row].charAt(col) == 'X') g.fillRect(left + col * unit, top + row * unit, unit, unit);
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

  /** The free place between the two teams while they are chosen: the cheetah of the scenery sits there, above "VS". */
  static final class Versus extends JComponent {
    Versus() {
      setMinimumSize(new Dimension(110, 200));
    }

    @Override
    public Dimension getPreferredSize() {
      int page = getParent() == null ? 0 : getParent().getWidth();
      return new Dimension(Math.max(130, Math.min(460, (int) (page * .31))), 300);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
      Graphics2D g = MenuStyle.smooth(graphics);
      String versus = TeamBoard.t("VS", "נגד");
      double size = Math.max(36, Math.min(74, getWidth() * .2));
      double width = GameTitle.font(size).getStringBounds(versus, g.getFontRenderContext()).getWidth();
      GameTitle.paint(g, versus, size, (getWidth() - width) / 2, getHeight() * .86);
      g.dispose();
    }
  }

  /** The two winners with the eight paws of their team, all of them home. */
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
      for (int i = 0; i < 8; i++) paw(g, x + (i - 3.5) * 32, 152, 24, colors.get(i / 4));
      g.dispose();
    }
  }

  /** The progress of a team as eight paws: every hero that reaches Home fills one in its own colour. */
  static final class PawBar extends JProgressBar {
    private static final int HEROES = 8;
    private List<Color> home = List.of();

    PawBar() {
      super(0, HEROES);
      setBorderPainted(false);
    }

    void setHome(List<Color> colors) {
      home = List.copyOf(colors);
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
      double step = (w - text - 42.0) / HEROES, size = Math.min(Math.min(22, h * 1.2), step - 2);
      for (int i = 0; i < HEROES; i++) {
        double x = 14 + step * (i + .5);
        paw(g, leftToRight ? x : w - x, h / 2.0, size, i < home.size() ? home.get(i) : null);
      }
      g.setColor(Theme.Tone.TEXT.color());
      g.drawString(getString(), leftToRight ? w - text - 14 : 14, (h + metrics.getAscent() - metrics.getDescent()) / 2);
      g.dispose();
    }
  }
}
