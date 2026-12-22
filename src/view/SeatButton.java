package view;

import javax.swing.JButton;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

/**
 * The small button on a human's player card. While the player is here it shows a computer face ("let the AI play for
 * me"); while they are away it says I'M BACK. It acts when the mouse goes down, because the cards are built again
 * after every move and a button that waits for the release could be gone by then.
 */
final class SeatButton extends JButton {
    static final int HEIGHT = 20;
    private final boolean away;

    SeatButton(String player, boolean away, Runnable action) {
        this.away = away;
        setFocusable(false);                        // Space keeps rolling the dice; the Players window has keyboard access
        setBorder(null);
        setOpaque(false);
        setContentAreaFilled(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        putClientProperty(TextScale.KEEP_SIZE, true);
        String help = away ? player + ": take your pieces back" : player + ": step away, the AI plays for you";
        Messages.bind(this, () -> {
            setToolTipText(Messages.get(help));
            getAccessibleContext().setAccessibleName(Messages.get(help));
        });
        addActionListener(e -> action.run());
    }

    private static Font chipFont() {
        return Theme.font((float) (10 * Math.min(1, 1.25 / TextScale.textFactor())), Font.BOLD);
    }

    int chipWidth() {
        return away ? getFontMetrics(chipFont()).stringWidth(Messages.get("I'M BACK")) + 16 : 28;
    }

    @Override protected void processMouseEvent(MouseEvent event) {
        if (event.getID() == MouseEvent.MOUSE_PRESSED || event.getID() == MouseEvent.MOUSE_RELEASED) {
            if (event.getID() == MouseEvent.MOUSE_PRESSED && event.getButton() == MouseEvent.BUTTON1) {
                fireActionPerformed(new java.awt.event.ActionEvent(this, java.awt.event.ActionEvent.ACTION_PERFORMED, ""));
            }
            return;
        }
        super.processMouseEvent(event);
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight();
        Color ink = new Color(0x0B1120);            // dark on white: readable with every team colour profile
        g.setColor(getModel().isRollover() ? Theme.Tone.PRIMARY.color() : Color.WHITE);
        g.fill(new RoundRectangle2D.Double(0, 0, w, h, 9, 9));
        g.setColor(ink);
        if (away) {
            g.setFont(chipFont());
            FontMetrics fm = g.getFontMetrics();
            String text = Messages.get("I'M BACK");
            g.drawString(text, (w - fm.stringWidth(text)) / 2, (h - fm.getHeight()) / 2 + fm.getAscent());
        } else {
            int x = w / 2;
            g.fillRect(x - 1, 2, 2, 4);                                           // antenna
            g.fill(new RoundRectangle2D.Double(x - 8, 5, 16, 11, 5, 5));          // head
            g.setColor(getModel().isRollover() ? Theme.Tone.PRIMARY.color() : Color.WHITE);
            g.fillOval(x - 5, 8, 4, 4);
            g.fillOval(x + 1, 8, 4, 4);
        }
        g.dispose();
    }
}
