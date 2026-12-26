package view;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Map;
import java.util.Random;

import model.PlayerColor;

import static view.Theme.Tone.*;

/**
 * The story of the cheetah, played behind the buttons of the main menu. A bird steals the crown that the cheetah
 * guards, the cheetah blames the heroes and chases them, also behind the panel of the menu, and they run Home. It is
 * drawn by code in the pixel style of the game; it is only a picture and takes no clicks or keys.
 */
final class CheetahStory {
    /** One scene: its time of day, how long it lasts, and its line. */
    private record Scene(Savanna.Time time, int length, String line) {}
    private static final Scene[] SCENES = {
            new Scene(Savanna.Time.MORNING, 4200, "The cheetah guarded the King's golden crown."),
            new Scene(Savanna.Time.MIDNIGHT, 6000, "One night, the crown disappeared!"),
            new Scene(Savanna.Time.EVENING, 4200, "The cheetah thought the heroes took it."),
            new Scene(Savanna.Time.EVENING, 9700, "So it chased them everywhere!"),
            new Scene(Savanna.Time.LATE, 6300, "Bring all the heroes Home together and show it the truth!")};
    private static final int BLEND = 500, FADE = 800;
    static final int LENGTH = start(SCENES.length);
    /** In the night: the bird takes the crown, and the cheetah wakes up. */
    static final int GRAB = 2100, WAKE = 3900;
    /** Places in units: the free part shows WIDE of them, beginning with FROM. y is counted from the feet, up is negative. */
    private static final double FROM = 58, WIDE = 252, GUARD = 95, STAND = 150, CASTLE = 195, DOOR = CASTLE + 53, CHEETAH = 63, DOT = 1.5;
    /** How long the cheetah and the heroes need for one way across the picture. */
    private static final int RUN = 3200;
    private static final PlayerColor[] TEAM = {PlayerColor.RED, PlayerColor.GREEN, PlayerColor.BLUE, PlayerColor.YELLOW};

    private CheetahStory() {}

    /** When a scene starts, in milliseconds; the scene after the last one is the end of the story. */
    static int start(int scene) {
        int at = 0;
        for (int i = 0; i < scene; i++) at += SCENES[i].length;
        return at;
    }

    private static int sceneAt(long age) {
        int scene = 0;
        while (scene < SCENES.length - 1 && age >= start(scene + 1)) scene++;
        return scene;
    }

    /** How much of the story is seen: it comes out of the usual menu and goes back into it. */
    static double seen(long age) { return Math.min(part(age, 0, BLEND), 1 - part(age, LENGTH - FADE, FADE)); }

    /**
     * The picture {@code age} milliseconds after the start, over the usual background of the page.
     * @param free the part of the page beside the panel of the menu; its lower edge is that of the page
     * @param line the height of the line of text, which stands at the foot of the free part
     */
    static void paint(Graphics2D g, int width, int height, Rectangle free, int line, double drift, long age) {
        int scene = sceneAt(age);
        long own = age - start(scene);
        double seen = seen(age);
        Composite before = g.getComposite();
        if (scene > 0 && own < BLEND) {
            paintScene(g, width, height, free, drift, scene - 1, SCENES[scene - 1].length + own);
            seen = own / (double) BLEND;
        }
        g.setComposite(AlphaComposite.SrcOver.derive((float) seen));
        paintScene(g, width, height, free, drift, scene, own);
        g.setComposite(AlphaComposite.SrcOver.derive((float) seen(age)));
        words(g, Messages.get(SCENES[scene].line), free, line, part(own, 150, 400));
        g.setComposite(before);
    }

    /** The line of the scene in a small frame at the foot of the free part. */
    private static void words(Graphics2D g, String text, Rectangle free, int height, double shown) {
        Font font = GameTitle.font(height * .56);
        double wide = g.getFontMetrics(font).stringWidth(text), room = free.width - 60;
        if (wide > room) font = font.deriveFont((float) (font.getSize2D() * room / wide));
        FontMetrics metrics = g.getFontMetrics(font);
        int width = metrics.stringWidth(text) + 44, x = free.x + (free.width - width) / 2, y = free.y + free.height - height - 18;
        UiKit.frame(g, x, y, width, height, 18, 3, BUTTON_EDGE.color(), BUTTON.color());
        g.setFont(font);
        g.setColor(CheetahMedal.faint(ON_BUTTON.color(), (int) (255 * shown)));
        g.drawString(text, x + 22, y + (height - metrics.getHeight()) / 2 + metrics.getAscent());
    }

    private static double part(long age, int from, int time) { return Math.max(0, Math.min(1, (age - from) / (double) time)); }
    /** From 0 to 1, slow at both ends. */
    private static double glide(long age, int from, int time) {
        double at = part(age, from, time);
        return at * at * (3 - 2 * at);
    }

    private static void paintScene(Graphics2D graphics, int width, int height, Rectangle free, double drift, int scene, long age) {
        Savanna.paint(graphics, width, height, drift, SCENES[scene].time);
        double unit = Math.min(free.width / WIDE, height / 200.0);
        double left = free.x + (free.width - WIDE * unit) / 2 - FROM * unit;
        Graphics2D g = (Graphics2D) graphics.create();
        g.translate(Math.round(left), 0);
        Stage stage = new Stage(g, unit, Savanna.ground(width, height) + 11 * unit, -left / unit, (width - left) / unit);
        switch (scene) {
            case 0 -> day(stage, age);
            case 1 -> night(stage, age);
            case 2 -> blame(stage, age);
            case 3 -> chase(stage, age);
            default -> home(stage, age);
        }
        g.dispose();
    }

    private static void day(Stage stage, long age) {
        stage.castle(Sprites.CASTLE_DAY);
        stage.sprite(Sprites.PEDESTAL, STAND, 0);
        stage.sprite(Sprites.CROWN, STAND, -17);
        for (int i = 0; i < 6; i++) {                              // the gold glitters
            long own = (age + i * 370L) % 1400;
            if (own < 500) stage.spark(STAND + new int[]{-12, 9, -4, 14, -15, 3}[i], new int[]{-30, -38, -41, -24, -20, -22}[i], own < 160 || own > 340 ? 1 : 2);
        }
        double x = stage.left - 40 + (GUARD - stage.left + 40) * part(age, 0, 2300);
        if (age < 2300) stage.walking(x, age, 140);
        else stage.standing(GUARD, 0);
    }

    private static void night(Stage stage, long age) {
        stage.castle(Sprites.CASTLE_NIGHT);
        stage.sprite(Sprites.PEDESTAL, STAND, 0);
        if (age < WAKE) stage.asleep(GUARD);
        else stage.standing(GUARD, 9 * Math.abs(Math.sin(Math.PI * part(age, WAKE, 700) * 2)) * (1 - part(age, WAKE, 700) * .5));
        if (age < WAKE) for (int i = 0; i < 3; i++) {
            long own = (age + i * 700L) % 2100;
            stage.sprite(own < 1000 ? Sprites.SMALL_Z : Sprites.BIG_Z, GUARD + 26 + own * .007 + 2 * Math.sin(own * .005), -46 - own * .013);
        } else if (age > WAKE + 100) stage.sprite(Sprites.SURPRISE, GUARD + 17, -52);
        // The bird comes down to the crown, takes it and flies away with it over the castle.
        double down = glide(age, 600, GRAB - 600), up = part(age, GRAB + 150, 2200);
        double x = stage.left - 30 + (STAND - stage.left + 30) * down + (stage.right - STAND + 40) * up * (.4 + .6 * up), y = -118 + 84 * Math.sin(down * Math.PI / 2) - 95 * up;
        stage.sprite(Sprites.CROWN, age < GRAB ? STAND : x, age < GRAB ? -17 : y + 17);
        if (age >= 600 && up < 1) stage.sprite(age / 130 % 2 == 0 ? Sprites.BIRD_UP : Sprites.BIRD_DOWN, x - 10, y + 7);
    }

    private static void blame(Stage stage, long age) {
        stage.standing(92, 0);
        for (int i = 0; i < TEAM.length; i++) {
            double way = part(age, 100 + i * 120, 1200), hop = way > 0 && way < 1 ? Math.abs(Math.sin(age * .012 + i)) * 4 : 0;
            stage.hero(i, 206 + i * 28 + 150 * (1 - way), 1 + hop, 1);
        }
        double thought = CheetahMedal.slowing(part(age, 1500, 400));
        if (thought > 0) stage.thought(thought);
        for (int i = 0; i < 2; i++) if (age > 2200 + i * 300)
            stage.sprite(Sprites.QUESTION, 220 + i * 56, -36 - 2 * Math.abs(Math.sin(age * .004 + i)));
    }

    /** Over the picture from the left, back from the right, and once more: then the cheetah jumps at the last hero and misses. */
    private static void chase(Stage stage, long age) {
        int run = (int) Math.min(2, age / RUN);
        long own = age - (long) run * RUN;
        double way = stage.right - stage.left + 200, lead = stage.left - 20 + way * own / RUN;
        double near = (170 + 129 - (stage.left - 20)) / way * RUN;    // the time when the cheetah is well beside the panel
        double jump = run == 2 ? Math.sin(Math.PI * part(own, (int) near - 325, 650)) : 0;
        boolean back = run == 1;
        for (int i = 0; i < TEAM.length; i++) {
            double x = lead - i * 27, hop = Math.abs(Math.sin(age * .015 + i)) * 5 + (i == TEAM.length - 1 ? 20 * jump : 0);
            stage.dust(back ? stage.left + stage.right - x : x, back, own + i * 90L);
            stage.hero((i + run) % TEAM.length, back ? stage.left + stage.right - x : x, 1 + hop, 1);
        }
        double x = lead - 81 - (run == 2 ? 48 - 14 * jump : 56 - run * 6);
        stage.dust((back ? stage.left + stage.right - x : x) + (back ? 22 : -22), back, own);
        stage.running(back ? stage.left + stage.right - x : x, back, age, 14 * jump);
    }

    private static void home(Stage stage, long age) {
        boolean open = age < 4500;
        stage.castle(open ? Sprites.CASTLE_OPEN : Sprites.CASTLE_NIGHT);
        for (int i = 0; i < TEAM.length; i++) {
            double x = stage.left + 70 - i * 32 + (age - 200) * (DOOR + 26 - stage.left) / 4000, near = Math.max(0, Math.min(1, (x - DOOR + 34) / 34));
            if (x < DOOR + 5) stage.hero(TEAM.length - 1 - i, Math.min(x, DOOR), 1 + 5 * near + Math.abs(Math.sin(age * .013 + i)) * 4 * (1 - near), 1 - Math.max(0, x - DOOR + 5) / 10);
        }
        double x = Math.min(158, stage.left - 40 + Math.max(0, age - 700) * (198 - stage.left) / 3700);
        if (x < 158) stage.walking(x, age, 80);
        else stage.standing(x, 0);
    }

    /** Draws on one scene in units; x is the middle of a thing, y is its lower edge. The page goes from left to right. */
    private record Stage(Graphics2D g, double unit, double floor, double left, double right) {
        void sprite(BufferedImage art, double x, double y) { sprite(art, x, y, DOT); }
        void sprite(BufferedImage art, double x, double y, double dot) {
            double wide = art.getWidth() * dot * unit, high = art.getHeight() * dot * unit;
            Object before = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(art, (int) Math.round(x * unit - wide / 2), (int) Math.round(floor + y * unit - high),
                    (int) Math.round(wide), (int) Math.round(high), null);
            if (before != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, before);
        }
        void castle(BufferedImage art) { sprite(art, CASTLE + 53, -4, 1); }
        void spark(double x, double y, double size) {
            g.setColor(new Color(0xFFF6C8));
            for (int i = 0; i < 2; i++) {
                double w = (i == 0 ? 3 * size : size) * .8, h = (i == 0 ? size : 3 * size) * .8;
                g.fillRect((int) ((x - w / 2) * unit), (int) (floor + (y - h / 2) * unit), (int) Math.ceil(w * unit), (int) Math.ceil(h * unit));
            }
        }
        private double middle(double jump) { return floor - (CHEETAH * .315 + jump) * unit; }
        void standing(double x, double jump) { CheetahArt.paint(g, x * unit, middle(jump), CHEETAH * unit); }
        void asleep(double x) { CheetahArt.paintAsleep(g, x * unit, middle(0), CHEETAH * unit); }
        void walking(double x, long age, int step) {
            CheetahArt.paintWalking(g, x * unit, middle(Math.abs(Math.sin(age * .011))), CHEETAH * unit, (int) (age / step));
        }
        void running(double x, boolean back, long age, double jump) {
            Graphics2D d = (Graphics2D) g.create();
            d.translate(x * unit, 0);
            if (back) d.scale(-1, 1);
            CheetahArt.paintWalking(d, 0, middle(jump + 2 * Math.abs(Math.sin(age * .016))), CHEETAH * unit, (int) (age / 65));
            d.dispose();
        }
        /** Three puffs behind somebody who runs. */
        void dust(double x, boolean back, long age) {
            for (int i = 0; i < 3; i++) {
                double old = (age + i * 110L) % 330 / 330.0, size = 2 + 3 * old, behind = 7 + 15 * old;
                g.setColor(CheetahMedal.faint(new Color(0xFFE9B8), (int) (200 * (1 - old))));
                g.fillRect((int) ((x + (back ? behind : -behind) - size / 2) * unit), (int) (floor - (1 + 5 * old) * unit - size * unit / 2),
                        (int) Math.ceil(size * unit), (int) Math.ceil(size * unit));
            }
        }
        void hero(int who, double x, double up, double seen) { hero(who, x, up, seen, 18.6); }
        void hero(int who, double x, double up, double seen, double size) {
            double scale = Math.max(g.getTransform().getScaleX(), 1e-6);
            BoardPanel.HeroScale art = BoardPanel.heroScale(size * unit * 1.3 / 38 * scale);
            int rows = art.compact() ? BoardPanel.SMALL_ROWS : BoardPanel.BIG_ROWS;
            Composite before = g.getComposite();
            if (seen < 1) g.setComposite(AlphaComposite.SrcOver.derive((float) Math.max(0, seen)));
            BoardPanel.paintHero(g, who, Theme.player(TEAM[who]), x * unit, floor - up * unit - (rows * .45 + 1) * art.pixel() / scale, size * unit, false);
            g.setComposite(before);
        }
        /** The cheetah thinks of a hero with the crown; {@code grown} goes from 0 to 1. */
        void thought(double grown) {
            for (Color color : new Color[]{new Color(0x3A1A0C), new Color(0xFFF7E2)}) {
                double edge = color.getRed() < 128 ? 1.3 : 0;
                g.setColor(color);
                bubble(113, -54, 7, 7, edge, 7);
                bubble(123, -66, 11, 11, edge, 11);
                bubble(158, -101, 80 * grown, 52 * grown, edge, 24);
            }
            if (grown < 1) return;
            hero(0, 142, 80, 1, 23);
            sprite(Sprites.CROWN, 175, -94);
        }
        private void bubble(double x, double y, double w, double h, double edge, double arc) {
            g.fill(new RoundRectangle2D.Double((x - w / 2 - edge) * unit, floor + (y - h / 2 - edge) * unit,
                    (w + 2 * edge) * unit, (h + 2 * edge) * unit, (arc + 2 * edge) * unit, (arc + 2 * edge) * unit));
        }
    }

    /** The things of the story, dot by dot. */
    private static final class Sprites {
        private static final int INK = 0x0E1228;
        private static final Map<Character, Integer> COLORS = Map.ofEntries(Map.entry('k', INK), Map.entry('G', 0xFFC933),
                Map.entry('g', 0xD9921A), Map.entry('L', 0xFFF0A8), Map.entry('r', 0xE51A34), Map.entry('R', 0xA01226),
                Map.entry('b', 0x1E6FF0), Map.entry('n', 0x05966A), Map.entry('w', 0xF4F8FF), Map.entry('d', 0x34466F),
                Map.entry('m', 0x5B78B4), Map.entry('s', 0xB9C3D6), Map.entry('t', 0x8492AD));
        static final BufferedImage CROWN = art("""
                ..k.....k.....k..
                .kLk...kLk...kLk.
                .kGk...kGk...kGk.
                .kGGk.kGGGk.kGGk.
                .kGGGkGGGGGkGGGk.
                .kGLGGGGGGGGGGGk.
                .kGLGGrGGbGGnGGk.
                .kGLGGrGGbGGnGGk.
                .kGGGGGGGGGGGGGk.
                .kgggggggggggggk.
                ..kkkkkkkkkkkkk..""");
        static final BufferedImage PEDESTAL = art("""
                ..kkkkkkkkkkkkkkkkk..
                .krrrrrrrrrrrrrrrrrk.
                kGrrrrrrrrrrrrrrrrrGk
                .kRRRRRRRRRRRRRRRRRk.
                ..kkkkkkkkkkkkkkkkk..
                ..kssssssssssssstttk.
                ...ksssssssssssttk...
                ...ksssssssssssttk...
                ...ksssssssssssttk...
                ...ksssssssssssttk...
                ...ksssssssssssttk...
                ..kssssssssssssstttk.
                ..kkkkkkkkkkkkkkkkkk.""");
        static final BufferedImage BIRD_UP = art("""
                ..........kkkk........
                ........kkmmmk........
                .......kmmmmk.........
                ......kmmmmk..........
                kkk..kmmmmkkkkk.......
                kddkkkddddddddwkk.....
                .kddddddddddddwkwk....
                ..kkkwwwwwddddddkGGk..
                .....kwwwwwwdddkkkk...
                ......kkkkkkkkk.......
                ......................
                ......................""");
        static final BufferedImage BIRD_DOWN = art("""
                ......................
                ......................
                ......................
                ......................
                kkk.......kkkkk.......
                kddkkkkkkkddddwkk.....
                .kddddddddddddwkwk....
                ..kkkmmmmmddddddkGGk..
                ....kmmmmkwwdddkkkk...
                ...kmmmmkkkkkkk.......
                ..kmmmkk..............
                ..kkkk................""");
        static final BufferedImage SURPRISE = art("""
                .kkk.
                kLGGk
                kLGGk
                kLGGk
                kLGGk
                kGGGk
                .kGk.
                .kkk.
                kLGGk
                kGGGk
                .kkk.""");
        static final BufferedImage QUESTION = art("""
                ..kkkkk..
                .kLGGGGk.
                kLGkkkGGk
                kGGk.kGGk
                .kk.kGGk.
                ...kGGk..
                ...kGGk..
                ...kkkk..
                ...kLGk..
                ...kGGk..
                ...kkkk..""");
        static final BufferedImage SMALL_Z = art("""
                www
                .w.
                www""");
        static final BufferedImage BIG_Z = art("""
                wwwww
                ...w.
                ..w..
                .w...
                wwwww""");
        static final BufferedImage CASTLE_DAY = castle(0xB7C4DC, 0x8C9DBD, 0xDCE6F5, 0x2A4F8E, false);
        static final BufferedImage CASTLE_NIGHT = castle(0x3C4B72, 0x2A3658, 0x53658F, 0xFFC85A, false);
        static final BufferedImage CASTLE_OPEN = castle(0x3C4B72, 0x2A3658, 0x53658F, 0xFFC85A, true);

        private static BufferedImage art(String rows) {
            String[] lines = rows.split("\n");
            BufferedImage image = new BufferedImage(lines[0].length(), lines.length, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < lines.length; y++) for (int x = 0; x < lines[y].length(); x++) {
                Integer color = COLORS.get(lines[y].charAt(x));
                if (color != null) image.setRGB(x, y, 0xFF000000 | color);
            }
            return image;
        }

        /** The castle of the heroes, their Home: three towers, two walls, a gate and flags. */
        private static BufferedImage castle(int stone, int shade, int light, int window, boolean open) {
            int foot = 90;
            BufferedImage image = new BufferedImage(110, foot, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = image.createGraphics();
            g.translate(2, foot);
            int[][] parts = {{22, 38, 62}, {38, 66, 30}, {0, 52, 22}, {84, 52, 22}};      // x, height and width
            Random random = new Random(4);
            for (int[] part : parts) {
                int x = part[0], high = part[1], wide = part[2];
                box(g, x - 1, -high - 1, wide + 2, high + 1, INK);
                box(g, x, -high, wide, high, stone);
                box(g, x + wide - 4, -high, 4, high, shade);
                box(g, x, -high, 2, high, light);
                for (int tooth = x - 1; tooth + 5 <= x + wide + 1; tooth += 7) {
                    box(g, tooth - 1, -high - 7, 6, 7, INK);
                    box(g, tooth, -high - 6, 4, 6, stone);
                    box(g, tooth, -high - 6, 4, 1, light);
                }
                for (int i = 0; i < wide * high / 90; i++)
                    box(g, x + 3 + random.nextInt(wide - 10), -high + 3 + random.nextInt(high - 6), 4, 1, shade);
            }
            for (int[] at : new int[][]{{8, -39}, {92, -39}, {50, -56}}) {
                box(g, at[0] - 1, at[1], 8, 11, INK);
                box(g, at[0], at[1] + 1, 6, 9, window);
            }
            box(g, 43, -34, 20, 34, INK);
            box(g, 45, -36, 16, 2, INK);
            if (!open) {
                box(g, 45, -32, 16, 32, 0x6B3B1E);
                for (int plank = 48; plank < 61; plank += 4) box(g, plank, -32, 1, 32, 0x4A2712);
                box(g, 57, -15, 2, 2, 0xFFC933);
            } else box(g, 46, -31, 14, 31, 0x8A5A1E);              // light inside: they are expected
            flag(g, 11, -58, 0xE51A34);
            flag(g, 95, -58, 0x1E6FF0);
            flag(g, 53, -72, 0xFFC933);
            g.dispose();
            return image;
        }

        private static void flag(Graphics2D g, int x, int y, int color) {
            box(g, x, y - 16, 1, 16, INK);
            box(g, x + 1, y - 16, 11, 7, INK);
            box(g, x + 1, y - 15, 10, 5, color);
        }

        private static void box(Graphics2D g, int x, int y, int width, int height, int color) {
            g.setColor(new Color(color));
            g.fillRect(x, y, width, height);
        }
    }
}
