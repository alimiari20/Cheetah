package view;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import model.PlayerColor;
import model.ShopItem;

/** The cards, player panel and board share the same transparent character assets. */
final class ShopSprites {
    /** One picture in art pixels, the column of the body's middle and the row under the feet. */
    static final int WIDTH = 56, HEIGHT = 60, BODY = 26, FOOT = 56;
    static final int KNIGHT = 0, WIZARD = 1, ARCHER = 2, LANCER = 3;
    /** Puts the feet of every board hero on the same row when the hero is painted: its middle lies this far below row 30. */
    private static final int[] LIFT = {8, 9, 10, 8};

    private static final Map<List<Object>, BufferedImage> READY = new HashMap<>();

    private ShopSprites() {}

    private static final Map<ShopItem,BufferedImage> SKINS=new EnumMap<>(ShopItem.class);

    private static BufferedImage load(ShopItem item) {
        try (var input=ShopSprites.class.getResourceAsStream("characters/"+item.name()+".png")) {
            if (input==null) throw new java.io.IOException("Missing character "+item);
            return javax.imageio.ImageIO.read(input);
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    // Decode once and retain a small version for the board's frequent repaint cycles.
    private static final Map<ShopItem,BufferedImage> SMALL=new EnumMap<>(ShopItem.class);

    private static synchronized BufferedImage image(ShopItem item,boolean small) {
        var source=SKINS.computeIfAbsent(item,ShopSprites::load);
        if (!small) return source;
        return SMALL.computeIfAbsent(item,key -> {
            var scaled=source.getScaledInstance(128,-1,Image.SCALE_AREA_AVERAGING);
            var icon=new javax.swing.ImageIcon(scaled);
            var result=new BufferedImage(icon.getIconWidth(),icon.getIconHeight(),BufferedImage.TYPE_INT_ARGB);
            var g=result.createGraphics();
            icon.paintIcon(null,g,0,0);
            g.dispose();
            return result;
        });
    }

    static void character(Graphics2D graphics,ShopItem item,double cx,double cy,double width,double height) {
        var image=image(item,width<=128);
        double scale=Math.min(width/image.getWidth(),height/image.getHeight());
        var g=(Graphics2D)graphics.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.translate(cx-image.getWidth()*scale/2,cy-image.getHeight()*scale/2);
        g.scale(scale,scale);
        g.drawImage(image,0,0,null);
        g.dispose();
    }

    static void soldier(Graphics2D graphics,ShopItem item,Color team,double cx,double cy,double diameter) {
        var g=MenuStyle.smooth(graphics);
        g.translate(cx,cy);
        g.scale(diameter,diameter);
        var base=new java.awt.geom.Ellipse2D.Double(-.41,.22,.82,.26);
        g.setColor(team);
        g.fill(base);
        g.setStroke(new BasicStroke(.04f));
        g.setColor(ShopArt.INK);
        g.draw(base);
        g.dispose();
        character(graphics,item,cx,cy-.14*diameter,diameter*1.08,diameter*1.09);
    }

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