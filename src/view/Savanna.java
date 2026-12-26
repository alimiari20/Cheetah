package view;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

import static view.Theme.Tone.*;

/**
 * The background of the game: a savanna in shades of blue, drawn as pixel art like the heroes. Dark Mode shows the
 * same place at night, and in the match against the cheetah the sky is orange (see Theme.isSunset).
 * The 2 vs 2 match has a deeper blue sky with heavy clouds (see Theme.isDeluxe). The picture is drawn by code on a small canvas and enlarged to cover the page, so
 * the pixels stay sharp. The clouds are painted on top of it, because on the main menu they move.
 */
final class Savanna {
    private static final int W = 320, H = 180, GROUND = 148;
    /** Clouds as x, y and width on the small canvas. They stay above the sun, the hills and the trees. */
    private static final int[][] CLOUDS = {{20, 30, 46}, {34, 26, 24}, {120, 22, 34}, {214, 36, 40}, {226, 32, 20}};
    private static final int CLOUD_TOP = 22, CLOUD_BOTTOM = 39;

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

    private static final Colors ROYAL = new Colors(new int[]{0x0B2560, 0x164089, 0x3470BE, 0x86B9EC}, 0xE8D28E, 0xFFEDB4,
            0x3A74BC, 0x1F4F98, 0x153B78, 0x061634, 0x0F2C5E, 0x0E2A5C, 0x173F80, 0x1A4688, 0x3A78C2, 0x0E2C62);
    private static final Colors ROYAL_NIGHT = new Colors(new int[]{0x02050F, 0x060F26, 0x0C1D44, 0x173364}, 0x6A6040, 0xF6DC98,
            0x122A54, 0x0C1E42, 0x081632, 0x01030A, 0x050D20, 0x040B1C, 0x08152E, 0x061126, 0x14305E, 0x030917);
    /** The heavy clouds as x, y and size on the small canvas. Day Mode shows the first ones, Dark Mode all of them. */
    private static final double[][] HEAVY_CLOUDS = {{4, 39, 1.1}, {34, 56, .8}, {190, 30, .9}, {212, 58, 1.1}, {90, 18, 1},
            {262, 24, 1}, {-10, 74, 1.2}, {30, 24, .75}, {24, 90, 1.1}, {184, 74, .9}, {218, 42, .8}, {200, 95, 1.2},
            {140, 26, .9}, {290, 60, 1.1}, {48, 72, .8}, {-8, 50, .8}, {232, 82, .8}, {186, 48, .8}};
    private static final int DAY_CLOUDS = 6;
    /** One heavy cloud of size 1: x, y, width and height of its pieces. */
    private static final int[][] CLOUD_PIECES = {{8, 0, 12, 4}, {22, 2, 9, 4}, {4, 3, 32, 5}, {0, 7, 42, 4}};

    /** The last pictures in screen pixels: a page and a dialog above it can be painted without drawing them again. */
    private static final Map<List<Object>, BufferedImage> READY = new LinkedHashMap<>(8, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<List<Object>, BufferedImage> eldest) { return size() > 3; }
    };

    /** A time of day that a picture can ask for, whatever the look of the game is. */
    enum Time {
        MORNING(DAY, false), MIDNIGHT(NIGHT, true), EVENING(SUNSET, false), LATE(DUSK, true);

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
        if (Theme.isDeluxe()) heavyClouds(g, (width - W * unit) / 2, height - H * unit, unit, drift);
        else clouds(g, width, height, unit, drift, colors());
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
        g.setColor(new Color(colors.cloud()));
        for (int[] cloud : CLOUDS) {
            double x = (cloud[0] + drift + 60) % (W + 120) - 60;           // out on one side, in again on the other
            g.fillRect((int) Math.round(left + x * unit), (int) Math.round(top + cloud[1] * unit),
                    (int) Math.round(cloud[2] * unit), (int) Math.round(3 * unit));
        }
    }

    /** Clouds with a light upper edge and a dark foot. */
    private static void heavyClouds(Graphics2D g, double left, double top, double unit, double drift) {
        boolean night = Theme.isDarkMode();
        Color edge = new Color(night ? 0x2F4F86 : 0xB4D6F8), body = new Color(night ? 0x1C3768 : 0x7BB0E6);
        Color foot = new Color(night ? 0x112449 : 0x4A84C8);
        for (int i = 0; i < (night ? HEAVY_CLOUDS.length : DAY_CLOUDS); i++) {
            double x = HEAVY_CLOUDS[i][0] + drift, y = HEAVY_CLOUDS[i][1], size = HEAVY_CLOUDS[i][2];
            for (int inset = 0; inset < 2; inset++) {
                g.setColor(inset == 0 ? edge : body);
                for (int[] piece : CLOUD_PIECES)
                    block(g, left, top, unit, Math.round(x + piece[0] * size) + inset, Math.round(y + piece[1] * size) + inset,
                            Math.round(piece[2] * size) - inset, Math.round(piece[3] * size));
            }
            g.setColor(foot);
            block(g, left, top, unit, Math.round(x) + 2, Math.round(y + 11 * size), Math.round(39 * size), 1);
        }
    }

    /** Fills canvas pixels on the page, without gaps between neighbours. */
    private static void block(Graphics2D g, double left, double top, double unit, long x, long y, long w, long h) {
        int fromX = (int) Math.round(left + x * unit), fromY = (int) Math.round(top + y * unit);
        g.fillRect(fromX, fromY, (int) Math.round(left + (x + w) * unit) - fromX, (int) Math.round(top + (y + h) * unit) - fromY);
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
        if (Theme.isDeluxe()) return night ? ROYAL_NIGHT : ROYAL;
        return Theme.isSunset() ? night ? DUSK : SUNSET : night ? NIGHT : DAY;
    }
    /** Page pixels in one canvas pixel: the picture covers the page and stands on its lower edge. */
    private static double unit(int width, int height) { return Math.max(width / (double) W, height / (double) H); }

    private static BufferedImage enlarge(int width, int height, Colors colors, boolean night) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        double unit = unit(width, height);
        int w = (int) Math.ceil(W * unit), h = (int) Math.ceil(H * unit);
        g.drawImage(draw(colors, night), (width - w) / 2, height - h, w, h, null);
        g.dispose();
        return image;
    }

    private static BufferedImage draw(Colors c, boolean night) {
        BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        java.util.Random random = new java.util.Random(7);                 // always the same picture
        int bands = 22, horizon = 135;
        for (int i = 0; i < bands; i++) {
            double at = i / (bands - 1.0) * (c.sky().length - 1);
            int from = Math.min(c.sky().length - 2, (int) at);
            g.setColor(Theme.blend(new Color(c.sky()[from]), new Color(c.sky()[from + 1]), (float) (at - from)));
            g.fillRect(0, i * horizon / bands, W, horizon / bands + 2);
        }
        if (night) for (int i = 0; i < 70; i++) {
            g.setColor(new Color(i % 5 == 0 ? 0xFFE9B0 : 0x9DB4DC));
            g.fillRect(random.nextInt(W), random.nextInt(84), 1, 1);
        }
        disc(g, 150, 88, 30, c.halo());
        disc(g, 150, 88, 26, c.sun());
        hills(g, x -> (int) Math.round(116 - 8 * (.6 * Math.sin(x * .028 + 2) + .4 * Math.sin(x * .0644 + 4))), c.farHills());
        hills(g, x -> (int) Math.round(128 - 6 * (.6 * Math.sin(x * .04 + .5) + .4 * Math.sin(x * .092 + 1))), c.hills());
        tree(g, 40, 136, 1.5, c.tree(), c.treeLight());
        tree(g, 292, 138, 1.9, c.tree(), c.treeLight());
        tree(g, 192, 132, .8, c.farTree(), c.farTreeLight());
        g.setColor(new Color(c.ground()));
        g.fillRect(0, GROUND, W, H - GROUND);
        g.setColor(new Color(c.grass()));
        g.fillRect(0, GROUND, W, 3);
        for (int x = 0; x < W; x += 2) g.fillRect(x, GROUND - 1 - random.nextInt(3), 1, 4);
        for (int i = 0; i < 200; i++) {
            g.setColor(new Color(random.nextBoolean() ? c.grass() : c.soil()));
            g.fillRect(random.nextInt(W), GROUND + 5 + random.nextInt(H - GROUND - 5), 1, 2);
        }
        g.dispose();
        return image;
    }

    private static void hills(Graphics2D g, IntFunction<Integer> height, int color) {
        g.setColor(new Color(color));
        for (int x = 0; x < W; x++) g.fillRect(x, height.apply(x), 1, H);
    }

    private static void disc(Graphics2D g, int cx, int cy, int radius, int color) {
        g.setColor(new Color(color));
        for (int y = -radius; y <= radius; y++) {
            int half = (int) Math.round(Math.sqrt(radius * radius - y * y + radius * .6));
            g.fillRect(cx - half, cy + y, 2 * half + 1, 1);
        }
    }

    /** An acacia: a trunk, two branches and a flat crown of three pieces. */
    private static void tree(Graphics2D g, int x, int foot, double size, int color, int light) {
        Color dark = new Color(color), bright = new Color(light);
        g.setColor(dark);
        g.fillRect(x - 1, foot - (int) (22 * size), 3 * (int) Math.ceil(size), (int) Math.ceil(22 * size) + 20);
        for (int i = 0; i < 9 * size; i++) {
            g.fillRect(x - i, foot - (int) (15 * size) - i, 2, 2);
            g.fillRect(x + i + 1, foot - (int) (13 * size) - i, 2, 2);
        }
        for (int[] crown : new int[][]{{-20, -26, 28}, {-6, -31, 30}, {2, -24, 20}}) {
            int left = x + (int) Math.round(crown[0] * size), top = foot + (int) Math.round(crown[1] * size);
            int edge = (int) Math.round(3 * size), lift = (int) Math.round(2 * size), wide = (int) Math.round(crown[2] * size);
            g.setColor(dark);
            g.fillRect(left, top, wide, (int) Math.round(5 * size));
            g.fillRect(left + edge, top - lift, wide - 2 * edge, lift + 1);
            g.setColor(bright);
            g.fillRect(left + edge + 1, top - lift, wide - 2 * edge - 2, 1);
        }
    }
}
