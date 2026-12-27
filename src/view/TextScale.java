package view;

import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.WindowEvent;
import java.util.Arrays;

/**
 * Accessibility: text size (100-175 %), bold text, a readable font and larger buttons, for every window of the game.
 * Fonts made by {@link Theme#font} already carry the chosen size; this class also resizes the fonts that were set
 * before a change and the default fonts of Swing, and makes buttons with a fixed size larger so their text fits.
 * Every window is updated after a change, and a window that opens later is updated when it opens.
 */
final class TextScale {
    private static final String BASE_FONT = "TextScale.baseFont", APPLIED_FONT = "TextScale.appliedFont";
    private static final String BASE_SIZE = "TextScale.baseSize", APPLIED_SIZE = "TextScale.appliedSize";
    private static boolean installed;
    private static String readableFamily;

    private TextScale() {}

    /** Text grows with the text size; buttons also with Larger buttons. */
    static double textFactor() { return Accessibility.factor(Accessibility.Size.TEXT_SIZE); }

    /** Larger buttons: 15 % bigger. More made some screens scroll and cut words on a 1280 x 720 screen. */
    static final double LARGER_BUTTONS = 1.15;

    static double buttonFactor() {
        return Math.max(textFactor(), Accessibility.on(Accessibility.Option.LARGE_BUTTONS) ? LARGER_BUTTONS : 1);
    }

    /** The font family of the game: SansSerif, or Verdana (made to be read on screens) when chosen and installed. */
    static String family() {
        if (!Accessibility.on(Accessibility.Option.READABLE_FONT)) return "SansSerif";
        if (readableFamily == null) {
            boolean verdana = !GraphicsEnvironment.isHeadless() && Arrays.asList(
                    GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()).contains("Verdana");
            readableFamily = verdana ? "Verdana" : "SansSerif";
        }
        return readableFamily;
    }

    /** A font of the chosen family and size; bold when Bold text is on. */
    static Font font(float size, int style) {
        int shown = Accessibility.on(Accessibility.Option.BOLD_TEXT) ? style | Font.BOLD : style;
        return new Font(family(), shown, Math.max(1, Math.round((float) (size * textFactor()))));
    }

    /** Updates every open window now and every window that opens later. */
    static void applyAll() {
        if (GraphicsEnvironment.isHeadless()) return;
        Runnable update = () -> {
            install();
            for (Window window : Window.getWindows()) if (window.isDisplayable()) apply(window);
            settle();
        };
        if (SwingUtilities.isEventDispatchThread()) update.run();
        else SwingUtilities.invokeLater(update);
    }

    private static synchronized void install() {
        if (installed) return;
        installed = true;
        Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            if (event.getID() == WindowEvent.WINDOW_OPENED && !isPlain()) apply(((WindowEvent) event).getWindow());
        }, AWTEvent.WINDOW_EVENT_MASK);
    }

    private static boolean isPlain() {
        return textFactor() == 1 && buttonFactor() == 1 && !Accessibility.on(Accessibility.Option.BOLD_TEXT)
                && !Accessibility.on(Accessibility.Option.READABLE_FONT);
    }

    /** Resizes the fonts (and fixed button sizes) of one window or component tree, then lays it out again. */
    static void apply(Component root) {
        walk(root);
        root.revalidate();
        if (root instanceof Window window) window.validate();
        root.repaint();
    }

    private static void walk(Component component) {
        if (component instanceof JComponent swing) {
            scaleFont(swing);
            if (swing instanceof AbstractButton) scaleSize(swing);
        }
        if (component instanceof Container container) for (Component child : container.getComponents()) walk(child);
        if (component instanceof javax.swing.JMenu menu) for (Component item : menu.getMenuComponents()) walk(item);
    }

    private static void scaleFont(JComponent swing) {
        Font now = swing.getFont();
        if (now == null) return;
        if (!now.equals(swing.getClientProperty(APPLIED_FONT))) {
            // first time, or the screen set a new font since: that font is the new starting point.
            // Fonts from Theme.font carry the text size in use when they were made; Swing's own fonts do not.
            swing.putClientProperty(BASE_FONT, now);
            swing.putClientProperty(BASE_SCALE, now instanceof javax.swing.plaf.UIResource ? 1.0 : lastFactor);
        }
        Font base = (Font) swing.getClientProperty(BASE_FONT);
        double madeAt = (double) swing.getClientProperty(BASE_SCALE);
        int style = Accessibility.on(Accessibility.Option.BOLD_TEXT) ? base.getStyle() | Font.BOLD : base.getStyle();
        float size = (float) (base.getSize2D() / madeAt * textFactor());
        Font shown = fitted(swing, new Font(family(), style, Math.max(1, Math.round(size))));
        if (base instanceof javax.swing.plaf.UIResource) shown = new javax.swing.plaf.FontUIResource(shown);
        swing.setFont(shown);
        swing.putClientProperty(APPLIED_FONT, shown);
    }

    private static final String BASE_SCALE = "TextScale.baseScale";
    private static double lastFactor = 1;

    /** Remembers the text size in use, so fonts made from now on are known to carry it. */
    static void settle() { lastFactor = textFactor(); }

    /** Client property: a button that keeps its size (a full row of fixed buttons, such as the game's top row). */
    static final String KEEP_SIZE = "TextScale.keepSize";
    /** Client property (a Double): the most a button may grow, for a button in a row of fixed height. */
    static final String MAX_FACTOR = "TextScale.maxFactor";

    /** Client property (an Integer): the width a label has. A longer text is drawn smaller, so that nothing is cut. */
    static final String FIT_WIDTH = "TextScale.fitWidth";

    private static Font fitted(JComponent swing, Font font) {
        if (!(swing instanceof JLabel label) || !(label.getClientProperty(FIT_WIDTH) instanceof Integer most)) return font;
        while (font.getSize() > 1 && label.getFontMetrics(font).stringWidth(label.getText()) > most)
            font = font.deriveFont(font.getSize2D() - 1);
        return font;
    }

    private static void scaleSize(JComponent button) {
        if (Boolean.TRUE.equals(button.getClientProperty(KEEP_SIZE))) return;
        if (!button.isPreferredSizeSet() && button.getClientProperty(BASE_SIZE) == null) return;
        Dimension now = button.getPreferredSize();
        Dimension base = (Dimension) button.getClientProperty(BASE_SIZE);
        if (base == null || !now.equals(button.getClientProperty(APPLIED_SIZE))) {
            base = new Dimension(now);
            button.putClientProperty(BASE_SIZE, base);
        }
        double k = buttonFactor();
        if (button.getClientProperty(MAX_FACTOR) instanceof Double most) k = Math.min(k, most);
        Dimension shown = new Dimension((int) Math.round(base.width * k), (int) Math.round(base.height * k));
        java.awt.Container parent = button.getParent();
        // FlowLayout wraps using preferred sizes. Its width can still reflect the previous pack().
        if (parent != null && !(parent.getLayout() instanceof java.awt.FlowLayout) && parent.getWidth() > 0) {
            java.awt.Insets in = parent.getInsets();
            shown.width = Math.max(base.width, Math.min(shown.width, parent.getWidth() - in.left - in.right));
        }
        button.setPreferredSize(shown);
        button.putClientProperty(APPLIED_SIZE, shown);
    }
}
