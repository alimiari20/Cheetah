package view;

import javax.swing.JPanel;
import java.awt.*;
import java.awt.font.GlyphVector;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** The name of the game in big letters with a dark outline; it follows the language and the width of the page. */
final class GameTitle extends JPanel {
    /** Secular One, free under the SIL Open Font License (SecularOne-OFL.txt). */
    private static final Font LETTERS = letters();

    GameTitle() {
        setOpaque(false);
        Messages.bind(this, () -> {
            getAccessibleContext().setAccessibleName(text());
            revalidate();
        });
    }

    private static String text() { return Messages.get("Cheetah Ludo"); }

    private static Font letters() {
        try (InputStream file = GameTitle.class.getResourceAsStream("SecularOne-Regular.ttf")) {
            if (file != null) return Font.createFont(Font.TRUETYPE_FONT, file);
        } catch (IOException | FontFormatException ignored) {
            // the usual font of the game is just as readable
        }
        return new Font("SansSerif", Font.BOLD, 1);
    }

    static Font font(double size) { return LETTERS.deriveFont((float) size); }

    /** Letters with an outline and a small step below them, as on a game box; x is the left edge. */
    static void paint(Graphics2D g, String text, double size, double x, double baseline) {
        char[] letters = text.toCharArray();
        Font font = font(size);
        int direction = new java.text.Bidi(text, java.text.Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).baseIsLeftToRight() ? Font.LAYOUT_LEFT_TO_RIGHT : Font.LAYOUT_RIGHT_TO_LEFT;
        GlyphVector line = font.layoutGlyphVector(g.getFontRenderContext(), letters, 0, letters.length, direction);
        Shape shape = line.getOutline((float) x, (float) baseline);
        g.setColor(Theme.Tone.OUTLINE.color());
        g.setStroke(new BasicStroke((float) (size * .09), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        double step = size * .06;
        g.draw(shape);
        g.translate(0, step);
        g.draw(shape);
        g.fill(shape);
        g.translate(0, -step);
        g.setColor(Theme.Tone.ON_SCENE.color());
        g.fill(shape);
    }

    private double letterSize() {
        Container page = getParent();
        int width = page == null || page.getWidth() == 0 ? 1300 : page.getWidth();
        return Math.max(52, Math.min(118, width * .075));
    }

    @Override public Dimension getPreferredSize() {
        double size = letterSize();
        return new Dimension(getFontMetrics(font(size)).stringWidth(text()) + (int) (size * .3), (int) (size * 1.15));
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = MenuStyle.smooth(graphics);
        double size = letterSize();
        String text = text();
        KeptPicture.paint(g, new Rectangle(getSize()),
                List.of(text, size, Theme.Tone.OUTLINE.color(), Theme.Tone.ON_SCENE.color()),
                picture -> paint(picture, text, size, size * .12, size * .9));
        g.dispose();
    }
}
