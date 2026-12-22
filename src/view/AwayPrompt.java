package view;

import static view.Theme.Tone.*;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * "Are you still here?" over the middle of the board. It is not a dialog on purpose: the turn time keeps running and
 * the player can answer it simply by playing.
 */
final class AwayPrompt extends UiKit.GlassCard {
    private final JLabel title = UiKit.title("", 18);
    private final JLabel detail = Theme.label("", 13, Font.PLAIN, TEXT);
    private final JButton stay = Theme.button("", true);
    private final JButton leave = Theme.button("", false);
    private Component focusBefore;
    private boolean handOver;

    AwayPrompt(Runnable onStay, Runnable onLeave) {
        super(new BorderLayout(0, 10), 22);
        setBorder(new EmptyBorder(16, 22, 18, 22));
        title.putClientProperty("html.disable", true);            // it starts with the player's name
        detail.setHorizontalAlignment(JLabel.CENTER);
        JPanel text = UiKit.transparent(new GridLayout(2, 1, 0, 4));
        text.add(title);
        text.add(detail);
        add(text, BorderLayout.CENTER);
        JPanel buttons = UiKit.transparent(new GridLayout(1, 2, 12, 0));
        buttons.add(stay);
        buttons.add(leave);
        add(buttons, BorderLayout.SOUTH);
        stay.addActionListener(e -> onStay.run());
        leave.addActionListener(e -> onLeave.run());
        addMouseListener(new java.awt.event.MouseAdapter() {});   // a click beside the buttons does not reach the board
        setVisible(false);
    }

    /**
     * @param substitute the computer level that can take over, or null when this is the last player at the computer
     * @param seconds    seconds until the computer takes over by itself, or -1 when it waits for an answer
     */
    void ask(String player, Object substitute, int seconds) {
        handOver = substitute != null;
        Messages.set(title, player + ", are you still here?");
        Messages.set(stay, handOver ? "WAIT" : "I'M HERE");
        Messages.set(leave, handOver ? "LET AI PLAY" : "PAUSE");
        count(substitute, seconds);
        focusBefore = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        setVisible(true);
        place();
        stay.requestFocusInWindow();
    }

    void count(Object substitute, int seconds) {
        Messages.set(detail, !handOver ? "Nobody else is here, so the game waits for you."
                : seconds >= 0 ? substitute + " takes over in " + seconds + " seconds."
                : substitute + " can play until you come back.");
    }

    boolean offersHandOver() { return handOver; }

    void close() {
        if (!isVisible()) return;
        Component owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();   // null: another program
        boolean focused = owner != null && SwingUtilities.isDescendingFrom(owner, this);
        setVisible(false);
        if (focused && focusBefore != null && focusBefore.isShowing()) focusBefore.requestFocusInWindow();
        focusBefore = null;
    }

    /** Centres the card on the board; called again while it is open, so a resize or a new language fits too. */
    void place() {
        if (!isVisible() || !(getParent() instanceof JLayeredPane pane)) return;
        Dimension size = getPreferredSize();
        size.width = Math.min(Math.max(size.width, 340), pane.getWidth());
        Rectangle at = new Rectangle((pane.getWidth() - size.width) / 2, (pane.getHeight() - size.height) / 2,
                size.width, size.height);
        if (at.equals(getBounds())) return;
        setBounds(at);
        validate();
        pane.repaint();
    }
}
