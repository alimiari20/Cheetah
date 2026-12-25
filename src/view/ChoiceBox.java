package view;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.*;
import java.awt.*;

import static view.Theme.Tone.*;

/** Every drop-down list of the game: framed like the buttons, wide enough for its longest choice. */
public final class ChoiceBox extends BasicComboBoxUI {
    /** Swing calls this for every combo box (see {@link Theme}). */
    public static ComponentUI createUI(JComponent box) { return new ChoiceBox(); }

    @Override protected void installDefaults() {
        super.installDefaults();
        comboBox.setOpaque(false);
        comboBox.setBorder(round() ? new EmptyBorder(8, 20, 8, 16) : new EmptyBorder(4, 8, 4, 6));
        comboBox.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        padding = new Insets(0, 0, 0, 0);
    }

    /** On the history page the box is as round as the buttons beside it. */
    private boolean round() { return Boolean.TRUE.equals(comboBox.getClientProperty(SoftUi.ROUND)); }

    @Override protected JButton createArrowButton() {
        JButton arrow = new JButton() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = MenuStyle.smooth(graphics);
                double x = getWidth() / 2.0, y = getHeight() / 2.0;
                g.setColor(comboBox.isEnabled() ? ON_BUTTON.color() : MUTED.color());
                g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new java.awt.geom.Line2D.Double(x - 4.5, y - 2, x, y + 2.5));
                g.draw(new java.awt.geom.Line2D.Double(x, y + 2.5, x + 4.5, y - 2));
                g.dispose();
            }
        };
        arrow.setBorder(new EmptyBorder(0, 0, 0, 0));             // not null: a change of theme would put the standard one back
        arrow.setContentAreaFilled(false);
        arrow.setFocusable(false);
        arrow.setName("ComboBox.arrowButton");
        return arrow;
    }

    @Override public Dimension getMinimumSize(JComponent box) {
        Dimension size = super.getMinimumSize(box);
        return new Dimension(size.width + 6, Math.max(30, size.height));
    }

    @Override public void paint(Graphics graphics, JComponent box) {
        Graphics2D g = MenuStyle.smooth(graphics);
        Color edge = comboBox.hasFocus() ? PRIMARY_EDGE.color() : BUTTON_EDGE.color();
        if (round()) {
            double s = SoftUi.SHADOW_SPACE, w = box.getWidth() - 2 * s, h = box.getHeight() - 2 * s;
            SoftUi.shadow(g, s, s, w, h, h);
            SoftUi.fill(g, s, s, w, h, h, BUTTON.color());
            SoftUi.edge(g, s, s, w, h, h, comboBox.hasFocus() ? 2.4 : 1.6, edge);
        } else UiKit.frame(g, 0, 0, box.getWidth(), box.getHeight(), 12, 1.5, edge, BUTTON.color());
        g.dispose();
        paintCurrentValue(graphics, rectangleForCurrentValue(), false);
    }

    @Override public void paintCurrentValue(Graphics g, Rectangle area, boolean focus) {
        ListCellRenderer<Object> renderer = comboBox.getRenderer();
        Component shown = renderer.getListCellRendererComponent(listBox, comboBox.getSelectedItem(), -1, false, false);
        shown.setFont(comboBox.getFont());
        shown.setForeground(comboBox.isEnabled() ? ON_BUTTON.color() : MUTED.color());
        shown.setBackground(BUTTON.color());
        currentValuePane.paintComponent(g, shown, comboBox, area.x, area.y, area.width, area.height, true);
        currentValuePane.removeAll();                              // it only lends its picture
    }

    @Override protected ComboPopup createPopup() {
        BasicComboPopup popup = new BasicComboPopup(comboBox) {
            @Override protected void configureList() {
                super.configureList();
                list.setBackground(BUTTON.color());
                list.setForeground(ON_BUTTON.color());
                list.setSelectionBackground(PRIMARY.color());
                list.setSelectionForeground(ON_PRIMARY.color());
                list.setFixedCellHeight(Math.max(28, list.getFontMetrics(list.getFont()).getHeight() + 12));
            }
            /** Every choice is visible at once; only a long list scrolls. */
            @Override protected int getPopupHeightForRowCount(int rows) {
                return Math.max(1, Math.min(rows, comboBox.getItemCount())) * list.getFixedCellHeight();
            }
        };
        popup.setBorder(BorderFactory.createLineBorder(BUTTON_EDGE.color(), 2));
        return popup;
    }
}
