package view;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static view.Theme.Tone.*;

/**
 * The background of the game: a savanna in shades of blue, drawn in smooth lines. Dark Mode shows the
 * same place at night, and in the match against the cheetah the sky is orange (see Theme.isSunset).
 * The 2 vs 2 match has a scenery of its own (see SunsetScene). The picture is drawn by code in canvas units and in the pixels of the screen,
 * so it is sharp at every size. The clouds are painted on top of it, because on the main menu they move.
 */
final class Savanna {
    private static final int W = 320, H = 180, GROUND = 148;
    /** Clouds as x, y and width on the small canvas. They stay above the sun, the hills and the trees. */
    private static final int[][] CLOUDS = {{20, 30, 46}, {34, 26, 24}, {120, 22, 34}, {214, 36, 40}, {226, 32, 20}};
    private static final int CLOUD_TOP = 17, CLOUD_BOTTOM = 40;

    /** The colours of one picture, from the sky down to the grass. */
    private record Colors(int[] sky, int halo, int sun, int cloud, int farHills, int hills, int tree, int treeLight,
                          int farTree, int farTreeLight, int ground, int grass, int soil) {}
    private static final Colors DAY = new Colors(new int[]{0x123F8C, 0x2A6CC4, 0x68AEEE, 0xC2E6FF}, 0xCFEAFF, 0xF6FCFF,
            0x8FC3F5, 0x3F7FCA, 0x2860A8, 0x0F2F66, 0x1C4788, 0x1B4A8C, 0x2C62AC, 0x3B7CC6, 0x7AB4EE, 0x235A9F);
    private static final Colors NIGHT = new Colors(new int[]{0x060C1E, 0x0C1A3A, 0x14305E, 0x24508C}, 0x5F86B8, 0xDCE9FA,
            0x1F3A66, 0x142C52, 0x0F2242, 0x050C1C, 0x0C1C38, 0x0A1730, 0x13294C, 0x10233F, 0x24436E, 0x0A1830);
    private static final Colors SUNSET = new Colors(new int[]{0xF4693C, 0xFA8C48, 0xFDB65C, 0xFFDB80}, 0xFFD772, 0xFFEDAA,
            0xFFCB90, 0xDD7038, 0xB5502B, 0x6B2A1B, 0x8A3B22, 0x8E3C22, 0xA54B2A, 0xDFA03A, 0xEDB94E, 0xB9782A);
    private static final Colors DUSK = new Colors(new int[]{0x2A1030, 0x5A1E3A, 0x9A3A34, 0xD9683A}, 0xE8833C, 0xFFC266,
            0xA8503F, 0x5C2430, 0x3E1824, 0x17080E, 0x2C121A, 0x2C101A, 0x401922, 0x3A1C18, 0x5C2E1E, 0x240F0E);

    private static final Colors PRIDE = new Colors(new int[]{0x24123E, 0x7E2A50, 0xE0633C, 0xFFC868}, 0xFFC46A, 0xFFF0B4,
            0xC8587A, 0xB5503F, 0x7A3346, 0x230F22, 0x43203A, 0x4A2038, 0x6E3444, 0x4A2234, 0xC9743F, 0x2A1226);

    /** The last pictures in screen pixels: a page and a dialog above it can be painted without drawing them again. */
    private static final Map<List<Object>, BufferedImage> READY = new LinkedHashMap<>(8, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<List<Object>, BufferedImage> eldest) { return size() > 4; }
    };

    /** A time of day that a picture can ask for, whatever the look of the game is. */
    enum Time {
        MORNING(DAY, false), MIDNIGHT(NIGHT, true), EVENING(SUNSET, false), LATE(DUSK, true), PRIDE_LAND(PRIDE, false);

        /** The evening of the 2 vs 2 mode; in Dark Mode it is night there too. */
        static Time deluxe() { return Theme.isDarkMode() ? MIDNIGHT : PRIDE_LAND; }

        private final Colors colors;
        private final boolean dark;

        Time(Colors colors, boolean dark) {
            this.colors = colors;
            this.dark = dark;
        }
    }

    private Savanna() {}

    /** The usual picture at one time of day; its ground starts at {@link #ground}. */
    static void paint(Graphics2D g, int width, int height, double drift, Time time) {
        if (width <= 0 || height <= 0) return;
        double unit = scene(g, width, height, time.colors, time.dark);
        clouds(g, width, height, unit, drift, time.colors);
    }

    /** Where the ground starts in a picture of this size. */
    static double ground(int width, int height) { return height - (H - GROUND) * unit(width, height); }

    /** The whole picture, for the main menu and the match. {@code drift} moves the clouds, in canvas pixels. */
    static void paint(Graphics2D g, int width, int height, double drift) {
        if (width <= 0 || height <= 0) return;
        double unit = scene(g, width, height, colors(), Theme.isDarkMode());
        clouds(g, width, height, unit, drift, colors());
    }

    /** Everything but the clouds. Returns the page pixels in one canvas pixel. */
    private static double scene(Graphics2D g, int width, int height, Colors colors, boolean night) {
        double scale = Math.max(1, g.getTransform().getScaleX());
        int w = (int) Math.ceil(width * scale), h = (int) Math.ceil(height * scale);
        BufferedImage picture = READY.computeIfAbsent(List.of(w, h, colors), key -> enlarge(w, h, colors, night));
        g.drawImage(picture, 0, 0, width, height, null);
        return unit(width, height);
    }

    private static void clouds(Graphics2D g, int width, int height, double unit, double drift, Colors colors) {
        double left = (width - W * unit) / 2, top = height - H * unit;
        Color color = new Color(colors.cloud());
        Graphics2D d = MenuStyle.smooth(g);
        for (int[] cloud : CLOUDS) {
            double x = left + ((cloud[0] + drift + 60) % (W + 120) - 60) * unit, y = top + cloud[1] * unit, w = cloud[2] * unit, h = 4.6 * unit;
            KeptPicture.paintMoving(d, x, y - h, w, h * 1.6, List.of("cloud", w, h, color), picture -> cloud(picture, w, h, color));
        }
        d.dispose();
    }

    /** One cloud, flat below and round above; its lower part starts at {@code h}. */
    private static void cloud(Graphics2D g, double w, double h, Color color) {
        java.awt.geom.Area puff = new java.awt.geom.Area(new RoundRectangle2D.Double(0, h, w, h * .55, h * .55, h * .55));
        for (double[] part : new double[][]{{.12, .30, .9}, {.30, .36, 1.35}, {.55, .30, 1.1}, {.74, .20, .7}})
            puff.add(new java.awt.geom.Area(new Ellipse2D.Double(part[0] * w, h * (1.5 - part[2] * .62), part[1] * w * .9, h * part[2] * .9)));
        puff.intersect(new java.awt.geom.Area(new Rectangle2D.Double(-1, 0, w + 2, h * 1.55)));
        g.setPaint(new GradientPaint(0, (float) (h * .5), Theme.blend(color, Color.WHITE, .35f), 0, (float) (h * 1.55), color));
        g.fill(puff);
    }

    /** Under a page with text: the same picture behind a light veil, so every line stays easy to read. */
    static void paintVeiled(Graphics2D g, int width, int height) { paintVeiled(g, width, height, 0); }

    static void paintVeiled(Graphics2D g, int width, int height, double drift) {
        paint(g, width, height, drift);
        g.setPaint(new GradientPaint(0, 0, veil(PAGE_TOP.color()), 0, height, veil(PAGE_BOTTOM.color())));
        g.fillRect(0, 0, width, height);
    }

    /** The part of a page in which the clouds move. */
    static Rectangle cloudArea(int width, int height) {
        double unit = unit(width, height), top = height - H * unit;
        return new Rectangle(0, (int) Math.floor(top + CLOUD_TOP * unit) - 1, width,
                (int) Math.ceil((CLOUD_BOTTOM - CLOUD_TOP) * unit) + 3);
    }

    private static Color veil(Color c) { return new Color(c.getRed(), c.getGreen(), c.getBlue(), 222); }
    private static Colors colors() {
        boolean night = Theme.isDarkMode();
        return Theme.isSunset() ? night ? DUSK : SUNSET : night ? NIGHT : DAY;
    }
    /** Page pixels in one canvas pixel: the picture covers the page and stands on its lower edge. */
    private static double unit(int width, int height) { return Math.max(width / (double) W, height / (double) H); }

    private static BufferedImage enlarge(int width, int height, Colors colors, boolean night) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        double unit = unit(width, height);
        g.translate((width - W * unit) / 2, height - H * unit);
        g.scale(unit, unit);
        draw(g, colors, night);
        g.dispose();
        return image;
    }

    /** Draws the place in canvas units, so it has the full detail of the screen at every size. */
    private static void draw(Graphics2D g, Colors c, boolean night) {
        java.util.Random random = new java.util.Random(7);                 // always the same picture
        int horizon = 135;
        Color[] sky = java.util.Arrays.stream(c.sky()).mapToObj(Color::new).toArray(Color[]::new);
        g.setPaint(new LinearGradientPaint(0, 0, 0, horizon, new float[]{0, .33f, .67f, 1}, sky));
        g.fill(new Rectangle(-2, -400, W + 4, H + 400));
        if (night) for (int i = 0; i < 130; i++) {
            double r = .16 + random.nextDouble() * .34;
            g.setColor(clear(i % 5 == 0 ? 0xFFE9B0 : 0xB9CBEC, 90 + random.nextInt(150)));
            g.fill(new Ellipse2D.Double(random.nextDouble() * W, random.nextDouble() * 90, 2 * r, 2 * r));
        }
        g.setPaint(new RadialGradientPaint(150, 88, 74, new float[]{0, .36f, 1},
                new Color[]{clear(c.halo(), 215), clear(c.halo(), 150), clear(c.halo(), 0)}));
        g.fill(new Ellipse2D.Double(76, 14, 148, 148));
        g.setPaint(new RadialGradientPaint(143, 80, 40, new float[]{0, 1},
                new Color[]{new Color(c.sun()), Theme.blend(new Color(c.sun()), new Color(c.halo()), .55f)}));
        g.fill(new Ellipse2D.Double(124, 62, 52, 52));
        if (night) for (double[] spot : new double[][]{{138, 78, 6}, {155, 92, 8}, {160, 74, 4}, {141, 98, 4.5}}) {
            g.setColor(clear(c.halo(), 70));
            g.fill(new Ellipse2D.Double(spot[0] - spot[2], spot[1] - spot[2], 2 * spot[2], 2 * spot[2]));
        }
        hills(g, x -> 116 - 8 * (.6 * Math.sin(x * .028 + 2) + .4 * Math.sin(x * .0644 + 4)), c.farHills(), c.sky()[3]);
        tree(g, 246, 114, .34, Theme.blend(new Color(c.farHills()), new Color(c.farTree()), .45f), new Color(c.farHills()), 5);
        tree(g, 96, 122, .28, Theme.blend(new Color(c.farHills()), new Color(c.farTree()), .45f), new Color(c.farHills()), 6);
        hills(g, x -> 128 - 6 * (.6 * Math.sin(x * .04 + .5) + .4 * Math.sin(x * .092 + 1)), c.hills(), c.farHills());
        tree(g, 192, 140, .8, new Color(c.farTree()), new Color(c.farTreeLight()), 2);
        grass(g, random, 1.6, 4, Theme.blend(new Color(c.grass()), new Color(c.hills()), .45f));
        g.setPaint(new GradientPaint(0, GROUND, Theme.blend(new Color(c.ground()), new Color(c.grass()), .35f), 0, H, Theme.blend(new Color(c.ground()), new Color(c.soil()), .75f)));
        g.fill(new Rectangle(-2, GROUND, W + 4, H - GROUND + 2));
        tree(g, 40, 146.6, 1.5, new Color(c.tree()), new Color(c.treeLight()), 1);
        tree(g, 292, 146.4, 1.9, new Color(c.tree()), new Color(c.treeLight()), 3);
        grass(g, random, .8, 3, new Color(c.grass()));
        for (int i = 0; i < 330; i++) {                                     // tufts, larger to the front
            double y = GROUND + 4 + random.nextDouble() * (H - GROUND - 4), near = .5 + (y - GROUND) / 32, x = random.nextDouble() * W;
            g.setColor(clear(random.nextBoolean() ? c.grass() : c.soil(), 150));
            for (int blade = -1; blade <= 1; blade++) blade(g, x + blade * .5 * near, y, near * (1.6 + random.nextDouble()), blade * .7 * near, .26 * near);
        }
    }

    private static Color clear(int color, int alpha) { return new Color(color >> 16 & 255, color >> 8 & 255, color & 255, alpha); }

    private static void grass(Graphics2D g, java.util.Random random, double least, double more, Color color) {
        g.setColor(color);
        for (int i = 0; i * .55 < W; i++) blade(g, i * .55, GROUND + .6, least + random.nextDouble() * more, random.nextDouble() * 1.6 - .8, .34);
    }

    private static void blade(Graphics2D g, double x, double y, double high, double lean, double half) {
        Path2D blade = new Path2D.Double();
        blade.moveTo(x - half, y);
        blade.quadTo(x - half * .4, y - high * .6, x + lean, y - high);
        blade.quadTo(x + half, y - high * .5, x + half, y);
        g.fill(blade);
    }

    private static void hills(Graphics2D g, java.util.function.DoubleUnaryOperator height, int color, int mist) {
        Path2D hill = new Path2D.Double();
        hill.moveTo(-2, H);
        for (int i = -4; i <= 2 * W + 4; i++) hill.lineTo(i / 2., height.applyAsDouble(i / 2.));
        hill.lineTo(W + 2, H);
        g.setPaint(new GradientPaint(0, 108, Theme.blend(new Color(color), new Color(mist), .22f), 0, 146, new Color(color)));
        g.fill(hill);
    }

    /** An acacia: a bent trunk, branches and a flat crown of many leaves with light on top. */
    private static void tree(Graphics2D g, double x, double foot, double size, Color dark, Color light, int seed) {
        java.util.Random random = new java.util.Random(seed);
        Graphics2D d = (Graphics2D) g.create();
        d.translate(x, foot);
        d.scale(size, size);
        d.setColor(dark);
        Path2D trunk = new Path2D.Double();
        trunk.moveTo(-2.6, 1);
        trunk.curveTo(-1, -5, -1.6, -10, -1.5, -15);
        trunk.lineTo(-.2, -21);
        trunk.lineTo(.5, -21);
        trunk.lineTo(1.4, -15);
        trunk.curveTo(.9, -10, 1.5, -5, 3, 1);
        d.fill(trunk);
        double[][] tips = {{-17, -28}, {-8, -31}, {3, -33}, {12, -30}, {19, -26}};
        for (double[] tip : tips) {
            d.setStroke(new BasicStroke(1.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            d.draw(new CubicCurve2D.Double(0, -14 - Math.abs(tip[0]) * .1, tip[0] * .3, -21, tip[0] * .7, tip[1] + 6, tip[0], tip[1]));
        }
        for (int pass = 0; pass < 2; pass++) {
            d.setColor(pass == 0 ? dark : Theme.blend(dark, light, .75f));
            random.setSeed(seed);
            for (double[] tip : tips) for (int i = 0; i < 26; i++) {
                double cx = tip[0] + random.nextGaussian() * 4.2, cy = tip[1] - 1 + random.nextGaussian() * 1.3;
                double rx = 1.6 + random.nextDouble() * 3, ry = .8 + random.nextDouble() * 1.1;
                if (pass == 0) d.fill(new Ellipse2D.Double(cx - rx, cy - ry, 2 * rx, 2 * ry));
                else if (cy < tip[1] - 1.4) d.fill(new Ellipse2D.Double(cx - rx * .6, cy - ry, rx * 1.1, ry * .8));
            }
        }
        d.dispose();
    }
}
