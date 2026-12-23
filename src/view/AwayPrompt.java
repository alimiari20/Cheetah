package view;

import static view.Theme.Tone.*;

import model.AiLevel;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.function.Consumer;

/**
 * "Are you still here?" over the middle of the board. It is not a dialog on purpose: the turn time keeps running and
 * the player can answer it simply by playing. Here they also choose which computer plays for them.
 */
final class AwayPrompt extends UiKit.GlassCard {
    private final JLabel title = UiKit.title("", 18);
    private final JLabel detail = Theme.label("", 13, Font.PLAIN, TEXT);
    private final JButton stay = Theme.button("", true);

    private Component focusBefore;
    private final SubstituteChoice levels;
    private String player = "";


    AwayPrompt(Runnable onStay, Consumer<AiLevel> onLeave) {
        super(new BorderLayout(0, 12), 22);
        setBorder(new EmptyBorder(16, 22, 18, 22));
        title.putClientProperty("html.disable", true);            // it starts with the player's name
        detail.putClientProperty("html.disable", true);
        detail.setHorizontalAlignment(JLabel.CENTER);
        JPanel text = UiKit.transparent(new GridLayout(2, 1, 0, 4));
        text.add(title);
        text.add(detail);
        add(text, BorderLayout.NORTH);
        add(stay, BorderLayout.CENTER);
        JPanel choice = UiKit.transparent(new BorderLayout(0, 8));
        choice.add(UiKit.goldLabel("OR LET THE AI PLAY FOR YOU:"), BorderLayout.NORTH);
        levels = new SubstituteChoice(onLeave);
        choice.add(levels, BorderLayout.CENTER);
        add(choice, BorderLayout.SOUTH);
        stay.addActionListener(e -> onStay.run());
        addMouseListener(new java.awt.event.MouseAdapter() {});   // a click beside the buttons does not reach the board
        setVisible(false);
    }

    /**
     * @param seconds seconds until the computer takes over by itself
     */
    void ask(String player, int seconds) {
        this.player = player;
        levels.forPlayer(player);
        Messages.set(title, player + ", are you still here?");
        Messages.set(stay, "I'M HERE, WAIT");
        count(seconds);
        focusBefore = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        setVisible(true);
        place();
        stay.requestFocusInWindow();
    }

    void count(int seconds) {
        Messages.set(detail, "No answer? " + AiLevel.SUBSTITUTE.standIn(player) + " takes over in " + seconds + " seconds.");
    }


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
