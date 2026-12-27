package view;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ShopButtonTest {
    private static final int RED = 0xffe61a33, CREAM = 0xfffff4dc;

    @Test void theEntranceIsAButtonUnderARedAndCreamAwning() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            boolean dark = Theme.isDarkMode(), hebrew = Messages.isHebrew();
            try {
                for (boolean night : new boolean[]{false, true}) for (boolean rtl : new boolean[]{false, true}) {
                    Theme.applyAppearance(night);
                    Messages.apply(rtl);
                    var opened = new AtomicInteger();
                    var button = new ShopButton(opened::incrementAndGet);
                    assertEquals(Messages.get("CHEETAH SHOP"), button.getText());
                    button.doClick(0);
                    assertEquals(1, opened.get());
                    for (int width : new int[]{300, 448}) {
                        button.setSize(width, button.getPreferredSize().height);
                        var image = new BufferedImage(width, button.getHeight(), BufferedImage.TYPE_INT_ARGB);
                        var g = image.createGraphics();
                        button.paint(g);
                        g.dispose();
                        int red = 0, cream = 0;
                        for (int x = 0; x < width; x++) {
                            if (image.getRGB(x, 12) == RED) red++;
                            if (image.getRGB(x, 12) == CREAM) cream++;
                        }
                        assertTrue(red > width / 3 && cream > width / 4 && red > cream, red + " " + cream);
                    }
                }
            } finally {
                Theme.applyAppearance(dark);
                Messages.apply(hebrew);
            }
        });
    }
}
