package view;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.util.Set;

/** Lightweight electric board effects in tile coordinates. */
final class ThunderVisuals {
    static final Color NAVY = new Color(19, 23, 59);
    static final Color BLUE = new Color(108, 217, 255);
    static final Color VIOLET = new Color(202, 146, 255);
    static final Set<String> SYMBOLS = Set.of("portal", "crossroad", "trap", "shield");

    private ThunderVisuals() {}

    static void crossroadHub(Graphics2D g, double x, double y, double size) {
        double radius = size * .24;
        g.setColor(NAVY);
        g.fill(new Ellipse2D.Double(x - radius, y - radius, 2 * radius, 2 * radius));
        g.setColor(VIOLET);
        g.setStroke(new BasicStroke((float)Math.max(1, size * .055)));
        g.draw(new Ellipse2D.Double(x - radius, y - radius, 2 * radius, 2 * radius));
        double core = radius * .36;
        g.setColor(BLUE);
        g.fill(new Ellipse2D.Double(x - core, y - core, 2 * core, 2 * core));
    }

    static void icon(Graphics2D graphics, String symbol, double x, double y, double size, double time) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.translate(x, y);
        g.scale(size, size);
        g.setStroke(new BasicStroke(.065f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(NAVY);
        g.fill(new Ellipse2D.Double(-.39, -.39, .78, .78));
        switch (symbol) {
            case "portal" -> {
                g.setColor(VIOLET);
                g.draw(new Arc2D.Double(-.35, -.35, .7, .7, time * 90, 285, Arc2D.OPEN));
                g.setColor(BLUE);
                g.draw(new Arc2D.Double(-.23, -.23, .46, .46, -time * 120, 245, Arc2D.OPEN));
                for (int i = 0; i < 3; i++) {
                    double angle = time * 1.8 + i * Math.PI * 2 / 3;
                    double px = Math.cos(angle), py = Math.sin(angle);
                    g.draw(new java.awt.geom.Line2D.Double(px * .26, py * .26, px * .37, py * .37));
                }
            }
            case "trap" -> {
                g.setColor(VIOLET);
                path(g, new double[]{.09,-.29,-.2,.04,-.02,.04,-.1,.29,.23,-.07,.05,-.07}, true);
            }
            case "shield" -> {
                g.setColor(BLUE);
                path(g, new double[]{0,-.29,.24,-.16,.19,.13,0,.31,-.19,.13,-.24,-.16}, false);
            }
            case "crossroad" -> {
                g.setColor(BLUE);
                path(g, new double[]{0,.27,0,.02,-.23,-.2,-.23,-.06}, false);
                g.setColor(VIOLET);
                path(g, new double[]{0,.02,.23,-.2,.23,-.06}, false);
            }
            default -> { }
        }
        g.dispose();
    }

    static void field(Graphics2D g, double x, double y, double diameter, Color color, double time) {
        double size = diameter * (1.13 + .09 * Math.sin(time * 5));
        g.setColor(color);
        g.setStroke(new BasicStroke((float) Math.max(1, diameter * .075)));
        g.draw(new Arc2D.Double(x - size / 2, y - size / 2, size, size, time * 85, 146, Arc2D.OPEN));
        g.draw(new Arc2D.Double(x - size / 2, y - size / 2, size, size, time * 85 + 180, 146, Arc2D.OPEN));
    }

    static void frame(Graphics2D graphics, double x, double y, double size, double time) {
        var g = (Graphics2D) graphics.create();
        g.translate(x + size / 2, y + size / 2);
        g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int side = 0; side < 4; side++) {
            double spark = size * (.24 + .07 * Math.sin(time * 2.1 + side));
            double edge = -size / 2 - 5;
            g.setColor(side % 2 == 0 ? BLUE : VIOLET);
            path(g, new double[]{spark-12,edge,spark-4,edge-2,spark,edge+2,spark+6,edge-1,spark+12,edge},false);
            g.rotate(Math.PI / 2);
        }
        g.dispose();
    }

    private static void path(Graphics2D g, double[] points, boolean fill) {
        var path = new Path2D.Double();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        if (fill) {
            path.closePath();
            g.fill(path);
        } else g.draw(path);
    }
}
