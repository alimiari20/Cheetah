package view;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** A drawing that is kept and copied looks like the drawing itself, also at the display scales of Windows. */
class KeptPictureTest {
    private static BufferedImage painted(double scale, double x, double y, Consumer<Graphics2D> drawing) {
        var image = new BufferedImage(700, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = MenuStyle.smooth(image.getGraphics());
        g.setPaint(new GradientPaint(0, 0, Color.ORANGE, 700, 300, Color.BLUE));
        g.fillRect(0, 0, 700, 300);
        g.scale(scale, scale);
        g.translate(x, y);
        drawing.accept(g);
        g.dispose();
        return image;
    }

    private static void assertSameLook(BufferedImage expected, BufferedImage actual) {
        for (int y = 0; y < expected.getHeight(); y++) for (int x = 0; x < expected.getWidth(); x++) {
            Color a = new Color(expected.getRGB(x, y)), b = new Color(actual.getRGB(x, y));
            int most = Math.max(Math.abs(a.getRed() - b.getRed()),
                    Math.max(Math.abs(a.getGreen() - b.getGreen()), Math.abs(a.getBlue() - b.getBlue())));
            assertTrue(most <= 3, "pixel " + x + "," + y + " differs by " + most);   // rounding of a soft edge
        }
    }

    @ParameterizedTest
    @CsvSource({"1, 5, 7", "1.25, 5, 7", "1.5, 3, 9", "1.75, 11, 5", "2, 4, 4"})
    void cardAndTitleLookTheSameWhenTheyAreCopied(double scale, int x, int y) {
        Consumer<Graphics2D> card = g -> UiKit.frame(g, 0, 0, 243, 101, 20, 3, Color.GRAY, Color.DARK_GRAY);
        BufferedImage direct = painted(scale, x, y, card);            // the first time it is drawn, later it is copied
        for (int i = 0; i < 3; i++) assertSameLook(direct, painted(scale, x, y, card));

        var title = new GameTitle();
        title.setSize(title.getPreferredSize());
        BufferedImage letters = painted(scale, x, y, title::paintComponent);
        for (int i = 0; i < 3; i++) assertSameLook(letters, painted(scale, x, y, title::paintComponent));
    }

    @Test
    void drawsOnlyTheFirstTwoTimesAndAgainForAnotherLook() {
        int[] drawn = {0};
        for (int i = 0; i < 6; i++) painted(1, 0, 0, g ->
                KeptPicture.paint(g, new Rectangle(20, 20), List.of("count"), picture -> drawn[0]++));
        assertEquals(2, drawn[0]);
        painted(1, 0, 0, g -> KeptPicture.paint(g, new Rectangle(20, 20), List.of("other"), picture -> drawn[0]++));
        assertEquals(3, drawn[0]);
    }

    @Test
    void frameLeavesItsColourBehindAsBefore() {
        for (int i = 0; i < 3; i++) painted(1, 0, 0, g -> {
            UiKit.frame(g, 0, 0, 60, 30, 10, 2, Color.GRAY, Color.PINK);
            assertEquals(Color.PINK, g.getColor());
        });
    }
}
