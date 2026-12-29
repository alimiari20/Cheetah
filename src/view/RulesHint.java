package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Ellipse2D;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/**
 * A round question mark. Under the mouse, or with the keyboard focus, it unrolls a small paper map with the mode in
 * three sentences; READ MORE on it, or a press on the question mark, opens the whole map.
 */
final class RulesHint extends JButton {
    private static final int LINGER = 350;
    private final boolean cheetah;
    private final Runnable open;
    private final Timer leaving = new Timer(LINGER, event -> { if (covered() || !mouseIsNear()) hideNote(); });
    private Note note;

    RulesHint(boolean cheetah, Runnable open) {
        this.cheetah = cheetah;
        this.open = open;
        setOpaque(false);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setRolloverEnabled(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setFont(Theme.font(20, Font.BOLD));
        addActionListener(event -> read());
        addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent event) { showNote(); }
        });
        addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent event) { if (note != null) leaving.restart(); }
        });
        addHierarchyListener(event -> { if (!isShowing()) hideNote(); });
        Messages.bind(this, () -> getAccessibleContext().setAccessibleName(
                cheetah ? TeamBoard.t("How to play against the cheetah", "איך משחקים נגד הצ׳יטה")
                        : TeamBoard.t("How to play Ludo x Jackaroo", "איך משחקים לודו X ג׳קרו")));
    }

    private void read() {
        hideNote();
        open.run();
    }

    @Override public Dimension getPreferredSize() {
        int size = getFontMetrics(getFont()).getHeight() + 14;
        return new Dimension(size, size);
    }
    @Override public Dimension getMinimumSize() { return getPreferredSize(); }
    @Override public Dimension getMaximumSize() { return getPreferredSize(); }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = MenuStyle.smooth(graphics);
        double size = Math.min(getWidth(), getHeight()) - 2, x = (getWidth() - size) / 2, y = (getHeight() - size) / 2;
        g.setColor(OUTLINE.color());
        g.fill(new Ellipse2D.Double(x, y, size, size));
        g.setColor((hasFocus() ? TEXT : PRIMARY_EDGE).color());
        g.fill(new Ellipse2D.Double(x + 2, y + 2, size - 4, size - 4));
        g.setColor(getModel().isRollover() ? Theme.blend(PRIMARY.color(), Color.WHITE, .2f) : PRIMARY.color());
        g.fill(new Ellipse2D.Double(x + 4.5, y + 4.5, size - 9, size - 9));
        g.setColor(ON_PRIMARY.color());
        g.setFont(getFont());
        FontMetrics letters = g.getFontMetrics();
        g.drawString("?", (getWidth() - letters.stringWidth("?")) / 2f, (getHeight() - letters.getHeight()) / 2f + letters.getAscent());
        g.dispose();
    }

    // ---- the small map

    boolean isNoteShown() { return note != null; }

    void showNote() {
        JRootPane root = getRootPane();
        if (note != null || root == null || !isShowing()) return;
        JLayeredPane pane = root.getLayeredPane();
        note = new Note();
        Dimension wanted = note.fit(Math.min(360, pane.getWidth() - 16));
        Point at = SwingUtilities.convertPoint(this, 0, 0, pane);
        int x = Math.max(8, Math.min(pane.getWidth() - wanted.width - 8, at.x + getWidth() / 2 - wanted.width / 2));
        int y = at.y + getHeight() + 4;
        if (y + wanted.height > pane.getHeight() - 4) y = Math.max(4, at.y - wanted.height - 4);
        note.setBounds(x, y, wanted.width, wanted.height);
        pane.add(note, JLayeredPane.POPUP_LAYER);
        note.validate();
        pane.repaint(note.getBounds());
        leaving.start();
    }

    void hideNote() {
        leaving.stop();
        if (note == null) return;
        Container pane = note.getParent();
        Rectangle where = note.getBounds();
        note = null;
        if (pane == null) return;
        for (Component child : pane.getComponents()) if (child instanceof Note old && old.owner() == this) pane.remove(child);
        pane.repaint(where.x, where.y, where.width, where.height);
    }

    /** A question or another dialog has opened over the page of this question mark. */
    private boolean covered() {
        return SwingUtilities.getWindowAncestor(this) instanceof JFrame frame && GameDialog.top(frame) != null
                && getRootPane() == frame.getRootPane();
    }

    private boolean mouseIsNear() {
        PointerInfo pointer = MouseInfo.getPointerInfo();
        if (pointer == null || note == null) return false;
        if (note.more.hasFocus()) return true;
        for (Component part : List.of(this, note)) {
            if (!part.isShowing()) continue;
            Rectangle area = new Rectangle(part.getLocationOnScreen(), part.getSize());
            area.grow(8, 8);
            if (area.contains(pointer.getLocation())) return true;
        }
        return false;
    }

    /** The press on READ MORE, for the button and for tests. */
    JButton more() { return note == null ? null : note.more; }

    private final class Note extends JPanel {
        private static final int PICTURE = 118;
        private final JButton more = Theme.button("READ MORE", true);
        private final List<String> rules = RulesMap.inShort(cheetah);
        private final Font title = Theme.font(17, Font.BOLD), plain = Theme.font(14, Font.PLAIN);

        Note() {
            super(null);
            setOpaque(false);
            setComponentOrientation(Messages.orientation());
            addMouseListener(new MouseAdapter() { });                          // presses do not go through to the page below
            more.addActionListener(event -> read());
            add(more);
        }

        RulesHint owner() { return RulesHint.this; }

        Dimension fit(int width) {
            FontMetrics big = getFontMetrics(title), small = getFontMetrics(plain);
            int text = rules.stream().mapToInt(rule -> RulesTrail.lines(rule, small, width - 66).size() * small.getHeight() + 6).sum();
            Dimension button = more.getPreferredSize();
            int height = 18 + big.getHeight() + PICTURE + 10 + text + 6 + button.height + 20;
            more.setBounds((width - button.width) / 2, height - button.height - 20, button.width, button.height);
            return new Dimension(width, height);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = MenuStyle.smooth(graphics);
            int w = getWidth();
            RulesTrail.plainPaper(g, w, getHeight());
            Color ink = RulesTrail.INK;
            g.setFont(title);
            FontMetrics big = g.getFontMetrics();
            String name = cheetah ? TeamBoard.t("Everyone vs the cheetah", "כולם נגד הצ׳יטה") : "LUDO X JACKAROO";
            g.setColor(ink);
            g.drawString(name, (w - big.stringWidth(name)) / 2, 16 + big.getAscent());
            int y = 18 + big.getHeight();
            RulesTrail.sketch(g, 22, y, w - 44, PICTURE, cheetah);
            y += PICTURE + 10;
            g.setFont(plain);
            FontMetrics small = g.getFontMetrics();
            boolean right = !getComponentOrientation().isLeftToRight();
            for (String rule : rules) {
                g.setColor(RulesTrail.ROAD);
                g.fill(new Ellipse2D.Double(right ? w - 30 : 22, y + small.getHeight() / 2.0 - 4, 8, 8));
                g.setColor(ink);
                for (String line : RulesTrail.lines(rule, small, w - 66)) {
                    g.drawString(line, right ? w - 40 - small.stringWidth(line) : 40, y + small.getAscent());
                    y += small.getHeight();
                }
                y += 6;
            }
            g.dispose();
        }
    }
}
