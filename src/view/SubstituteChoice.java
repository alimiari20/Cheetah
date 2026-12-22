package view;

import static view.Theme.Tone.*;

import model.AiLevel;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.function.Consumer;

/**
 * Which computer plays for a player who leaves: one big button for each level, with the player's own name, the title
 * of the level and what it does in plain words. Used by the "are you still here?" card and, as a window of its own,
 * when somebody presses SWAP on a player card.
 */
final class SubstituteChoice extends JPanel {
    /** How long the window waits for somebody who asked for a computer player and is already gone. */
    static final int UNANSWERED_MILLIS = 15_000;

    private String player = "";

    SubstituteChoice(Consumer<AiLevel> onChoose) {
        super(new GridLayout(1, 0, 12, 0));
        setOpaque(false);
        for (AiLevel level : AiLevel.values()) {
            if (!level.automated()) continue;
            var button = new LevelButton(level);
            button.addActionListener(e -> onChoose.accept(level));
            add(button);
        }
    }

    /** A tile in the style of the game's buttons: the computer face, one to three stars, the name and an explanation. */
    private final class LevelButton extends UiKit.GlowButton {
        private final AiLevel level;
        private final JLabel name = Theme.label("", 14, Font.BOLD, TEXT);

        LevelButton(AiLevel level) {
            super("", UiKit.Kind.BLUE);
            this.level = level;
            putClientProperty("html.disable", true);                       // a name is never markup
            name.putClientProperty("html.disable", true);
            setPreferredSize(new Dimension(176, 134));
            putClientProperty(TextScale.MAX_FACTOR, 1.4);                  // three tiles still fit beside each other
            setLayout(new BorderLayout(0, 4));
            setBorder(new EmptyBorder(12, 8, 10, 8));
            JLabel stars = Theme.label("★".repeat(level.ordinal()), 15, Font.BOLD, ACCENT);
            stars.setIcon(new Face());
            stars.setHorizontalAlignment(JLabel.CENTER);
            stars.setIconTextGap(8);
            name.setHorizontalAlignment(JLabel.CENTER);
            JLabel does = Theme.label("", 12, Font.PLAIN, TEXT);
            does.setHorizontalAlignment(JLabel.CENTER);
            does.setVerticalAlignment(JLabel.TOP);
            Messages.bind(does, () -> does.setText("<html><center>" + Messages.get(describe(level)) + "</center></html>"));
            JPanel top = UiKit.transparent(new BorderLayout(0, 6));
            top.add(stars, BorderLayout.NORTH);
            top.add(name, BorderLayout.CENTER);
            add(top, BorderLayout.NORTH);
            add(does, BorderLayout.CENTER);
            Messages.bind(name, () -> name.setText(shownName()));
            Messages.bind(this, () -> {
                setText(shownName());
                getAccessibleContext().setAccessibleDescription(Messages.get(describe(level)));
            });
        }

        private String shownName() {
            String title = " · " + Messages.get(level.title()), shown = player;
            FontMetrics fm = name.getFontMetrics(Theme.font(14, Font.BOLD));
            double room = 150 * Math.min(1.4, TextScale.buttonFactor());
            for (int keep = player.length() - 1; keep > 2 && fm.stringWidth(shown + title) > room; keep--) {
                shown = player.substring(0, keep).strip() + "…";           // the level always stays readable
            }
            return shown + title;
        }

        /** The labels show the text, so only the button itself is painted here. */
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            UiKit.paintButton(g, this, false, false, getModel().isRollover() ? 1 : 0);
            g.dispose();
        }
    }

    private record Face() implements javax.swing.Icon {
        @Override public int getIconWidth() { return 34; }
        @Override public int getIconHeight() { return 32; }
        @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.translate(x + 17, y - 4);
            g.scale(2, 2);
            SeatButton.paintComputer(g, 0, 0, ACCENT.color(), SECONDARY.color());
            g.dispose();
        }
    }

    SubstituteChoice forPlayer(String name) {
        player = name;
        Messages.refresh(this);
        return this;
    }

    /** What the level really does, see AiMoveStrategy. */
    static String describe(AiLevel level) {
        return switch (level) {
            case EASY -> "Easy level: moves at random";
            case MEDIUM -> "Medium level: captures and looks for safe squares";
            case HARD -> "Hard level: also protects the pieces";
            case HUMAN -> throw new IllegalArgumentException("Not a computer player");
        };
    }

    /**
     * Asks who plays for this player. Null: the player stays after all. Without an answer the standard computer
     * plays, because somebody who asked for it and left cannot choose any more.
     */
    static AiLevel choose(Window owner, String player) { return choose(owner, player, UNANSWERED_MILLIS); }

    static AiLevel choose(Window owner, String player, int unansweredMillis) {
        AiLevel[] chosen = {null};
        JDialog dialog = new JDialog(owner, "LEAVING FOR A MOMENT", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        var root = new UiKit.GradientPage(new BorderLayout(0, 14));
        root.setBorder(new EmptyBorder(18, 24, 18, 24));
        JPanel heading = UiKit.transparent(new GridLayout(2, 1, 0, 4));
        JLabel title = UiKit.title("Who plays for " + player + "?", 20);
        title.putClientProperty("html.disable", true);                     // a name is never markup
        heading.add(title);
        heading.add(UiKit.sub("The same pieces and the same place. They are yours again when you press I'M BACK."));
        root.add(heading, BorderLayout.NORTH);

        var card = new UiKit.GlassCard(new BorderLayout(0, 12));
        card.setBorder(new EmptyBorder(14, 18, 14, 18));
        card.add(new SubstituteChoice(level -> { chosen[0] = level; dialog.dispose(); }).forPlayer(player), BorderLayout.CENTER);
        JLabel otherwise = UiKit.sub("No choice within 15 seconds: " + AiLevel.SUBSTITUTE.standIn(player) + " plays.");
        otherwise.putClientProperty("html.disable", true);
        card.add(otherwise, BorderLayout.SOUTH);
        root.add(card, BorderLayout.CENTER);
        JButton stay = Theme.button("STAY IN THE GAME", false);
        stay.addActionListener(e -> dialog.dispose());
        root.add(stay, BorderLayout.SOUTH);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        GlobalHeader.install(dialog, root);
        TextScale.apply(dialog);                                           // bigger text first, then the size it needs
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        Timer unanswered = new Timer(unansweredMillis, e -> { chosen[0] = AiLevel.SUBSTITUTE; dialog.dispose(); });
        unanswered.setRepeats(false);
        unanswered.start();
        Runnable stopListening = Activity.listen(() -> { if (dialog.isShowing()) unanswered.restart(); });
        try { dialog.setVisible(true); } finally { unanswered.stop(); stopListening.run(); }
        return chosen[0];
    }
}
