package view;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import model.PlayerColor;
import model.ShopItem;

/**
 * The heroes of the shop as small pictures. They are painted by the board, with the looks of {@link HeroCosmetics},
 * so a player gets exactly what the card shows.
 */
final class ShopSprites {
    /** One picture in art pixels, the column of the body's middle and the row under the feet. */
    static final int WIDTH = 56, HEIGHT = 60, BODY = 26, FOOT = 56;
    static final int KNIGHT = 0, WIZARD = 1, ARCHER = 2, LANCER = 3;
    /** Puts the feet of every board hero on the same row when the hero is painted: its middle lies this far below row 30. */
    private static final int[] LIFT = {8, 9, 10, 8};

    private static final Map<List<Object>, BufferedImage> READY = new HashMap<>();

    private ShopSprites() {}

    /** The hero in the shop's red outfit, one image pixel for one art pixel. A null look is the original hero. */
    static BufferedImage hero(int hero, ShopItem look, boolean blink) {
        Color outfit = Theme.player(PlayerColor.RED);                   // follows the chosen colour profile
        return READY.computeIfAbsent(Arrays.asList(hero, look, blink, outfit), key -> draw(hero, look, blink, outfit));
    }

    private static BufferedImage draw(int hero, ShopItem look, boolean blink, Color outfit) {
        var image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        // 30: the size without scaling
        BoardPanel.paintHero(g, hero, outfit, BODY, 30 + LIFT[hero], 30, blink, true, 1, look);
        g.dispose();
        return image;
    }
}