package view;

import model.PlayerColor;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;

/**
 * One plain symbol per player, so the teams can be told apart without their colours:
 * Red ◆ diamond, Green ▲ triangle, Blue ● circle, Yellow ■ square.
 * (Not a star: the safe squares of the board already show a star.)
 * The symbols are drawn as shapes (not font letters), so they look the same on every computer and at every size.
 * Raghad Tarabeh, Iteration 3 (bonus).
 */
final class PlayerSymbols {
    private static final Color INK = new Color(14, 18, 40);

    private PlayerSymbols() {}

    /** The symbol as a text letter, for labels: ◆ ▲ ● ■. */
    static String letter(PlayerColor team) {
        return switch (team) {
            case RED -> "◆";
            case GREEN -> "▲";
            case BLUE -> "●";
            case YELLOW -> "■";
        };
    }

    /** Name of the symbol (English; Hebrew comes from Messages). */
    static String name(PlayerColor team) {
        return switch (team) {
            case RED -> "Diamond";
            case GREEN -> "Triangle";
            case BLUE -> "Circle";
            case YELLOW -> "Square";
        };
    }

    /** The symbol centred on (cx, cy), fitting in a box of {@code size}. */
    static Shape shape(PlayerColor team, double cx, double cy, double size) {
        double r = size / 2;
        return switch (team) {
            case RED -> diamond(cx, cy, r);
            case GREEN -> triangle(cx, cy, r);
            case BLUE -> new Ellipse2D.Double(cx - r * .86, cy - r * .86, r * 1.72, r * 1.72);
            case YELLOW -> new Rectangle2D.Double(cx - r * .78, cy - r * .78, r * 1.56, r * 1.56);
        };
    }

    private static Shape diamond(double cx, double cy, double r) {
        Path2D.Double diamond = new Path2D.Double();
        diamond.moveTo(cx, cy - r);
        diamond.lineTo(cx + r * .78, cy);
        diamond.lineTo(cx, cy + r);
        diamond.lineTo(cx - r * .78, cy);
        diamond.closePath();
        return diamond;
    }

    private static Shape triangle(double cx, double cy, double r) {
        Path2D.Double triangle = new Path2D.Double();
        triangle.moveTo(cx, cy - r * .95);
        triangle.lineTo(cx + r * .98, cy + r * .78);
        triangle.lineTo(cx - r * .98, cy + r * .78);
        triangle.closePath();
        return triangle;
    }

    /** The symbol in the team colour with a dark outline: clear on light and on dark ground. */
    static void paint(Graphics2D g, PlayerColor team, double cx, double cy, double size) {
        paint(g, team, cx, cy, size, Theme.player(team));
    }

    static void paint(Graphics2D g, PlayerColor team, double cx, double cy, double size, Color fill) {
        Graphics2D d = (Graphics2D) g.create();
        d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Shape symbol = shape(team, cx, cy, size);
        d.setColor(fill);
        d.fill(symbol);
        d.setColor(INK);
        d.setStroke(new BasicStroke((float) Math.max(1, size * .09), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        d.draw(symbol);
        d.dispose();
    }

    /**
     * A round white badge with the symbol, for a hero: it stays readable on any square and over any hero.
     * (cx, cy) is the centre of the badge.
     */
    static void badge(Graphics2D g, PlayerColor team, double cx, double cy, double size) {
        Graphics2D d = (Graphics2D) g.create();
        d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        double r = size / 2;
        d.setColor(new Color(0, 0, 0, 70));
        d.fill(new Ellipse2D.Double(cx - r + size * .05, cy - r + size * .08, size, size));
        d.setColor(Color.WHITE);
        d.fill(new Ellipse2D.Double(cx - r, cy - r, size, size));
        d.setColor(INK);
        d.setStroke(new BasicStroke((float) Math.max(1, size * .08)));
        d.draw(new Ellipse2D.Double(cx - r, cy - r, size, size));
        d.dispose();
        paint(g, team, cx, cy, size * .68);
    }

    /** The name of a team's pattern, for the panel and tests. */
    static String patternName(PlayerColor team) {
        return switch (team) {
            case RED -> "diagonal stripes";
            case GREEN -> "dots";
            case BLUE -> "horizontal stripes";
            case YELLOW -> "grid";
        };
    }

    /**
     * Fills {@code area} with the team's pattern (Red diagonal stripes, Green dots, Blue horizontal stripes,
     * Yellow grid), so a coloured area can be told apart without its colour. {@code s} is one board square.
     * The lines are dark on a light colour and white on a dark one.
     */
    static void pattern(Graphics2D d, PlayerColor team, Shape area, double s, Color under) {
        Graphics2D g = (Graphics2D) d.create();
        try {
            g.clip(area);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double light = (0.299 * under.getRed() + 0.587 * under.getGreen() + 0.114 * under.getBlue()) / 255;
            g.setColor(light > .55 ? new Color(14, 18, 40, 120) : new Color(255, 255, 255, 150));
            double gap = Math.max(5, s * .3), width = Math.max(1.2, s * .07);
            g.setStroke(new BasicStroke((float) width));
            Rectangle2D box = area.getBounds2D();
            double left = Math.floor(box.getMinX() / gap) * gap, top = Math.floor(box.getMinY() / gap) * gap;
            double right = box.getMaxX() + gap, bottom = box.getMaxY() + gap;
            switch (team) {
                case RED -> {
                    for (double x = left - box.getHeight(); x < right; x += gap)
                        g.draw(new java.awt.geom.Line2D.Double(x, bottom, x + (bottom - top), top));
                }
                case GREEN -> {
                    double dot = Math.max(2, s * .1);
                    for (double y = top; y < bottom; y += gap)
                        for (double x = left; x < right; x += gap)
                            g.fill(new Ellipse2D.Double(x + gap / 2 - dot / 2, y + gap / 2 - dot / 2, dot, dot));
                }
                case BLUE -> {
                    for (double y = top; y < bottom; y += gap)
                        g.draw(new java.awt.geom.Line2D.Double(left, y, right, y));
                }
                case YELLOW -> {
                    for (double y = top; y < bottom; y += gap)
                        g.draw(new java.awt.geom.Line2D.Double(left, y, right, y));
                    for (double x = left; x < right; x += gap)
                        g.draw(new java.awt.geom.Line2D.Double(x, top, x, bottom));
                }
            }
        } finally {
            g.dispose();
        }
    }
}
