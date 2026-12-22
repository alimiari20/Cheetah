package view;

import javax.swing.JButton;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

/**
 * The button at the foot of a human's player card. While the player is here it says SWAP beside a computer face; while
 * they are away it is gold and says I'M BACK. It acts when the mouse goes down, because the cards are built again
 * after every move and a button that waits for the release could be gone by then.
 */
final class SeatButton extends JButton {
    static final int HEIGHT = 21;
    private static final int FACE = 21;          // room for the computer face before SWAP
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

    private String text() { return Messages.get(away ? "I'M BACK" : "SWAP"); }

    private static Font chipFont() {
        return Theme.font((float) (11 * Math.min(1, 1.25 / TextScale.textFactor())), Font.BOLD);
    }

    int chipWidth() {
        return getFontMetrics(chipFont()).stringWidth(text()) + (away ? 24 : 20 + FACE);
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
        boolean gold = away || getModel().isRollover();
        Color fill = (gold ? Theme.Tone.PRIMARY : Theme.Tone.SECONDARY).color();
        Color ink = (gold ? Theme.Tone.ON_PRIMARY : Theme.Tone.TEXT).color();
        var shape = new RoundRectangle2D.Double(.5, .5, w - 1.5, h - 1.5, 11, 11);
        g.setColor(fill);
        g.fill(shape);
        g.setColor(Theme.Tone.ACCENT.color());
        g.draw(shape);
        g.setFont(chipFont());
        FontMetrics fm = g.getFontMetrics();
        int room = away ? 0 : FACE, x = room + (w - room - fm.stringWidth(text())) / 2 - (away ? 0 : 2);
        if (!away) paintComputer(g, 16, 1, ink, fill);
        g.setColor(ink);
        g.drawString(text(), x, (h - fm.getHeight()) / 2 + fm.getAscent());
        g.dispose();
    }

    /** The computer face, 16 wide and 14 high, centred on x and starting 2 below y. Also marks the name of a stand-in. */
    static void paintComputer(Graphics2D g, int x, int y, Color ink, Color eyes) {
        g.setColor(ink);
        g.fillRect(x - 1, y + 2, 2, 4);                                           // antenna
        g.fill(new RoundRectangle2D.Double(x - 8, y + 5, 16, 11, 5, 5));          // head
        g.setColor(eyes);
        g.fillOval(x - 5, y + 8, 4, 4);
        g.fillOval(x + 1, y + 8, 4, 4);
    }
}
