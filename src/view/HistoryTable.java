package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Ellipse2D;
import javax.swing.*;
import javax.swing.table.*;
import model.PlayerColor;

/**
 * The list of finished matches. Every match is a round strip. The strips slide in when the page opens, the one under
 * the mouse is lighter, and the light strip of the chosen match glides to the next choice.
 */
final class HistoryTable extends JTable {
    private static final int GAP = 5, ARC = 24;
    private static final double SLIDE_SECONDS = .5, GLIDE_SECONDS = .24;
    private double seconds;
    private int hovered = -1;
    private double from = -1, to = -1;                         // the top of the light strip: where it started and where it goes
    private long glideStart;
    private final Timer glide = new Timer(16, event -> glide());

    HistoryTable(TableModel model) {
        super(model);
        setOpaque(false);
        setShowGrid(false);
        setIntercellSpacing(new Dimension(0, 0));
        setRowHeight(39);
        setFont(Theme.font(13, Font.PLAIN));
        Theme.foreground(this, TEXT);
        Theme.background(this, BACKGROUND);
        Theme.tableSelection(this);
        var plain = new Cell(null);
        for (int i = 0; i < getColumnCount(); i++) getColumnModel().getColumn(i).setCellRenderer(plain);
        getColumnModel().getColumn(1).setCellRenderer(new DifficultyCell());
        getColumnModel().getColumn(3).setCellRenderer(new Cell(SoftUi.crownIcon(15, () -> litRow)));
        int[] widths = {250, 200, 130, 280, 160};
        for (int i = 0; i < widths.length; i++) getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        var header = getTableHeader();
        header.setOpaque(false);
        header.setFont(Theme.font(12, Font.BOLD));
        Theme.foreground(header, ACCENT);
        header.setDefaultRenderer(new HeaderCell());
        var mouse = new MouseAdapter() {
            @Override public void mouseMoved(MouseEvent event) { hover(rowAtPoint(event.getPoint())); }
            @Override public void mouseDragged(MouseEvent event) { mouseMoved(event); }
            @Override public void mouseExited(MouseEvent event) { hover(-1); }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) { repaint(); }
            @Override public void focusLost(FocusEvent event) { repaint(); }
        });
        addHierarchyListener(event -> { if (!isShowing()) { glide.stop(); from = to; hovered = -1; } });
    }

    /** The row height follows the text size of the accessibility settings. */
    @Override public void setFont(Font font) {
        super.setFont(font);
        if (font != null) setRowHeight(Math.max(39, getFontMetrics(font).getHeight() + 20));
    }

    @Override protected JTableHeader createDefaultTableHeader() {
        return new JTableHeader(columnModel) {
            @Override public Dimension getPreferredSize() {
                return new Dimension(super.getPreferredSize().width, getFontMetrics(getFont()).getHeight() + 18);
            }
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = MenuStyle.smooth(graphics);
                SoftUi.fill(g, 0, 0, getWidth(), getHeight() - GAP, ARC, SECONDARY.color());
                g.dispose();
                super.paintComponent(graphics);
            }
        };
    }

    /** @param seconds since the page opened */
    void advance(double seconds) {
        boolean sliding = this.seconds < slideEnd() || seconds < this.seconds;
        this.seconds = seconds;
        if (sliding) repaint();
    }

    private static double slideEnd() { return slideStart(12) + SLIDE_SECONDS; }
    private static double slideStart(int place) { return .35 + .08 * Math.min(place, 12); }

    private void hover(int row) {
        if (row == hovered) return;
        repaintRow(hovered);
        hovered = row;
        repaintRow(row);
    }

    private void repaintRow(int row) {
        if (row >= 0 && row < getRowCount()) repaint(0, getCellRect(row, 0, true).y, getWidth(), getRowHeight(row));
    }

    @Override public void valueChanged(javax.swing.event.ListSelectionEvent event) {
        super.valueChanged(event);
        if (glide == null) return;                             // Swing already calls this while the table is being built
        double now = lightTop();
        int row = getSelectedRow();
        to = row < 0 ? -1 : getCellRect(row, 0, true).y;
        boolean moves = now >= 0 && to >= 0 && isShowing() && !SoftUi.still();
        from = moves ? now : to;
        glideStart = System.nanoTime();
        if (moves) glide.start(); else glide.stop();
        repaint();
    }

    private void glide() {
        if (System.nanoTime() - glideStart >= GLIDE_SECONDS * 1e9) { from = to; glide.stop(); }
        repaint();
    }

    private double lightTop() {
        if (to < 0) return -1;
        return from + (to - from) * SoftUi.ease((System.nanoTime() - glideStart) / 1e9 / GLIDE_SECONDS);
    }

    /** How much of a row the light strip covers, from 0 to 1. */
    private double light(int row) {
        double top = lightTop();
        return top < 0 ? 0 : SoftUi.part(1 - Math.abs(top - getCellRect(row, 0, true).y) / getRowHeight(row));
    }

    /** True while a cell of a mostly light row is painted. */
    private boolean litRow;

    @Override public Component prepareRenderer(TableCellRenderer renderer, int row, int column) {
        Component cell = super.prepareRenderer(renderer, row, column);
        double light = light(row);
        litRow = light > .5;
        cell.setForeground(Theme.blend(getForeground(), getSelectionForeground(), (float) light));
        return cell;
    }

    @Override protected void paintComponent(Graphics graphics) {
        Rectangle clip = graphics.getClipBounds();
        if (clip == null) clip = getVisibleRect();
        int first = Math.max(0, rowAtPoint(new Point(0, clip.y))), last = rowAtPoint(new Point(0, clip.y + clip.height - 1));
        if (last < 0) last = getRowCount() - 1;
        int top = Math.max(0, rowAtPoint(getVisibleRect().getLocation()));
        for (int row = first; row <= last; row++) paintRow(graphics, row, row - top);
    }

    private void paintRow(Graphics graphics, int row, int place) {
        double shown = SoftUi.still() ? 1 : SoftUi.ease((seconds - slideStart(Math.max(0, place))) / SLIDE_SECONDS);
        if (shown <= 0) return;
        Rectangle area = getCellRect(row, 0, true);
        Graphics2D g = MenuStyle.smooth(graphics);
        g.clipRect(0, area.y, getWidth(), area.height);
        if (shown < 1) {
            g.translate((getComponentOrientation().isLeftToRight() ? 1 : -1) * (1 - shown) * 70, 0);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) shown));
        }
        int height = area.height - GAP;
        Color strip = BACKGROUND.color();
        SoftUi.fill(g, 0, area.y, getWidth(), height, ARC,
                row == hovered ? Theme.blend(strip, BUTTON_EDGE.color(), .35f) : strip);
        double light = lightTop();
        if (light >= 0 && Math.abs(light - area.y) < area.height) {
            SoftUi.fill(g, 0, light, getWidth(), height, ARC, getSelectionBackground());
            if (isFocusOwner()) SoftUi.edge(g, 2, light + 2, getWidth() - 4, height - 4, ARC - 4, 1.2, getSelectionForeground());
        }
        super.paintComponent(g);
        g.dispose();
    }

    /** Text without a background: the strip lies under the whole row. */
    private static class Cell extends DefaultTableCellRenderer {
        private final Icon icon;
        Cell(Icon icon) { this.icon = icon; }
        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                                 boolean focus, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, false, row, column);
            setOpaque(false);
            setHorizontalAlignment(LEADING);
            setIcon(icon);
            setIconTextGap(8);
            setBorder(BorderFactory.createEmptyBorder(0, 20, GAP, 20));
            return this;
        }
    }

    /** The difficulty in a small round label with the colour of its counter. Ludo 13 has no difficulty and no dot. */
    private static final class DifficultyCell extends Cell {
        private Color dot;
        private boolean light;
        DifficultyCell() { super(null); }

        @Override protected void setValue(Object value) { super.setValue(value == null ? null : Messages.get(value.toString())); }

        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                                 boolean focus, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focus, row, column);
            dot = switch (String.valueOf(value).toUpperCase(java.util.Locale.ROOT)) {
                case "EASY" -> Theme.player(PlayerColor.GREEN);
                case "MEDIUM" -> Theme.player(PlayerColor.YELLOW);
                case "HARD" -> Theme.player(PlayerColor.RED);
                default -> null;
            };
            light = ((HistoryTable) table).light(row) > .5;
            setFont(Theme.font(12, Font.BOLD));
            return this;
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = MenuStyle.smooth(graphics);
            FontMetrics text = g.getFontMetrics(getFont());
            boolean ltr = getComponentOrientation().isLeftToRight();
            int lead = dot == null ? 11 : 25, height = text.getHeight() + 6, line = getHeight() - GAP;
            int width = Math.min(getWidth() - 12, lead + text.stringWidth(getText()) + 11);
            int x = ltr ? 8 : getWidth() - 8 - width, y = (line - height) / 2;
            SoftUi.fill(g, x, y, width, height, height, (light ? BUTTON : SECONDARY).color());
            if (dot != null) {
                g.setColor(dot);
                g.fill(new Ellipse2D.Double(ltr ? x + 10 : x + width - 19, line / 2.0 - 4.5, 9, 9));
            }
            g.setFont(getFont());
            g.setColor((light ? ON_BUTTON : TEXT).color());
            g.drawString(getText(), ltr ? x + lead : x + 11, y + 3 + text.getAscent());
            g.dispose();
        }
    }

    private static final class HeaderCell extends DefaultTableCellRenderer {
        private static final Icon NEWEST_FIRST = new Icon() {
            @Override public int getIconWidth() { return 10; }
            @Override public int getIconHeight() { return 6; }
            @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
                Graphics2D g = MenuStyle.smooth(graphics);
                g.setColor(c.getForeground());
                g.fillPolygon(new int[] {x, x + 10, x + 5}, new int[] {y, y, y + 6}, 3);
                g.dispose();
            }
        };

        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                                 boolean focus, int row, int column) {
            super.getTableCellRendererComponent(table, Messages.get(String.valueOf(value)), false, false, row, column);
            setOpaque(false);
            setFont(table.getTableHeader().getFont());
            setForeground(table.getTableHeader().getForeground());
            setComponentOrientation(table.getComponentOrientation());
            setHorizontalAlignment(LEADING);
            setHorizontalTextPosition(LEADING);
            setIconTextGap(8);
            setIcon(table.convertColumnIndexToModel(column) == 0 ? NEWEST_FIRST : null);
            setBorder(BorderFactory.createEmptyBorder(0, 20, GAP, 10));
            return this;
        }
    }
}
