package view;

import javax.swing.*;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.*;

/** A thin rounded scroll bar without arrow buttons, in the colours of the theme. */
public final class SlimScrollBar extends BasicScrollBarUI {
    private static final int THICKNESS = 12;

    /** Swing calls this for every scroll bar (see {@link Theme}). */
    public static ComponentUI createUI(JComponent bar) { return new SlimScrollBar(); }

    @Override public Dimension getPreferredSize(JComponent bar) {
        return scrollbar.getOrientation() == JScrollBar.VERTICAL ? new Dimension(THICKNESS, 48) : new Dimension(48, THICKNESS);
    }
    @Override protected Dimension getMinimumThumbSize() { return new Dimension(THICKNESS, THICKNESS * 2); }
    @Override protected void installDefaults() {
        super.installDefaults();
        scrollbar.setOpaque(false);
    }
    @Override protected JButton createDecreaseButton(int orientation) { return none(); }
    @Override protected JButton createIncreaseButton(int orientation) { return none(); }
    private static JButton none() {
        JButton button = new JButton();
        button.setPreferredSize(new Dimension(0, 0));
        button.setMinimumSize(new Dimension(0, 0));
        button.setMaximumSize(new Dimension(0, 0));
        button.setFocusable(false);
        return button;
    }
    @Override protected void paintTrack(Graphics g, JComponent bar, Rectangle track) {
        bar(g, track, Theme.Tone.SECONDARY.color());
    }
    @Override protected void paintThumb(Graphics g, JComponent bar, Rectangle thumb) {
        if (!thumb.isEmpty() && scrollbar.isEnabled())
            bar(g, thumb, (isThumbRollover() || isDragging ? Theme.Tone.ACCENT : Theme.Tone.BORDER).color());
    }
    private static void bar(Graphics graphics, Rectangle area, Color color) {
        Graphics2D g = MenuStyle.smooth(graphics);
        g.setColor(color);
        g.fillRoundRect(area.x + 3, area.y + 1, area.width - 5, area.height - 2, 8, 8);
        g.dispose();
    }
}
