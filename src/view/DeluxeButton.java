package view;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import javax.swing.*;

/**
 * The rounded gold or dark wooden button of the 2 vs 2 mode, with an optional second line.
 */
final class DeluxeButton extends JButton {
  private static final Color GOLD = new Color(0xF2C14E), LIGHT_GOLD = new Color(0xFFE9A8);
  private static final Color DARK_GOLD = new Color(0x9A6A1E), INK = new Color(0x2B1708), PAPER = new Color(0xFFF3CC);
  private final String detail;
  private final boolean gold;
  private final float size;

  DeluxeButton(String title, String detail, boolean gold, float size, Runnable action) {
    this.detail = detail;
    this.gold = gold;
    this.size = size;
    setFont(Theme.font(size, Font.BOLD));
    setOpaque(false);
    setContentAreaFilled(false);
    setBorderPainted(false);
    setFocusPainted(false);
    setRolloverEnabled(true);
    setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    Messages.bind(
        this,
        () -> {
          setText(Messages.get(title));
          if (detail != null) getAccessibleContext().setAccessibleDescription(Messages.get(detail));
        });
    addActionListener(event -> action.run());
  }

  private Font detailFont() {
    return Theme.font(Math.max(12, size * .66f), Font.PLAIN);
  }

  @Override
  public Dimension getPreferredSize() {
    FontMetrics title = getFontMetrics(getFont()), small = getFontMetrics(detailFont());
    int width = title.stringWidth(getText()), height = title.getHeight();
    if (detail != null) {
      width = Math.max(width, small.stringWidth(Messages.get(detail)));
      height += small.getHeight();
    }
    return new Dimension(width + 52, height + 24);
  }

  @Override
  public Dimension getMinimumSize() {
    return getPreferredSize();
  }

  @Override
  protected void paintComponent(Graphics graphics) {
    Graphics2D g = MenuStyle.smooth(graphics);
    int w = getWidth(), h = getHeight();
    boolean over = getModel().isRollover(), down = getModel().isPressed() && getModel().isArmed();
    double arc = Math.min(h, 44);
    layer(g, 0, arc, Theme.Tone.OUTLINE.color());
    layer(g, 2, arc, gold ? DARK_GOLD : over || hasFocus() ? GOLD : Theme.Tone.BORDER.color());
    if (gold) {
      layer(g, 3.5, arc, LIGHT_GOLD);
      Color top = over ? LIGHT_GOLD : new Color(0xFFD877), bottom = over ? GOLD : new Color(0xDFA436);
      g.setPaint(new GradientPaint(0, 6, down ? bottom : top, 0, h - 6, bottom));
    } else {
      Color wood = Theme.Tone.SECONDARY.color(), bottom = over ? wood : Theme.Tone.BUTTON.color();
      Color top = over ? Theme.blend(wood, GOLD, .14f) : wood;
      g.setPaint(new GradientPaint(0, 6, down ? bottom : top, 0, h - 6, bottom));
    }
    g.fill(shape(gold ? 6 : 4, arc));
    if (hasFocus()) {
      g.setColor(gold ? INK : PAPER);
      g.setStroke(new BasicStroke(1.5f));
      g.draw(shape(9, arc));
    }
    g.setColor(gold ? INK : PAPER);
    FontMetrics title = g.getFontMetrics(getFont()), small = g.getFontMetrics(detailFont());
    int text = title.getHeight() + (detail == null ? 0 : small.getHeight()), y = (h - text) / 2 + title.getAscent();
    g.setFont(getFont());
    g.drawString(getText(), (w - title.stringWidth(getText())) / 2, y);
    if (detail != null) {
      String line = Messages.get(detail);
      g.setFont(detailFont());
      g.drawString(line, (w - small.stringWidth(line)) / 2, y + title.getDescent() + small.getAscent());
    }
    g.dispose();
  }

  private RoundRectangle2D shape(double inset, double arc) {
    double corner = Math.max(4, arc - 2 * inset);
    return new RoundRectangle2D.Double(inset, inset, getWidth() - 2 * inset, getHeight() - 2 * inset, corner, corner);
  }

  private void layer(Graphics2D g, double inset, double arc, Color color) {
    g.setColor(color);
    g.fill(shape(inset, arc));
  }
}
