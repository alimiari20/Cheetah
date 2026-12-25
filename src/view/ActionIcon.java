package view;

import java.awt.*;
import java.awt.geom.*;
import javax.swing.Icon;

/** The pencil (edit) and the trash can (delete), drawn in the current colour of the graphics. */
enum ActionIcon implements Icon {
    PENCIL {
        @Override void draw(Graphics2D g) {
            var body = new Path2D.Double();
            body.moveTo(3, 15);
            body.lineTo(3.9, 11.1);
            body.lineTo(11.9, 3.1);
            body.quadTo(13, 2, 14.1, 3.1);
            body.lineTo(14.9, 3.9);
            body.quadTo(16, 5, 14.9, 6.1);
            body.lineTo(6.9, 14.1);
            body.closePath();
            g.draw(body);
            g.draw(new Line2D.Double(10, 5, 13, 8));
        }
    },
    TRASH {
        @Override void draw(Graphics2D g) {
            var can = new Path2D.Double();
            can.moveTo(4.2, 5);
            can.lineTo(4.9, 14.6);
            can.quadTo(5, 16, 6.4, 16);
            can.lineTo(11.6, 16);
            can.quadTo(13, 16, 13.1, 14.6);
            can.lineTo(13.8, 5);
            g.draw(can);
            g.draw(new Line2D.Double(2.5, 5, 15.5, 5));
            var handle = new Path2D.Double();
            handle.moveTo(6.7, 5);
            handle.lineTo(6.7, 3.4);
            handle.quadTo(6.7, 2.2, 7.9, 2.2);
            handle.lineTo(10.1, 2.2);
            handle.quadTo(11.3, 2.2, 11.3, 3.4);
            handle.lineTo(11.3, 5);
            g.draw(handle);
            g.draw(new Line2D.Double(7.5, 8, 7.5, 13));
            g.draw(new Line2D.Double(10.5, 8, 10.5, 13));
        }
    };

    private static final int SIZE = 18;

    /** Draws the icon inside a square of {@link #SIZE} units. */
    abstract void draw(Graphics2D g);

    @Override public int getIconWidth() { return SIZE; }
    @Override public int getIconHeight() { return SIZE; }

    @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
        Graphics2D g = MenuStyle.smooth(graphics);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.translate(x, y);
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        draw(g);
        g.dispose();
    }
}
