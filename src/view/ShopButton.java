package view;

import java.awt.*;
import model.ShopItem;

/** The way into the shop: a button of the main menu under the red and cream awning of the shop. */
final class ShopButton extends MenuStyle.MenuButton {
    /** One art pixel of the awning on the screen, and the width of one stripe in art pixels. */
    private static final int PIXEL = 3, STRIPE = 8;

    ShopButton(Runnable open) {
        super("CHEETAH SHOP", null, false);
        setFont(Theme.font(16, Font.BOLD));
        addActionListener(event -> open.run());
    }

    @Override public Dimension getPreferredSize() {
        Dimension size = super.getPreferredSize();
        return new Dimension(Math.max(300, size.width), Math.max(67, getFontMetrics(getFont()).getHeight() + 46));
    }

    @Override int top() { return ShopArt.AWNING * PIXEL; }

    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = MenuStyle.smooth(graphics);
        int stripes = (getWidth() - 10) / (PIXEL * STRIPE);
        if (stripes % 2 == 0) stripes--;                            // red at both ends
        ShopArt.awning(g, (getWidth() - stripes * PIXEL * STRIPE) / 2, PIXEL + 3, PIXEL, stripes, STRIPE);
        int text = g.getFontMetrics(getFont()).stringWidth(getText()), middle = top() + (getHeight() - top()) / 2;
        ShopArt.miniature(g, ShopItem.CROWN, (getWidth() - text) / 2 - 38, middle, PIXEL);
        ShopArt.miniature(g, ShopItem.HAT, (getWidth() + text) / 2 + 38, middle, PIXEL);
        g.dispose();
    }
}
