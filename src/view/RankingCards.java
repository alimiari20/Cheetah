package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.util.List;
import javax.swing.*;

/** The final ranking of the chosen match as a row of round cards. The winner comes first and wears a crown. */
final class RankingCards extends JPanel {
    private static final double POP_SECONDS = .35, NEXT_LATER = .09;
    private final Timer popping = new Timer(16, event -> pop());
    private long shownAt;

    RankingCards() {
        super(new GridLayout(1, 4, 10, 6));
        setOpaque(false);
        addHierarchyListener(event -> { if (!isShowing()) popping.stop(); });
    }

    void show(List<String> names) {
        removeAll();
        for (int i = 0; i < Math.max(4, names.size()); i++)
            add(i < names.size() ? new Card(i, names.get(i)) : UiKit.transparent());
        Messages.refresh(this);
        revalidate();
        shownAt = System.nanoTime();
        if (SoftUi.still()) popping.stop(); else popping.start();
        repaint();
    }

    /**
     * Puts the cards in one row, or in two rows when that is too narrow for the names.
     * @return false when a name cannot be read in this width even then; the page then shows the ranking as text
     */
    boolean fit(int width) {
        var grid = (GridLayout) getLayout();
        for (int rows = 1; rows <= 2; rows++) {
            if (grid.getRows() != rows) {
                grid.setRows(rows);
                grid.setColumns(4 / rows);
                revalidate();
            }
            if (getComponentCount() > 0 && grid.preferredLayoutSize(this).width <= width) return true;
        }
        return false;
    }

    private double seconds() { return (System.nanoTime() - shownAt) / 1e9; }

    private void pop() {
        if (seconds() > POP_SECONDS + NEXT_LATER * getComponentCount()) popping.stop();
        repaint();
    }

    private final class Card extends JPanel {
        private final int place;

        Card(int place, String name) {
            super(new BorderLayout(8, 0));
            this.place = place;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(9, 16, 9, 14));
            boolean winner = place == 0;
            JLabel rank = Theme.label(winner ? "" : "#" + (place + 1), 13, Font.BOLD, ACCENT);
            if (winner) rank.setIcon(SoftUi.crownIcon(18, () -> true));
            add(rank, BorderLayout.LINE_START);
            JLabel text = Theme.label("", 13, winner ? Font.BOLD : Font.PLAIN, winner ? ON_PRIMARY : TEXT);
            Messages.bind(text, () -> text.setText(winner ? name + "  •  " + Messages.get("WINNER") : name));
            add(text);
        }

        @Override public void paint(Graphics graphics) {
            double shown = SoftUi.still() || !popping.isRunning() ? 1 : SoftUi.ease((seconds() - place * NEXT_LATER) / POP_SECONDS);
            if (shown <= 0) return;
            Graphics2D g = (Graphics2D) graphics.create();
            if (shown < 1) {
                double scale = .8 + .2 * shown;
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) shown));
                g.translate(getWidth() / 2.0 * (1 - scale), getHeight() / 2.0 * (1 - scale));
                g.scale(scale, scale);
            }
            super.paint(g);
            g.dispose();
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = MenuStyle.smooth(graphics);
            int w = getWidth(), h = getHeight();
            SoftUi.fill(g, 0, 0, w, h, h, (place == 0 ? PRIMARY : BACKGROUND).color());
            SoftUi.edge(g, 0, 0, w, h, h, 1.4, (place == 0 ? PRIMARY_EDGE : BORDER).color());
            g.dispose();
        }
    }
}
