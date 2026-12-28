package view;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.Icon;
import model.ShopItem;

/**
 * The pixel scenery of the shop, drawn by code. The numbers are the places on the approved design, a page of
 * 1500 x 940 whose first 46 rows are the header of the game. {@code t} is the time of {@link ShopMotion} in seconds.
 */
final class ShopArt {
    static final Color INK = new Color(0x0e1228), CREAM = new Color(0xfff4dc), GOLD = new Color(0xffd66b);
    private static final Color WOOD = new Color(0xa8703e), WOOD_LIGHT = new Color(0xc98e54), WOOD_DARK = new Color(0x7e4e2a);
    private static final Color RED = new Color(0xe61a33), RED_FOLD = new Color(0xb01228), CREAM_FOLD = new Color(0xe3cfa6);
    private static final Color CLEAR_LAMP = new Color(255, 190, 90, 0);
    /** Where the sign and the player selector end in the front of the shop. */
    static final int SIGN_BOTTOM = 82;

    private ShopArt() {}

    /** Three groups by price: green, pink and gold. */
    private record Tier(int number, Color edge, Color deep, Color mid, Color light) {}
    private static final Tier[] TIERS = {
        new Tier(0, new Color(0x6fe0a4), new Color(0x14624c), new Color(0x1f8a66), new Color(0x46b98a)),
        new Tier(1, new Color(0xff9fd2), new Color(0x8a2460), new Color(0xbf3f86), new Color(0xf59acb)),
        new Tier(2, new Color(0xffd24f), new Color(0x8a4a12), new Color(0xd98a22), new Color(0xffd98a))};

    private static Tier tier(ShopItem item) {
        return TIERS[switch (item) {
            case EARS, HAT -> 0;
            case STARS, CAPE -> 1;
            case ARMOUR, CROWN -> 2;
        }];
    }

    /** The hero that shows a look on its card. */
    private static int model(ShopItem item) {
        return switch (item) {
            case EARS, CAPE -> ShopSprites.LANCER;
            case HAT, ARMOUR -> ShopSprites.KNIGHT;
            case STARS -> ShopSprites.ARCHER;
            case CROWN -> ShopSprites.WIZARD;
        };
    }

    static Color edge(ShopItem item) { return tier(item).edge; }
    static Color[] sparks(ShopItem item) { return new Color[]{tier(item).edge, Color.WHITE, GOLD, tier(item).light}; }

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

    /** Gives a finished picture round corners in the colour of its panel; a round clip would slow every part of it. */
    private static void corners(Graphics2D g, int w, int h, double arc) {
        var outside = new Path2D.Double(Path2D.WIND_EVEN_ODD);
        outside.append(new Rectangle(w, h), false);
        outside.append(new RoundRectangle2D.Double(1, 1, w - 2, h - 2, arc, arc), false);
        g.setColor(panel());
        g.fill(outside);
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
                into.setColor(Theme.isDarkMode() ? new Color(6, 12, 30, 107) : new Color(20, 63, 142, 107));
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
        box(g, 0, 0, w, 6, shade(.5));
        for (int i = 0; i * 60 < w; i++) {
            int x = i * 60;
            boolean red = i % 2 == 0;
            Color cloth = red ? RED : CREAM, fold = red ? RED_FOLD : CREAM_FOLD;
            box(g, x - 2, 0, 64, 48, INK);
            box(g, x + 2, 48, 56, 4, INK);
            box(g, x + 8, 52, 44, 4, INK);
            box(g, x, 0, 60, 42, cloth);
            box(g, x, 0, 60, 5, red ? new Color(0xff6072) : Color.WHITE);
            box(g, x, 36, 60, 8, fold);
            box(g, x + 4, 44, 52, 4, fold);
            box(g, x + 10, 48, 40, 4, fold);
        }
        box(g, 0, 56, w, 8, shade(.22));

        g.translate(w / 2.0, 0);
        g.rotate(Math.sin(t * 1.5) * .006);
        for (int rope : new int[]{-150, 146}) {
            box(g, rope, 0, 5, 20, INK);
            box(g, rope + 1, 0, 3, 20, new Color(0xd9b27a));
        }
        box(g, -204, 16, 408, 66, INK);
        box(g, -208, 20, 416, 58, INK);
        box(g, -200, 20, 400, 58, WOOD);
        box(g, -200, 20, 400, 5, WOOD_LIGHT);
        box(g, -200, 71, 400, 7, WOOD_DARK);
        for (int y : new int[]{38, 55}) box(g, -200, y, 400, 2, new Color(0x8f5c32));
        for (int x : new int[]{-192, 184}) for (int y : new int[]{27, 63}) {
            box(g, x, y, 7, 7, INK);
            box(g, x + 1, y + 1, 5, 5, GOLD);
        }
        Font font = GameTitle.font(44);
        double width = font.getStringBounds(title, g.getFontRenderContext()).getWidth();
        Shape letters = new java.awt.font.TextLayout(title, font, g.getFontRenderContext())
                .getOutline(AffineTransform.getTranslateInstance(-width / 2, 66));
        g.setColor(new Color(0x3a1f10));
        g.setStroke(new BasicStroke(9, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(letters);
        g.translate(0, -3);
        g.setColor(CREAM);
        g.fill(letters);
        g.dispose();
    }

    /** A hero that breathes and blinks; x is the middle of its body and one art pixel is {@code k} wide. */
    private static void hero(Graphics2D graphics, ShopItem look, int who, double x, double foot, double k, double t,
                             int seed, double hop, boolean flip, boolean still) {
        boolean blink = !still && (t + seed * 1.7) % 3.9 < .13;
        int out = !still && Math.sin(t * 2.3 + seed * 1.9) > .1 ? 1 : 0, waist = 43;
        BufferedImage hero = ShopSprites.hero(who, look, blink);
        Graphics2D g = pixels(graphics);
        g.translate(Math.round(x), Math.round(foot - hop));
        if (flip) g.scale(-1, 1);
        g.scale(k, k);
        int left = -ShopSprites.BODY, top = -ShopSprites.FOOT, right = left + ShopSprites.WIDTH;
        g.drawImage(hero, left, top + waist, right, top + ShopSprites.HEIGHT, 0, waist, ShopSprites.WIDTH, ShopSprites.HEIGHT, null);
        g.drawImage(hero, left, top + out, right, top + waist + out, 0, 0, ShopSprites.WIDTH, waist, null);
        g.dispose();
    }

    private static Graphics2D pixels(Graphics2D graphics) {
        var g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        return g;
    }

    /** The picture of a card: a hero on a wooden stand before the turning rays of its group. */
    static void stage(Graphics2D graphics, int w, int h, ShopItem item, ShopMotion motion) {
        double t = motion.now();
        boolean still = motion.still();
        Tier tier = tier(item);
        Graphics2D g = MenuStyle.smooth(graphics);
        g.clipRect(0, 0, w, h);
        double unit = Math.min(w / 304.0, h / 250.0), wide = w / unit, high = h / unit;
        g.scale(unit, unit);
        box(g, 0, 0, Math.ceil(wide), Math.ceil(high), tier.deep);
        double mx = wide / 2, my = 128 + (high - 250) / 2, reach = Math.max(260, Math.hypot(wide, high));
        double turn = t * (tier.number == 2 ? .22 : .1);
        g.setColor(tier.mid);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);    // pixel art, and faster
        for (int i = 0; i < 10; i++) {
            double angle = i / 10.0 * 2 * Math.PI + turn;
            var ray = new Path2D.Double();
            ray.moveTo(mx, my);
            ray.lineTo(mx + Math.cos(angle - .17) * reach, my + Math.sin(angle - .17) * reach);
            ray.lineTo(mx + Math.cos(angle + .17) * reach, my + Math.sin(angle + .17) * reach);
            g.fill(ray);
        }
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        for (int radius : new int[]{96, 80}) for (int y = -radius; y < radius; y += 8) {
            double half = Math.round(Math.sqrt(radius * radius - (y + 4) * (y + 4)) / 8) * 8;
            box(g, mx - half, my + y, 2 * half, 8, radius == 96 ? tier.mid : tier.light);
        }
        double floor = high - 24;
        box(g, mx - 104, floor - 8, 208, 34, INK);
        box(g, mx - 100, floor - 4, 200, 9, WOOD_LIGHT);
        box(g, mx - 100, floor + 5, 200, 24, WOOD);
        box(g, mx - 100, floor + 5, 200, 4, WOOD_DARK);

        double look = motion.hovered(item);
        double hop = look > 0 && look < 1 ? Math.sin(look * Math.PI) * 20 : 0;
        int who = model(item), seed = item.ordinal() + 2;
        hero(g, item, who, mx - (who == ShopSprites.ARCHER || who == ShopSprites.WIZARD ? 4 : 2), floor + 2, 4.5, t, seed,
                hop, look > .3 && look < .75, still);
        if (!still) for (int k = 0; k < (tier.number + 1) * 2; k++) {
            double phase = (t * .55 + noise(item.ordinal() * 9 + k)) % 1, place = noise(item.ordinal() * 5 + k * 3);
            if (phase < .5) twinkle(g, k % 2 == 1 ? 20 + place * 46 : wide - 20 - place * 46,
                    24 + noise(item.ordinal() + k * 11) * 150, Math.sin(phase * 2 * Math.PI) * 9 + 1, tier.edge);
        }
        if (look > 0 && look < 1) {
            double x = -90 + look * (wide + 180);
            var shine = new Path2D.Double();
            shine.moveTo(x, 0);
            shine.lineTo(x + 46, 0);
            shine.lineTo(x - 34, high);
            shine.lineTo(x - 80, high);
            g.setColor(new Color(255, 255, 255, 71));
            g.fill(shine);
        }
        g.dispose();
        g = MenuStyle.smooth(graphics);
        KeptPicture.paint(g, new Rectangle(w, h), List.of("shop card", panel(), INK), picture -> {
            corners(picture, w, h, 28);
            round(picture, 1.5, 1.5, w - 3, h - 3, 26, null, INK, 3);
        });
        g.dispose();
    }

    private static final Map<Boolean, BufferedImage> VIEWS = new HashMap<>();
    /** What is seen through the window of the room: a part of the savanna of the game. */
    private static BufferedImage view() {
        return VIEWS.computeIfAbsent(Theme.isDarkMode(), dark -> {
            var image = new BufferedImage(240, 208, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            g.translate(-470, -240);
            Savanna.paint(g, 1500, 894, 0, dark ? Savanna.Time.MIDNIGHT : Savanna.Time.MORNING);
            g.dispose();
            return image;
        });
    }

    /**
     * The room with the shopkeeper and the hero of the player. It is designed for 372 x 470; in another shape the
     * wall and the floor go on, and nothing is stretched.
     */
    static void room(Graphics2D graphics, int w, int h, ShopItem look, ShopMotion motion, Font speech) {
        double t = motion.now();
        boolean still = motion.still();
        Graphics2D g = MenuStyle.smooth(graphics);
        g.clipRect(0, 0, w, h);
        double unit = Math.min(w / 372.0, h / 470.0), wide = w / unit, high = h / unit, aside = wide - 372;
        g.scale(unit, unit);
        double floor = high - 92;
        for (int i = 0; i * 30 < wide; i++) {
            box(g, i * 30, 0, 30, floor + 2, new Color(i % 2 == 1 ? 0x86512e : 0x8f5832));
            box(g, i * 30, 0, 2, floor + 2, new Color(0x6a3e22));
        }
        // the window
        int wx = 28, wy = 44;
        box(g, wx - 10, wy - 10, 140, 124, INK);
        box(g, wx - 6, wy - 6, 132, 116, WOOD_LIGHT);
        Graphics2D outside = pixels(g);
        outside.clipRect(wx, wy, 120, 104);
        outside.drawImage(view(), wx, wy, 120, 104, null);
        if (!still) box(outside, wx + t * 5 % 150 - 26, wy + 18, 24, 5, new Color(0xcfe9ff));
        outside.dispose();
        box(g, wx + 57, wy, 6, 104, WOOD_LIGHT);
        box(g, wx, wy + 49, 120, 6, WOOD_LIGHT);
        // the shelf with looks
        double sx = 190 + aside, sy = 128;
        box(g, sx - 4, sy - 2, 170, 14, INK);
        box(g, sx, sy, 162, 8, WOOD_LIGHT);
        box(g, sx + 16, sy + 12, 8, 14, INK);
        box(g, sx + 138, sy + 12, 8, 14, INK);
        onShelf(g, ShopItem.CROWN, 17, 18, 18, sx + 6, sy);
        onShelf(g, ShopItem.HAT, 13, 17, 26, sx + 50, sy);
        onShelf(g, ShopItem.EARS, 14, 16, 24, sx + 110, sy);
        // the lantern
        double lx = 186 + aside / 2, ly = 22, flicker = still ? 1 : 1 + .05 * Math.sin(t * 9) + .04 * Math.sin(t * 23);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(lx, ly + 34), (float) (210 * flicker), new float[]{0, .35f, 1},
                new Color[]{new Color(255, 214, 107, 158), new Color(255, 190, 90, 51), CLEAR_LAMP}));
        g.fill(new Rectangle2D.Double(0, 0, wide, high));
        box(g, lx - 2, 0, 4, ly + 12, INK);
        box(g, lx - 14, ly + 10, 28, 6, INK);
        box(g, lx - 18, ly + 16, 36, 34, INK);
        box(g, lx - 12, ly + 20, 24, 26, new Color(0xffe9a8));
        box(g, lx - 6, ly + 27, 12, 16, new Color(0xffb52e));
        box(g, lx - 14, ly + 50, 28, 6, INK);
        // the floor and the rug
        for (int i = 0; i < 5; i++) box(g, 0, floor + i * 20, Math.ceil(wide), 20, new Color(i % 2 == 1 ? 0x5c3a5e : 0x66426a));
        box(g, 0, floor, Math.ceil(wide), 4, INK);
        box(g, 188 + aside, floor + 26, 170, 8, INK);
        box(g, 180 + aside, floor + 34, 186, 34, INK);
        box(g, 188 + aside, floor + 30, 170, 40, RED);
        box(g, 184 + aside, floor + 36, 178, 28, RED);
        box(g, 198 + aside, floor + 38, 150, 4, GOLD);
        box(g, 198 + aside, floor + 58, 150, 4, GOLD);
        // the shopkeeper behind the counter
        double lift = motion.jump() + (still ? 0 : Math.round(1 + Math.sin(t * 2)) * 2), size = 36 * 5.4, tall = 27 * 5.4;
        double cx = 4 + size / 2, cy = floor - 118 - lift + tall * .55;
        if (!still && t % 4.3 < .14) CheetahArt.paintAsleep(g, cx, cy, size);
        else CheetahArt.paint(g, cx, cy, size);
        double top = floor - 22;
        box(g, -6, top - 14, 190, 18, INK);
        box(g, -6, top - 10, 186, 10, WOOD_LIGHT);
        box(g, -6, top + 4, 178, 66, INK);
        box(g, -6, top + 4, 174, 62, WOOD);
        for (int i = 0; i < 6; i++) box(g, 22 + i * 28, top + 4, 3, 62, WOOD_DARK);
        box(g, 60, top + 16, 48, 38, INK);
        box(g, 64, top + 20, 40, 30, new Color(0x143f82));
        paw(g, 84, top + 36, 26, GOLD);
        // the hero of the player
        double dressing = motion.dressing(), hx = 262 + aside;
        boolean turning = dressing > 0 && dressing < 1;
        hero(g, turning && dressing < .5 ? motion.lookBefore() : look, ShopSprites.LANCER, hx, floor + 50, 5, t, 1,
                turning ? Math.sin(dressing * Math.PI) * 34 : 0, turning && (int) (dressing * 8) % 2 == 1, still);
        if (turning) for (int i = 0; i < 12; i++) {
            double angle = i / 12.0 * 2 * Math.PI + dressing * 5, away = 30 + dressing * 95;
            twinkle(g, hx + Math.cos(angle) * away, floor - 70 + Math.sin(angle) * away * 1.05, (1 - dressing) * 15 + 2,
                    i % 2 == 1 ? GOLD : Color.WHITE);
        }
        // dust in the light of the lamp
        if (!still) for (int i = 0; i < 9; i++) {
            double phase = (t * .05 + noise(i)) % 1;
            g.setColor(new Color(255, 236, 180, (int) (140 * Math.max(0, Math.sin(phase * Math.PI)))));
            g.fill(new Rectangle2D.Double(110 + aside / 2 + noise(i + 20) * 230 + Math.sin(t + i) * 9, 330 - phase * 280, 4, 4));
        }
        if (motion.words() != null) speech(g, motion, wide, floor - 172, speech);
        g.dispose();
        g = MenuStyle.smooth(graphics);
        KeptPicture.paint(g, new Rectangle(w, h), List.of("shop room", panel(), INK), picture -> {
            corners(picture, w, h, 32);
            round(picture, 2.5, 2.5, w - 5, h - 5, 29, null, INK, 5);
            round(picture, 1, 1, w - 2, h - 2, 32, null, new Color(0x8fd4ff), 2);
        });
        g.dispose();
    }

    private static void onShelf(Graphics2D graphics, ShopItem item, int x, int y, int width, double left, double shelf) {
        Graphics2D g = pixels(graphics);
        g.drawImage(ShopSprites.hero(ShopSprites.KNIGHT, item, false).getSubimage(x, y, width, 9),
                (int) Math.round(left), (int) shelf - 18, width * 2, 18, null);
        g.dispose();
    }

    /** What the shopkeeper says. A long sentence starts further left, so that it stays inside the room. */
    private static void speech(Graphics2D graphics, ShopMotion motion, double wide, double y, Font font) {
        var g = (Graphics2D) graphics.create();
        g.setFont(font);
        var metrics = g.getFontMetrics();
        double width = metrics.stringWidth(motion.words()) + 30, height = Math.max(36, metrics.getHeight() + 14);
        y -= height - 36;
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
        g.drawString(motion.words(), (float) (x + 15), (float) (y + (height - metrics.getHeight()) / 2 + metrics.getAscent()));
        g.dispose();
    }

    /** A number between 0 and 1 that is always the same for the same n. */
    static double noise(double n) {
        double value = Math.sin(n * 127.1) * 43758.5;
        return value - Math.floor(value);
    }
}
