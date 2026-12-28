package view;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.Icon;
import model.ShopItem;

/**
 * The pixel scenery of the shop, drawn by code. The numbers are the places on the approved design, a page of
 * 1500 x 940 whose first 46 rows are the header of the game. {@code t} is the time of {@link ShopMotion} in seconds.
 */
final class ShopArt {
    static final Color INK = new Color(0x0e1228), CREAM = new Color(0xfff4dc), GOLD = new Color(0xffd66b);
    private static final Color WOOD_LIGHT = new Color(0xc98e54), WOOD_DARK = new Color(0x7e4e2a);
    private static final Color RED = new Color(0xe61a33), RED_FOLD = new Color(0xb01228), CREAM_FOLD = new Color(0xe3cfa6);
    /** Where the sign and the player selector end in the front of the shop. */
    static final int SIGN_BOTTOM = 82;

    private ShopArt() {}

    // Keep the original tier colours for the post-purchase sparks.
    static Color[] sparks(ShopItem item) {
        return switch (item) {
            case EARS, HAT -> new Color[]{new Color(0x6fe0a4), Color.WHITE, GOLD, new Color(0x46b98a)};
            case STARS, CAPE -> new Color[]{new Color(0xff9fd2), Color.WHITE, GOLD, new Color(0xf59acb)};
            case ARMOUR, CROWN -> new Color[]{new Color(0xffd24f), Color.WHITE, GOLD, new Color(0xffd98a)};
        };
    }

    // the blue of the panels: the approved design in Day Mode, the same page at night in Dark Mode
    static Color panel() { return new Color(Theme.isDarkMode() ? 0x122b57 : 0x1f5fae); }
    static Color panelEdge() { return new Color(Theme.isDarkMode() ? 0x4c7ab8 : 0x7db8f5); }
    static Color tile() { return new Color(Theme.isDarkMode() ? 0x0a1c40 : 0x143f82); }
    static Color soft() { return new Color(Theme.isDarkMode() ? 0xb9cae6 : 0xd6e8ff); }

    /** A sharp block. Without smoothing no line shows between two blocks in a scaled picture; the sign is turned. */
    private static void box(Graphics2D g, double x, double y, double w, double h, Color color) {
        g.setColor(color);
        Object smooth = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
        if (g.getTransform().getShearX() == 0) g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g.fillRect((int) Math.round(x), (int) Math.round(y), (int) Math.round(w), (int) Math.round(h));
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, smooth);
    }

    static void round(Graphics2D g, double x, double y, double w, double h, double arc, Color fill, Color edge, double line) {
        var shape = new RoundRectangle2D.Double(x, y, w, h, arc, arc);
        if (fill != null) { g.setColor(fill); g.fill(shape); }
        if (edge != null) { g.setColor(edge); g.setStroke(new BasicStroke((float) line)); g.draw(shape); }
    }

    static Color shade(double alpha) { return new Color(6, 14, 40, (int) Math.round(alpha * 255)); }

    static void paw(Graphics2D g, double x, double y, double size, Color color) {
        g.setColor(color);
        double[][] pads = {{0, .2, .6, .5}, {-.36, -.1, .2, .28}, {-.14, -.32, .21, .3}, {.14, -.32, .21, .3}, {.36, -.1, .2, .28}};
        for (double[] pad : pads)
            g.fill(new Ellipse2D.Double(x + (pad[0] - pad[2] / 2) * size, y + (pad[1] - pad[3] / 2) * size, pad[2] * size, pad[3] * size));
    }

    static Icon pawIcon(int size) {
        return new Icon() {
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
                Graphics2D g = MenuStyle.smooth(graphics);
                paw(g, x + size / 2.0, y + size / 2.0, size, GOLD);
                g.dispose();
            }
        };
    }

    private static void twinkle(Graphics2D g, double x, double y, double size, Color color) {
        double thin = Math.max(1, Math.round(size / 3));
        g.setColor(color);
        g.fill(new Rectangle2D.Double(x - thin / 2, y - size, thin, 2 * size));
        g.fill(new Rectangle2D.Double(x - size, y - thin / 2, 2 * size, thin));
        g.setColor(Color.WHITE);
        g.fill(new Rectangle2D.Double(x - thin, y - thin, 2 * thin, 2 * thin));
    }

    /** The savanna of the game with passing clouds behind the shop. It is kept until the clouds are a step further. */
    static final class Backdrop {
        private static final double STEPS = 7;                      // the clouds pass seven pixels in a second
        private BufferedImage picture;
        private List<Object> shown;

        void paint(Graphics2D g, int w, int h, double t) {
            double scale = Math.max(1, g.getTransform().getScaleX()), step = Math.floor(t * STEPS);
            int wide = (int) Math.ceil(w * scale), high = (int) Math.ceil(h * scale);
            List<Object> wanted = List.of(wide, high, step, Theme.isDarkMode(), Theme.isDeluxe(), Theme.isSunset());
            if (!wanted.equals(shown)) {
                if (picture == null || picture.getWidth() != wide || picture.getHeight() != high)
                    picture = new BufferedImage(wide, high, BufferedImage.TYPE_INT_RGB);
                Graphics2D into = picture.createGraphics();
                into.scale(scale, scale);
                Savanna.paint(into, w, h, step / STEPS * 1.6);
                into.setColor(Theme.isDarkMode() ? new Color(3, 20, 52, 233) : new Color(20, 63, 142, 202));
                into.fillRect(0, 0, w + 1, h + 1);
                into.dispose();
                shown = wanted;
            }
            g.drawImage(picture, AffineTransform.getScaleInstance(1 / scale, 1 / scale), null);
        }
    }

    /** The height of the small awning in art pixels, with its outline. */
    static final int AWNING = 9;

    /** A small awning of red and cream stripes; {@code p} is the size of one art pixel. */
    static void awning(Graphics2D g, int left, int top, int p, int stripes, int stripe) {
        int wide = stripe * p;
        box(g, left - p, top - p, stripes * wide + 2 * p, 6 * p, INK);
        for (int i = 0; i < stripes; i++) {
            int x = left + i * wide;
            boolean red = i % 2 == 0;
            Color cloth = red ? RED : CREAM, fold = red ? RED_FOLD : CREAM_FOLD;
            box(g, x - p, top + 5 * p, wide + 2 * p, p, INK);
            box(g, x, top + 6 * p, wide, p, INK);
            box(g, x + p, top + 7 * p, wide - 2 * p, p, INK);
            box(g, x, top, wide, 5 * p, cloth);
            box(g, x, top, wide, p, Theme.blend(cloth, Color.WHITE, .35f));
            box(g, x, top + 4 * p, wide, 2 * p, fold);
            box(g, x + p, top + 6 * p, wide - 2 * p, p, fold);
        }
    }

    private static final String[] SMALL_CROWN = {"G..G..G", "GG.G.GG", "GGGGGGG", "GGRGRGG", "ggggggg"};
    private static final String[] SMALL_HAT = {"...111....", "..11111...", "..RRRRR...", "1111111111"};
    /** A very small crown or hat with a dark outline; x and y are its middle and {@code p} is one art pixel. */
    static void miniature(Graphics2D g, ShopItem item, int x, int y, int p) {
        String[] art = item == ShopItem.CROWN ? SMALL_CROWN : SMALL_HAT;
        int left = x - art[0].length() * p / 2, top = y - art.length * p / 2;
        for (boolean outline : new boolean[]{true, false}) for (int row = 0; row < art.length; row++)
            for (int col = 0; col < art[row].length(); col++) {
                char letter = art[row].charAt(col);
                if (letter == '.') continue;
                int px = left + col * p, py = top + row * p;
                if (outline) {
                    box(g, px - p, py, 3 * p, p, INK);
                    box(g, px, py - p, p, 3 * p, INK);
                } else box(g, px, py, p, p, letter == 'G' ? new Color(0xffc428) : letter == 'R' ? RED : HeroCosmetics.color(letter));
            }
    }

    /** The awning over the whole width and the wooden sign in its middle. */
    static void front(Graphics2D graphics, int w, double t, String title) {
        Graphics2D g = MenuStyle.smooth(graphics);
        int stripes=Math.max(9,w/84);
        double step=(double)w/stripes;
        for (int i=0;i<stripes;i++) {
            double x=i*step;
            Color cloth=i%2==0 ? RED : CREAM, fold=i%2==0 ? RED_FOLD : CREAM_FOLD;
            var scallop=new RoundRectangle2D.Double(x,-32,step,103,step*.92,60);
            g.setPaint(new GradientPaint((float)x,0,fold,(float)(x+step*.68),0,cloth,true));
            g.fill(scallop);
            g.setColor(GOLD);
            g.setStroke(new BasicStroke(1.5f));
            g.draw(scallop);
            box(g,x,41,step,4,shade(.2));
        }
        box(g,0,0,w,3,shade(.32));
        g.translate(w / 2.0, 0);
        g.rotate(Math.sin(t * 1.5) * .006);
        for (int rope : new int[]{-150, 146}) {
            box(g, rope, 0, 5, 20, INK);
            box(g, rope + 1, 0, 3, 20, new Color(0xd9b27a));
        }
        round(g,-267,6,534,72,54,INK,GOLD,3);
        round(g,-261,11,522,62,48,WOOD_DARK,CREAM,2);
        round(g,-255,15,510,54,44,new Color(0x522815),WOOD_LIGHT,2);
        for (int side:new int[]{-1,1}) paw(g,side*223,42,31,GOLD);
        Font font=new Font(Font.SERIF,Font.BOLD,40);
        if (font.canDisplayUpTo(title)!=-1) font=GameTitle.font(40);
        double width=font.getStringBounds(title,g.getFontRenderContext()).getWidth();
        if (width>388) {
            font=font.deriveFont((float)(font.getSize2D()*388/width));
            width=font.getStringBounds(title,g.getFontRenderContext()).getWidth();
        }
        Shape letters = new java.awt.font.TextLayout(title, font, g.getFontRenderContext())
                .getOutline(AffineTransform.getTranslateInstance(-width / 2, 60));
        g.setColor(new Color(0x3a1f10));
        g.setStroke(new BasicStroke(9, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(letters);
        g.translate(0, -3);
        g.setColor(CREAM);
        g.fill(letters);
        g.dispose();
    }

    /** A shared gold frame with a second fine edge and four star studs. */
    static void frame(Graphics2D g,int x,int y,int w,int h,boolean selected) {
        round(g,x,y,w,h,26,panel(),new Color(0x824815),6);
        round(g,x,y,w,h,26,null,selected?Color.WHITE:GOLD,3);
        round(g,x+5,y+5,w-10,h-10,19,null,new Color(0xd29445),1);
        for (int dx:new int[]{12,w-12}) for (int dy:new int[]{12,h-12})
            twinkle(g,x+dx,y+dy,7,CREAM);
    }

    static void stage(Graphics2D graphics,int w,int h,ShopItem item,ShopMotion motion) {
        if (w<=0 || h<=0) return;
        var g=MenuStyle.smooth(graphics);
        double t=motion.now(), hover=motion.hovered(item);
        double hop=Math.sin(hover*Math.PI)*h*.045;
        g.setPaint(new RadialGradientPaint(w/2f,h/2f,Math.max(w,h)*.55f,
                new float[]{0,1},new Color[]{Theme.isDarkMode()?new Color(0x204783):new Color(0x478ace),panel()}));
        g.fillRect(0,0,w,h);
        for (int k=0;k<12;k++) {
            double phase=motion.still()?0:Math.sin(t*2+k);
            int row=k/2;
            twinkle(g,w*(k%2==0?.10:.90),h*(row+.5)/6,3+phase,new Color(255,222,152,95));
        }
        g.setColor(shade(.32));
        g.fill(new Ellipse2D.Double(w*.23,h*.91,w*.54,h*.07));
        ShopSprites.character(g,item,w*.5,h*.49-hop,w*.97,h*.97);
        g.dispose();
    }

    static void portrait(Graphics2D graphics,int w,int h,ShopItem look) {
        var g=MenuStyle.smooth(graphics);
        double s=Math.min(w-10,h-8),x=w*.5,y=h*.5;
        for (int side:new int[]{-1,1}) {
            var sprig=(Graphics2D)g.create();
            sprig.translate(x+side*s*.48,y+s*.21);
            sprig.scale(side,1);
            sprig.setColor(GOLD);
            for (int i=0;i<4;i++) {
                sprig.rotate(-.31);
                sprig.fill(new Ellipse2D.Double(0,-4,42-i*5,9));
            }
            sprig.dispose();
        }
        var circle=new Ellipse2D.Double(x-s/2,y-s/2,s,s);
        g.setColor(tile());
        g.fill(circle);
        g.setColor(GOLD);
        g.setStroke(new BasicStroke(5));
        g.draw(circle);
        g.clip(circle);
        if (look==null) BoardPanel.paintHero(g,ShopSprites.LANCER,Theme.player(model.PlayerColor.RED),x,y+s*.2,s,false);
        else {
            double offset=s*switch(look) {
                case HAT -> .28;
                case STARS -> .25;
                case ARMOUR -> .06;
                default -> .41;
            };
            ShopSprites.character(g,look,x,y+offset,s*2.2,s*2.2);
        }
        g.dispose();
    }

    static void room(Graphics2D graphics,int w,int h,ShopItem look,ShopMotion motion,Font speech) {
        if (w<=0 || h<=0) return;
        var g=MenuStyle.smooth(graphics);
        double size=Math.min(w*.84,h*.86),x=w*.5,y=h*.53;
        g.setColor(new Color(0x70142b));
        g.fill(new Ellipse2D.Double(x-size*.49,y+size*.31,size*.98,size*.20));
        g.setColor(GOLD);
        g.setStroke(new BasicStroke(3));
        g.draw(new Ellipse2D.Double(x-size*.49,y+size*.31,size*.98,size*.20));
        double turn=motion.dressing();
        ShopItem shown=turn<.5 ? motion.lookBefore() : look;
        y-=Math.sin(turn*Math.PI)*size*.08;
        if (shown==null) BoardPanel.paintHero(g,ShopSprites.LANCER,Theme.player(model.PlayerColor.RED),
                x,y,size*.77,!motion.still() && motion.now()%4<.14);
        else ShopSprites.character(g,shown,x,y,size,size);
        if (motion.words()!=null) speech(g,motion,w,8,speech);
        g.dispose();
    }

    private static void speech(Graphics2D graphics, ShopMotion motion, double wide, double y, Font font) {
        var g = (Graphics2D) graphics.create();
        String words=motion.words();
        if (words==null) { g.dispose(); return; }
        while (font.getSize()>9 && g.getFontMetrics(font).stringWidth(words)+46>wide)
            font=font.deriveFont(font.getSize2D()-1);
        g.setFont(font);
        var metrics = g.getFontMetrics();
        double width = metrics.stringWidth(words) + 30, height = Math.max(36, metrics.getHeight() + 14);
        double x = Math.max(8, Math.min(62, wide - width - 8)), grow = motion.wordsShown();
        double foot = y + height;
        g.translate(122, foot);
        g.scale(grow, grow);
        g.translate(-122, -foot);
        box(g, 106, foot - 3, 20, 14, INK);
        box(g, 110, foot - 6, 12, 13, CREAM);
        round(g, x, y, width, height, 16, CREAM, INK, 4);
        box(g, 110, foot - 6, 12, 8, CREAM);
        g.setColor(INK);
        g.drawString(words, (float) (x + 15), (float) (y + (height - metrics.getHeight()) / 2 + metrics.getAscent()));
        g.dispose();
    }

    /** A number between 0 and 1 that is always the same for the same n. */
    static double noise(double n) {
        double value = Math.sin(n * 127.1) * 43758.5;
        return value - Math.floor(value);
    }
}
