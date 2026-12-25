package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.awt.geom.*;
import java.util.List;
import javax.swing.*;
import model.HistoryRepository;
import model.PlayerColor;

/**
 * The counters above the history table: all matches, and the easy, medium and hard ones. A ring shows which part of
 * the matches each difficulty is. The numbers come from the matches on the list; nothing is saved here.
 */
final class HistoryCounters extends JPanel {
    private static final double FILL_SECONDS = 1.3, NEXT_LATER = .13;
    private final Counter total = new Counter("Total games", null, 0);
    private final Counter[] difficulties = {
        new Counter("Easy games", PlayerColor.GREEN, 1), new Counter("Medium games", PlayerColor.YELLOW, 2),
        new Counter("Hard games", PlayerColor.RED, 3)};
    private double seconds;

    HistoryCounters() {
        super(new GridLayout(1, 4, 12, 0));
        setOpaque(false);
        add(total);
        for (Counter counter : difficulties) add(counter);
    }

    /** @param teamMatches matches of Ludo 13, which has no difficulty: they count in the total only */
    void show(List<HistoryRepository.Entry> regular, int teamMatches, boolean showDifficulties) {
        int all = regular.size() + teamMatches;
        total.set(all, all);
        String[] names = {"EASY", "MEDIUM", "HARD"};
        for (int i = 0; i < names.length; i++) {
            String name = names[i];
            difficulties[i].set((int) regular.stream().filter(e -> name.equalsIgnoreCase(e.difficulty())).count(), all);
            difficulties[i].setVisible(showDifficulties);
        }
        advance(seconds);
    }

    /** @param seconds since the page opened; the rings fill first and then the pictures move a little */
    void advance(double seconds) {
        this.seconds = seconds;
        total.advance();
        for (Counter counter : difficulties) counter.advance();
    }

    private double filled(int place) {
        return SoftUi.still() ? 1 : SoftUi.ease((seconds - .15 - place * NEXT_LATER) / FILL_SECONDS);
    }

    private final class Counter extends JPanel {
        private final PlayerColor color;
        private final int pawns;
        private final Ring ring = new Ring();
        private final JLabel number = Theme.label("0", 28, Font.BOLD, TEXT);
        private int value, all;

        Counter(String name, PlayerColor color, int pawns) {
            super(new BorderLayout(12, 0));
            this.color = color;
            this.pawns = pawns;
            setOpaque(false);
            add(ring, BorderLayout.LINE_START);
            JPanel text = UiKit.transparent(new GridBagLayout());
            var line = new GridBagConstraints();
            line.gridx = 0;
            line.weightx = 1;
            line.fill = GridBagConstraints.HORIZONTAL;
            text.add(number, line);
            text.add(Theme.label(name, 13, Font.PLAIN, MUTED), line);
            add(text);
        }

        void set(int value, int all) {
            this.value = value;
            this.all = all;
        }

        void advance() {
            String shown = Integer.toString((int) Math.round(value * filled(pawns)));
            if (!shown.equals(number.getText())) number.setText(shown);
            ring.repaint();
        }

        private final class Ring extends JComponent {
            Ring() { setPreferredSize(new Dimension(88, 88)); }

            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = MenuStyle.smooth(graphics);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                double size = Math.min(getWidth(), getHeight()) - 4, x = getWidth() / 2.0, y = getHeight() / 2.0, r = size / 2 - 4;
                g.setColor(SoftUi.fade(BACKGROUND.color(), .75));
                g.fill(new Ellipse2D.Double(x - size / 2, y - size / 2, size, size));
                g.setStroke(new BasicStroke(8, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(SoftUi.fade(BORDER.color(), .28));
                g.draw(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
                double part = all == 0 ? 0 : filled(pawns) * value / all;
                if (part > 0) {
                    g.setColor(color == null ? PRIMARY.color() : Theme.player(color));
                    int direction = getComponentOrientation().isLeftToRight() ? -1 : 1;
                    g.draw(new Arc2D.Double(x - r, y - r, 2 * r, 2 * r, 90, direction * 360 * part, Arc2D.OPEN));
                }
                if (pawns == 0) paintDie(g, x, y); else paintPawns(g, x, y);
                g.dispose();
            }

            private void paintDie(Graphics2D g, double x, double y) {
                double rolled = filled(0);
                double angle = rolled < 1 ? (1 - rolled) * -7 : SoftUi.still() ? 0 : .09 * Math.sin(seconds * 2.1);
                SoftUi.die(g, x, y, 26, angle, rolled < 1 ? 1 + (int) (seconds * 11) % 6 : 6);
            }

            /** One pawn for easy, two for medium and three for hard: the picture does not depend on the colour alone. */
            private void paintPawns(Graphics2D g, double x, double y) {
                for (int i = 0; i < pawns; i++) {
                    double hop = SoftUi.still() ? 0 : 3 * Math.max(0, Math.sin(seconds * 2.6 - i * .7 - pawns));
                    SoftUi.pawn(g, x + (i - (pawns - 1) / 2.0) * 12.5, y + 14 - hop, 27, Theme.player(color));
                }
            }
        }
    }
}
