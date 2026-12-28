package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.awt.geom.*;
import javax.swing.*;

/** The soft look of the history page: round cards and buttons, and small pictures that are drawn by code. */
final class SoftUi {
    /** Client property of a drop-down list that is drawn as round as the buttons here (see {@link ChoiceBox}). */
    static final String ROUND = "SoftUi.round";
    static final Color GOLD = new Color(0xF3C552);
    private static final Color PIP = new Color(0x143F82);
    /** The pips of the six sides of a die, as places in a grid of three by three. */
    private static final int[][] PIPS = {{4}, {0, 8}, {0, 4, 8}, {0, 2, 6, 8}, {0, 2, 4, 6, 8}, {0, 2, 3, 5, 6, 8}};

    private SoftUi() {}

    /** Everything stands still when the player asked for less motion. */
    static boolean still() {
        return FamilySettings.reduced || Accessibility.on(Accessibility.Option.REDUCE_MOTION);
    }

    /** The player is in another program: nothing has to move behind it. */
    static boolean away() { return KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow() == null; }

    /** The window of this page is behind another program, or behind a dialog of the game. */
    static boolean resting(Component page) {
        Window window = SwingUtilities.getWindowAncestor(page);
        return window != null && !window.isActive();
    }

    static Color fade(Color color, double alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), (int) Math.round(color.getAlpha() * part(alpha)));
    }

    static double part(double value) { return Math.max(0, Math.min(1, value)); }

    /** Fast at first and slow at the end. */
    static double ease(double value) { return 1 - Math.pow(1 - part(value), 3); }

    static void fill(Graphics2D g, double x, double y, double w, double h, double arc, Color color) {
        g.setColor(color);
        g.fill(new RoundRectangle2D.Double(x, y, w, h, arc, arc));
    }

    static void edge(Graphics2D g, double x, double y, double w, double h, double arc, double thick, Color color) {
        g.setColor(color);
        g.setStroke(new BasicStroke((float) thick));
        g.draw(new RoundRectangle2D.Double(x + thick / 2, y + thick / 2, w - thick, h - thick, arc - thick, arc - thick));
    }

    /** A soft shadow under a shape; it needs {@link #SHADOW_SPACE} free pixels below and beside the shape. */
    static void shadow(Graphics2D g, double x, double y, double w, double h, double arc) {
        for (int i = SHADOW_SPACE - 1; i > 0; i--)
            fill(g, x - i, y - i + 2, w + 2 * i, h + 2 * i - 1, arc + 2 * i, fade(OUTLINE.color(), .09));
    }
    static final int SHADOW_SPACE = 4;

    /** A large card with round corners. */
    static final class Card extends JPanel {
        private static final int ARC = 38;
        Card(LayoutManager layout) { super(layout); setOpaque(false); }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = MenuStyle.smooth(graphics);
            double s = SHADOW_SPACE, w = getWidth() - 2 * s, h = getHeight() - 2 * s;
            shadow(g, s, s, w, h, ARC);
            fill(g, s, s, w, h, ARC, SURFACE.color());
            edge(g, s, s, w, h, ARC, 2, BORDER.color());
            g.dispose();
        }
    }

    /** Text on a dark panel with round corners. */
    static final class TextPanel extends JPanel {
        TextPanel(JTextArea text) {
            super(new BorderLayout());
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 8));
            text.setOpaque(false);
            add(MenuStyle.scroll(text));
        }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = MenuStyle.smooth(graphics);
            fill(g, 0, 0, getWidth(), getHeight(), 28, BACKGROUND.color());
            edge(g, 0, 0, getWidth(), getHeight(), 28, 1.4, BORDER.color());
            g.dispose();
        }
    }

    /** A button with round ends that lights up slowly under the mouse. */
    static final class Pill extends JButton {
        private final boolean primary;
        private double light;
        private final Timer lighting = new Timer(16, event -> light());

        Pill(String text, boolean primary) {
            this.primary = primary;
            setFont(Theme.font(13, Font.BOLD));
            Theme.foreground(this, primary ? ON_PRIMARY : ON_BUTTON);
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setBorder(BorderFactory.createEmptyBorder(8, 22, 8, 22));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(112, 46));
            Messages.set(this, text);
            addChangeListener(event -> { if (light != goal()) lighting.start(); });
            addHierarchyListener(event -> { if (!isShowing()) { lighting.stop(); light = 0; } });
        }

        private double goal() { return isEnabled() && getModel().isRollover() ? 1 : 0; }

        private void light() {
            light = still() || Math.abs(goal() - light) < .03 ? goal() : light + (goal() - light) * .25;
            if (light == goal()) lighting.stop();
            repaint();
        }

        /** The fixed size is a minimum: a longer label widens the button instead of being cut. */
        @Override public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            FontMetrics text = getFontMetrics(getFont());
            Insets in = getInsets();
            return new Dimension(Math.max(size.width, text.stringWidth(getText()) + in.left + in.right + 4),
                    Math.max(size.height, text.getHeight() + in.top + in.bottom));
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = MenuStyle.smooth(graphics);
            double s = SHADOW_SPACE, w = getWidth() - 2 * s, h = getHeight() - 2 * s;
            Color base = (primary ? PRIMARY : BUTTON).color();
            Color bright = Theme.blend(base, primary ? Color.WHITE : BUTTON_EDGE.color(), .4f);
            Color fill = Theme.blend(base, bright, (float) light);
            if (getModel().isPressed() && getModel().isArmed()) fill = fill.darker();
            shadow(g, s, s, w, h, h);
            fill(g, s, s, w, h, h, fill);
            edge(g, s, s, w, h, h, 1.6, (primary ? PRIMARY_EDGE : BUTTON_EDGE).color());
            if (hasFocus()) edge(g, s + 4, s + 4, w - 8, h - 8, h - 8, 1.2, getForeground());
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    /** A Ludo pawn that stands on {@code foot}. */
    static void pawn(Graphics2D g, double x, double foot, double size, Color color) {
        var body = new Path2D.Double();
        body.moveTo(x - .34 * size, foot);
        body.curveTo(x - .34 * size, foot - .2 * size, x - .12 * size, foot - .3 * size, x - .1 * size, foot - .62 * size);
        body.lineTo(x + .1 * size, foot - .62 * size);
        body.curveTo(x + .12 * size, foot - .3 * size, x + .34 * size, foot - .2 * size, x + .34 * size, foot);
        body.closePath();
        var shape = new Area(body);
        shape.add(new Area(new Ellipse2D.Double(x - .21 * size, foot - size, .42 * size, .42 * size)));
        shape.add(new Area(new RoundRectangle2D.Double(x - .38 * size, foot - .12 * size, .76 * size, .15 * size, .1 * size, .1 * size)));
        outlined(g, shape, 3.2f, color);
        g.setColor(new Color(255, 255, 255, 120));
        g.fill(new Ellipse2D.Double(x - .13 * size, foot - .93 * size, .14 * size, .14 * size));
    }

    static void die(Graphics2D g, double x, double y, double size, double angle, int number) {
        Graphics2D d = (Graphics2D) g.create();
        d.rotate(angle, x, y);
        outlined(d, new RoundRectangle2D.Double(x - size / 2, y - size / 2, size, size, size * .36, size * .36), 3.2f, Color.WHITE);
        d.setColor(PIP);
        for (int place : PIPS[number - 1])
            d.fill(new Ellipse2D.Double(x + (place % 3 - 1) * size * .27 - size * .09, y + (place / 3 - 1) * size * .27 - size * .09,
                    size * .18, size * .18));
        d.dispose();
    }

    static void crown(Graphics2D g, double x, double y, double size, Color color) {
        var crown = new Path2D.Double();
        crown.moveTo(x - .5 * size, y + .35 * size);
        crown.lineTo(x - .55 * size, y - .3 * size);
        crown.lineTo(x - .22 * size, y);
        crown.lineTo(x, y - .45 * size);
        crown.lineTo(x + .22 * size, y);
        crown.lineTo(x + .55 * size, y - .3 * size);
        crown.lineTo(x + .5 * size, y + .35 * size);
        crown.closePath();
        outlined(g, crown, 2.4f, color);
    }

    private static void outlined(Graphics2D g, Shape shape, float thick, Color color) {
        g.setColor(OUTLINE.color());
        g.setStroke(new BasicStroke(thick, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(shape);
        g.setColor(color);
        g.fill(shape);
    }

    /** The crown on the row or the name of a winner. On a gold background it is white. */
    static Icon crownIcon(int size, java.util.function.BooleanSupplier highlighted) {
        return new Icon() {
            @Override public int getIconWidth() { return size + 4; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
                Graphics2D g = MenuStyle.smooth(graphics);
                crown(g, x + getIconWidth() / 2.0, y + size / 2.0, size,
                        highlighted.getAsBoolean() && Theme.isDarkMode() ? Color.WHITE : GOLD);
                g.dispose();
            }
        };
    }
}
