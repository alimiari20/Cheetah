package view;

import static view.Theme.Tone.*;

import model.AiLevel;
import model.GameSession;
import model.Player;
import model.PlayerColor;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Who is playing now, with a button for every human to step away or come back. Works with the keyboard alone. */
final class SeatsDialog {
    private SeatsDialog() {}

    /** Returns the player whose button was pressed, or null. Changes nothing by itself. */
    static PlayerColor choose(JFrame owner, GameSession game, Map<PlayerColor, AiLevel> controls,
                              Set<PlayerColor> away, Predicate<PlayerColor> canStepAway) {
        PlayerColor[] chosen = {null};
        JDialog dialog = GameDialog.page(owner, "PLAYERS");
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        var root = new UiKit.GradientPage(new BorderLayout(0, 14));
        root.setBorder(new EmptyBorder(18, 24, 18, 24));
        JPanel heading = UiKit.transparent(new GridLayout(2, 1, 0, 4));
        heading.add(UiKit.title("WHO IS PLAYING?", 22));
        heading.add(UiKit.sub("The AI can play for a player who steps away. At least one player must stay."));
        root.add(heading, BorderLayout.NORTH);

        var card = new UiKit.GlassCard(new GridLayout(0, 1, 0, 10));
        card.setBorder(new EmptyBorder(14, 18, 16, 18));
        for (Player player : game.players()) {
            PlayerColor color = player.color();
            AiLevel control = controls.getOrDefault(color, AiLevel.HUMAN);
            boolean gone = away.contains(color);
            JPanel row = UiKit.transparent(new BorderLayout(14, 0));
            row.add(new JLabel(new Dot(color)), BorderLayout.LINE_START);
            JPanel text = UiKit.transparent(new GridLayout(2, 1));

            JLabel name = Theme.label("", 14, Font.BOLD, TEXT);
            name.setBorder(new EmptyBorder(0, 4, 0, 4));                   // an English name in Hebrew keeps its last letter
            name.putClientProperty("html.disable", true);                  // a name is never markup
            Messages.bind(name, () -> name.setText(gone ? Messages.get(control.standIn(player.name())) : player.name()));
            text.add(name);
            JLabel level = Theme.label(gone ? "The AI is playing" : control.label(game.cheetah() != null), 12, Font.PLAIN, MUTED);
            level.setBorder(name.getBorder());
            text.add(level);
            row.add(text, BorderLayout.CENTER);
            if (gone || !control.automated()) {
                JButton action = Theme.button(gone ? "I'M BACK" : "STEP AWAY", gone);
                action.setPreferredSize(new Dimension(150, 40));
                action.setEnabled(gone || canStepAway.test(color));
                String help = gone ? player.name() + ": take your pieces back"
                        : player.name() + ": step away, the AI plays for you";
                action.getAccessibleContext().setAccessibleName(Messages.get(help));
                action.addActionListener(e -> { chosen[0] = color; dialog.dispose(); });
                row.add(action, BorderLayout.LINE_END);
            }
            card.add(row);
        }
        root.add(card, BorderLayout.CENTER);
        JButton close = Theme.button("CLOSE", false);
        close.addActionListener(e -> dialog.dispose());
        root.add(close, BorderLayout.SOUTH);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        GlobalHeader.install(dialog, root);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        return chosen[0];
    }

    /** The player's colour, with their symbol when the accessibility symbols are on. */
    private record Dot(PlayerColor color) implements javax.swing.Icon {
        @Override public int getIconWidth() { return 26; }
        @Override public int getIconHeight() { return 26; }
        @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (Accessibility.symbols()) PlayerSymbols.paint(g, color, x + 13, y + 13, 20);
            else { g.setColor(Theme.player(color)); g.fillOval(x + 3, y + 3, 20, 20); }
            g.dispose();
        }
    }
}
