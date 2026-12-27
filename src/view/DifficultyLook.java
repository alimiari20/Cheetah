package view;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import javax.swing.JLabel;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import model.Difficulty;

/** Green, yellow and red for easy, medium and hard questions. The word is always there too: nobody needs the colour. */
final class DifficultyLook {
    private DifficultyLook() {}

    static Color color(Difficulty difficulty) {
        return switch (difficulty) {
            case EASY -> new Color(0x4CC47A);
            case MEDIUM -> new Color(0xFFD23F);
            case HARD -> new Color(0xFF6B5E);
        };
    }

    /** A line of dark text on the colour of the difficulty. */
    static JLabel badge(String text, Difficulty difficulty) {
        JLabel badge = new JLabel("", SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = MenuStyle.smooth(graphics);
                g.setColor(color(difficulty));
                g.fill(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), getHeight(), getHeight()));
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        Messages.set(badge, text);
        badge.setFont(Theme.font(12, Font.BOLD));
        badge.setForeground(Theme.INK);
        badge.setBorder(new EmptyBorder(3, 14, 3, 14));
        return badge;
    }

    /** The card of the question. Its edge has the colour until {@link #neutral}. */
    static final class Card extends UiKit.GlassCard {
        private final Difficulty difficulty;
        private boolean neutral;

        Card(LayoutManager layout, Difficulty difficulty) {
            super(layout);
            this.difficulty = difficulty;
        }

        /** After the answer green and red mean right and wrong, so the edge steps back. */
        void neutral() {
            neutral = true;
            repaint();
        }

        Color edge() { return neutral ? Theme.Tone.BORDER.color() : color(difficulty); }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = MenuStyle.smooth(graphics);
            UiKit.frame(g, 0, 0, getWidth(), getHeight(), 20, neutral ? 3 : 4, edge(), Theme.Tone.SURFACE.color());
            g.dispose();
        }
    }
}
