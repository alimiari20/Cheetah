package view;

import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.awt.geom.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.IntConsumer;
import javax.swing.*;
import model.PlayerColor;
import view.RulesMap.Mark;
import view.RulesMap.Topic;

/**
 * The map of one mode: a card table in a wooden frame for Ludo x Jackaroo, the savanna at sunset for the cheetah. A road winds from rule to rule, and a hero, or the cheetah, walks along it to the rule that is read
 * now. Every stop is a button, so the map can be used with the keyboard and by a screen reader.
 */
final class RulesTrail extends JPanel {
    static final Color INK = new Color(0x3B2412), ROAD = new Color(0x9C4A1E);
    private static final Color FADED = new Color(0xA67C4A), GOLD = new Color(0xF2C14E);
    private static final int WALK = 650;
    private final List<Stop> stops = new ArrayList<>();
    private final boolean cheetah;
    private final Timer motion = new Timer(25, event -> walk());
    private Path2D road = new Path2D.Double();
    /** Points of the road, close together, and which of them belongs to each stop. */
    private final List<Point2D> points = new ArrayList<>();
    private int[] at = {};
    private double now;
    private double from;
    private int goal;
    private long started;

    RulesTrail(List<Topic> topics, boolean cheetah, IntConsumer chosen) {
        super(null);
        this.cheetah = cheetah;
        setOpaque(false);
        setPreferredSize(new Dimension(700, 480));
        for (int i = 0; i < topics.size(); i++) {
            int index = i;
            Stop stop = new Stop(topics.get(i), cheetah);
            stop.addActionListener(event -> chosen.accept(index));
            stops.add(stop);
            add(stop);
        }
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && !isShowing()) arrive();
        });
        Messages.bind(this, () -> getAccessibleContext().setAccessibleName(TeamBoard.t("Map of the rules", "מפת החוקים")));
    }

    List<Stop> stops() { return stops; }

    /** The traveller goes to this stop. */
    void go(int index) {
        for (int i = 0; i < stops.size(); i++) stops.get(i).choose(i == index);
        goal = index;
        from = now;
        started = System.nanoTime();
        if (at.length == 0 || PlayerMenuPage.still() || !isShowing()) arrive();
        else motion.start();
        repaint();
    }

    private void arrive() {
        motion.stop();
        if (goal < at.length) now = at[goal];
        repaint();
    }

    private void walk() {
        double part = Math.min(1, (System.nanoTime() - started) / 1e6 / WALK);
        now = from + (at[goal] - from) * part * part * (3 - 2 * part);
        if (part >= 1) arrive();
        else repaint();
    }

    // ---- the places

    /** Rows of stops, one to the right and the next one back, a little up and down like a path in the hills. */
    @Override public void doLayout() {
        int count = stops.size(), rows = 3;
        boolean cards = stops.stream().anyMatch(stop -> stop.topic.mark() == Mark.DIE);
        double w = getWidth(), h = getHeight(), side = w * .115, high = h * .15, low = h * (cards ? .145 : .19);
        int first = (count + rows - 1) / rows, before = count - 13;
        List<Integer> sizes = new ArrayList<>();
        if (cards) sizes.addAll(List.of(before - before / 2, before / 2, 7, 6));         // the places, then the 13 cards
        else for (int left = count; left > 0; left -= first) sizes.add(Math.min(first, left));
        points.clear();
        List<Point2D> places = new ArrayList<>();
        for (int row = 0; row < sizes.size(); row++) {
            int size = sizes.get(row);
            for (int i = 0; i < size; i++) {
                double along = size == 1 ? .5 : i / (double) (size - 1);
                if (row % 2 == 1) along = 1 - along;
                double x = side + (w - 2 * side) * (size < 5 ? .06 + along * .86 : along);
                double y = high + (h - high - low) * (sizes.size() == 1 ? .5 : row / (sizes.size() - 1.0));
                y += Math.sin(i * 2.1 + row * 1.7) * h * .028;
                places.add(new Point2D.Double(x, y));
            }
        }
        layRoad(places);
        double unit = Math.min(w / 760, h / 480);
        for (int i = 0; i < count; i++) stops.get(i).put(places.get(i), unit);
        if (!motion.isRunning() && goal < at.length) now = at[goal];
    }

    /** A soft curve through all the places. */
    private void layRoad(List<Point2D> places) {
        road = new Path2D.Double();
        at = new int[places.size()];
        for (int i = 0; i < places.size(); i++) {
            Point2D b = places.get(i);
            if (i == 0) {
                road.moveTo(b.getX(), b.getY());
                points.add(b);
                continue;
            }
            Point2D a = places.get(i - 1), before = places.get(Math.max(0, i - 2)), after = places.get(Math.min(places.size() - 1, i + 1));
            double x1 = a.getX() + (b.getX() - before.getX()) / 5, y1 = a.getY() + (b.getY() - before.getY()) / 5;
            double x2 = b.getX() - (after.getX() - a.getX()) / 5, y2 = b.getY() - (after.getY() - a.getY()) / 5;
            if (Math.abs(b.getY() - a.getY()) > getHeight() * .15) {           // the turn into the next row swings out
                double out = (a.getX() > getWidth() / 2.0 ? 1 : -1) * getWidth() * .1;
                x1 = a.getX() + out;
                x2 = b.getX() + out;
                y1 = a.getY() + (b.getY() - a.getY()) * .2;
                y2 = b.getY() - (b.getY() - a.getY()) * .2;
            }
            var curve = new CubicCurve2D.Double(a.getX(), a.getY(), x1, y1, x2, y2, b.getX(), b.getY());
            road.append(curve, true);
            for (int step = 1; step <= 20; step++) points.add(on(curve, step / 20.0));
            at[i] = points.size() - 1;
        }
    }

    private static Point2D on(CubicCurve2D c, double t) {
        double u = 1 - t, a = u * u * u, b = 3 * u * u * t, d = 3 * u * t * t, e = t * t * t;
        return new Point2D.Double(a * c.getX1() + b * c.getCtrlX1() + d * c.getCtrlX2() + e * c.getX2(),
                a * c.getY1() + b * c.getCtrlY1() + d * c.getCtrlY2() + e * c.getY2());
    }

    /** The way of the cheetah: its paw prints, left and right of the road. */
    private void tracks(Graphics2D g, double unit) {
        g.setColor(new Color(0x5A2A10));
        double since = 0;
        boolean left = false;
        for (int i = 1; i < points.size(); i++) {
            Point2D a = points.get(i - 1), b = points.get(i);
            since += a.distance(b);
            if (since < 19 * unit) continue;
            since = 0;
            left = !left;
            Graphics2D d = (Graphics2D) g.create();
            d.translate(b.getX(), b.getY());
            d.rotate(Math.atan2(b.getY() - a.getY(), b.getX() - a.getX()) + Math.PI / 2);
            d.scale(unit * .36, unit * .36);
            d.translate(left ? -13 : 13, 0);
            pawPrint(d);
            d.dispose();
        }
    }

    private static void pawPrint(Graphics2D g) {
        g.fill(new Ellipse2D.Double(-9, -1, 18, 15));
        for (double[] toe : new double[][]{{-12, -5}, {-4.5, -12}, {4.5, -12}, {12, -5}}) g.fill(new Ellipse2D.Double(toe[0] - 3.8, toe[1] - 5, 7.6, 10));
    }

    // ---- the paper

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = MenuStyle.smooth(graphics);
        paper(g, getWidth(), getHeight(), cheetah);
        double unit = Math.min(getWidth() / 760.0, getHeight() / 480.0);
        if (cheetah) tracks(g, unit);
        else {
            g.setStroke(new BasicStroke((float) (10 * unit), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(0, 0, 0, 45));
            g.draw(road);
            g.setStroke(new BasicStroke((float) (3.8 * unit), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[]{(float) (10 * unit), (float) (9 * unit)}, 0));
            g.setColor(GOLD);
            g.draw(road);
        }
        g.dispose();
    }

    @Override protected void paintChildren(Graphics graphics) {
        super.paintChildren(graphics);
        Graphics2D g = MenuStyle.smooth(graphics);
        traveller(g);
        for (Stop stop : stops) if (stop.near()) bubble(g, stop);
        g.dispose();
    }

    private void traveller(Graphics2D g) {
        if (points.isEmpty()) return;
        double unit = Math.min(getWidth() / 760.0, getHeight() / 480.0);
        int i = (int) Math.min(points.size() - 1, now), j = Math.min(points.size() - 1, i + 1);
        double part = now - i, x = points.get(i).getX() * (1 - part) + points.get(j).getX() * part, y = points.get(i).getY() * (1 - part) + points.get(j).getY() * part;
        double hop = motion.isRunning() ? Math.abs(Math.sin(now * .55)) * 7 * unit : 0;
        x += 30 * unit;
        y += 8 * unit - hop;
        if (cheetah) CheetahArt.paint(g, x + 8 * unit, y, 58 * unit);
        else BoardPanel.paintHero(g, 0, Theme.player(PlayerColor.RED), x, y, 34 * unit, false);
    }

    /** What a stop is about, before it is pressed. */
    private void bubble(Graphics2D g, Stop stop) {
        String title = stop.topic.heading(), text = first(stop.topic.rule());
        Font bold = Theme.font(15, Font.BOLD), plain = Theme.font(13, Font.PLAIN);
        FontMetrics big = g.getFontMetrics(bold), small = g.getFontMetrics(plain);
        int most = Math.min(getWidth() - 40, 330);
        List<String> lines = lines(text, small, most - 28);
        int width = Math.min(most, Math.max(big.stringWidth(title), lines.stream().mapToInt(small::stringWidth).max().orElse(0)) + 28);
        int height = big.getHeight() + lines.size() * small.getHeight() + 20;
        double x = Math.max(6, Math.min(getWidth() - width - 6.0, stop.getX() + stop.getWidth() / 2.0 - width / 2.0)), y = stop.getY() - height - 4;
        if (y < 4) y = stop.getY() + stop.getHeight() + 4;
        UiKit.frame(g, x, y, width, height, 16, 2.5, ROAD, new Color(0xFFF8E6));
        g.setColor(INK);
        g.setFont(bold);
        g.drawString(title, (float) (x + (width - big.stringWidth(title)) / 2.0), (float) (y + 9 + big.getAscent()));
        g.setFont(plain);
        for (int i = 0; i < lines.size(); i++)
            g.drawString(lines.get(i), (float) (x + (width - small.stringWidth(lines.get(i))) / 2.0), (float) (y + 9 + big.getHeight() + i * small.getHeight() + small.getAscent()));
    }

    private static Topic first(List<Topic> topics, Mark mark) {
        return topics.stream().filter(topic -> topic.mark() == mark).findFirst().orElseThrow();
    }

    private static String first(String rule) {
        int end = rule.indexOf("\n\n");
        return end < 0 ? rule : rule.substring(0, end);
    }

    static List<String> lines(String text, FontMetrics letters, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("\\s+")) {
            if (!line.isEmpty() && letters.stringWidth(line + " " + word) > width) {
                lines.add(line.toString());
                line.setLength(0);
            }
            line.append(line.isEmpty() ? "" : " ").append(word);
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }

    /** The sheet with its torn edge, hills, trees and compass; it is drawn once for every size. */
    static void paper(Graphics2D g, int w, int h, boolean cheetah) {
        if (w < 30 || h < 30) return;
        KeptPicture.paint(g, new Rectangle(0, 0, w, h), List.of("rules paper", w, h, cheetah, Theme.isDarkMode()), picture -> {
            Graphics2D d = MenuStyle.smooth(picture);
            if (cheetah) savanna(d, w, h);
            else table(d, w, h);
            d.dispose();
        });
    }

    /** The same paper without a landscape, for a small note. */
    static void plainPaper(Graphics2D g, int w, int h) {
        KeptPicture.paint(g, new Rectangle(0, 0, w, h), List.of("rules note", w, h, Theme.isDarkMode()), picture -> {
            Graphics2D d = MenuStyle.smooth(picture);
            drawPaper(d, w, h);
            d.dispose();
        });
    }

    /** A little piece of the map with a few of its stops. */
    static void sketch(Graphics2D g, int x, int y, int w, int h, boolean cheetah) {
        Graphics2D d = (Graphics2D) g.create();
        d.translate(x, y);
        double unit = Math.min(w / 316.0, h / 118.0);
        var ground = new RoundRectangle2D.Double(0, 0, w, h, 18, 18);
        d.setPaint(cheetah ? new GradientPaint(0, 0, new Color(0xF7A05C), 0, h, new Color(0xF6CC79)) : new GradientPaint(0, 0, new Color(0x2A8A62), 0, h, new Color(0x1B6A4B)));
        d.fill(ground);
        if (cheetah) {
            tree(d, w * .70, h * .36, unit);
            tree(d, w * .24, h * .94, unit * .9);
        } else {
            d.setColor(new Color(255, 236, 170, 60));
            d.fill(suit(0, w * .21, h * .22, 13 * unit));
            d.fill(suit(1, w * .76, h * .80, 13 * unit));
        }
        d.setStroke(new BasicStroke(2.4f));
        d.setColor(cheetah ? new Color(0x7A3E16) : new Color(0x6A3A1C));
        d.draw(ground);
        List<Topic> all = cheetah ? RulesMap.cheetah() : RulesMap.jackaroo();
        List<Topic> topics = cheetah ? all.subList(0, 4) : List.of(first(all, Mark.CASTLE), first(all, Mark.STAR), all.get(all.size() - 1), first(all, Mark.HOME));
        double[][] places = {{.10, .62}, {.36, .34}, {.62, .70}, {.88, .36}};
        Path2D way = new Path2D.Double();
        for (int i = 0; i < places.length; i++) {
            double px = places[i][0] * w, py = places[i][1] * h;
            if (i == 0) way.moveTo(px, py);
            else way.curveTo(px - w * .13, places[i - 1][1] * h, px - w * .13, py, px, py);
        }
        d.setStroke(new BasicStroke((float) (3.4 * unit), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[]{(float) (9 * unit), (float) (8 * unit)}, 0));
        d.setColor(cheetah ? new Color(0x5A2A10) : GOLD);
        d.draw(way);
        for (int i = 0; i < places.length; i++) Stop.token(d, topics.get(i), places[i][0] * w, places[i][1] * h, 24 * unit, false);
        d.dispose();
    }

    private static void drawPaper(Graphics2D g, int w, int h) {
        Random random = new Random(11);
        Path2D edge = tornEdge(w, h, random);
        boolean dark = Theme.isDarkMode();
        g.setColor(new Color(0, 0, 0, 70));
        g.fill(AffineTransform.getTranslateInstance(3, 5).createTransformedShape(edge));
        Color light = new Color(dark ? 0xE6CD98 : 0xF6E3B8), deep = new Color(dark ? 0xC49E62 : 0xDDB97C);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(w / 2.0, h / 2.0), (float) (Math.hypot(w, h) * .56), new float[]{0, .68f, 1}, new Color[]{light, light, deep}));
        g.fill(edge);
        Shape before = g.getClip();
        g.clip(edge);
        for (int i = 0; i < 9; i++) {                                         // old stains
            double r = Math.min(w, h) * (.05 + random.nextDouble() * .12);
            g.setColor(new Color(166, 116, 58, 14 + random.nextInt(14)));
            g.fill(new Ellipse2D.Double(random.nextDouble() * w - r, random.nextDouble() * h - r, 2 * r, 1.6 * r));
        }
        g.setColor(new Color(120, 80, 40, 30));                               // where it was folded
        g.setStroke(new BasicStroke(1.5f));
        for (int i = 1; i < 4; i++) g.draw(new Line2D.Double(w * i / 4.0, 0, w * i / 4.0 + 2, h));
        g.draw(new Line2D.Double(0, h / 2.0, w, h / 2.0 + 2));
        g.setClip(before);
        g.setStroke(new BasicStroke(2.4f));
        g.setColor(new Color(0x8A5A2B));
        g.draw(edge);
    }

    private static Path2D tornEdge(int w, int h, Random random) {
        Path2D edge = new Path2D.Double();
        double tear = Math.min(w, h) * .012 + 1;
        int across = Math.max(8, w / 16), down = Math.max(8, h / 16);
        for (int i = 0; i < 2 * (across + down); i++) {
            double x, y, r = random.nextDouble() * tear;
            if (i < across) { x = 6 + (w - 12.0) * i / across; y = 4 + r; }
            else if (i < across + down) { x = w - 6 - r; y = 4 + (h - 12.0) * (i - across) / down; }
            else if (i < 2 * across + down) { x = w - 6 - (w - 12.0) * (i - across - down) / across; y = h - 8 - r; }
            else { x = 6 + r; y = h - 8 - (h - 12.0) * (i - 2 * across - down) / down; }
            if (i == 0) edge.moveTo(x, y); else edge.lineTo(x, y);
        }
        edge.closePath();
        return edge;
    }

    /** The table for the card players: green felt in a wooden frame with gold corners, and the four suits. */
    private static void table(Graphics2D g, int w, int h) {
        boolean dark = Theme.isDarkMode();
        double frame = Math.min(w, h) * .034 + 5;
        g.setColor(new Color(0, 0, 0, 80));
        g.fill(new RoundRectangle2D.Double(4, 6, w - 6, h - 7, 26, 26));
        g.setPaint(new GradientPaint(0, 0, new Color(dark ? 0x7A4524 : 0x9A5A2E), 0, h, new Color(dark ? 0x4A2614 : 0x6A3A1C)));
        g.fill(new RoundRectangle2D.Double(1, 1, w - 4, h - 6, 26, 26));
        Random random = new Random(5);
        g.setStroke(new BasicStroke(1.2f));
        for (int i = 0; i < 14; i++) {                                        // the grain of the wood
            double y = i < 7 ? 4 + i * frame / 8 : h - 8 - (i - 7) * frame / 8;
            g.setColor(new Color(50, 22, 8, 40 + random.nextInt(40)));
            g.draw(new QuadCurve2D.Double(16, y, w * random.nextDouble(), y + 3 - random.nextDouble() * 6, w - 18, y));
        }
        var felt = new RoundRectangle2D.Double(1 + frame, 1 + frame, w - 4 - 2 * frame, h - 6 - 2 * frame, 14, 14);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(w / 2.0, h / 2.0), (float) (Math.hypot(w, h) * .56), new float[]{0, 1},
                new Color[]{new Color(dark ? 0x1C6A4C : 0x2A8A62), new Color(dark ? 0x0D3B2B : 0x145A40)}));
        g.fill(felt);
        g.setStroke(new BasicStroke(2.4f));
        g.setColor(GOLD);
        g.draw(felt);
        double unit = Math.min(w / 760.0, h / 480.0), big = 24 * unit;
        double[][] places = {{.50, .27}, {.60, .51}, {.36, .51}, {.50, .75}};
        for (int suit = 0; suit < 4; suit++) {
            g.setColor(new Color(255, 236, 170, 46));
            g.fill(suit(suit, places[suit][0] * w, places[suit][1] * h, big));
        }
        double in = 1 + frame / 2 + 1;
        for (double x : new double[]{in, w - 3 - frame / 2 - 1}) for (double y : new double[]{in, h - 5 - frame / 2 - 1}) {
            g.setColor(GOLD);
            g.fill(new Ellipse2D.Double(x - frame * .28, y - frame * .28, frame * .56, frame * .56));
        }
    }

    /** Heart, spade, diamond or club. */
    private static Shape suit(int suit, double x, double y, double r) {
        Path2D shape = new Path2D.Double();
        if (suit == 2) {
            shape.moveTo(0, -1);
            shape.lineTo(.72, 0);
            shape.lineTo(0, 1);
            shape.lineTo(-.72, 0);
            shape.closePath();
        } else if (suit == 3) {
            Area club = new Area(new Ellipse2D.Double(-.45, -1, .9, .9));
            club.add(new Area(new Ellipse2D.Double(-.95, -.25, .9, .9)));
            club.add(new Area(new Ellipse2D.Double(.05, -.25, .9, .9)));
            club.add(stem());
            shape.append(club, false);
        } else {
            shape.moveTo(0, .9);
            shape.curveTo(-1.5, -.15, -.8, -1.15, 0, -.45);
            shape.curveTo(.8, -1.15, 1.5, -.15, 0, .9);
            if (suit == 1) {
                Area spade = new Area(AffineTransform.getScaleInstance(1, -1).createTransformedShape(shape));
                spade.add(stem());
                shape = new Path2D.Double(spade);
            }
        }
        var place = AffineTransform.getTranslateInstance(x, y);
        place.scale(r, r);
        return place.createTransformedShape(shape);
    }

    private static Area stem() {
        Path2D stem = new Path2D.Double();
        stem.moveTo(0, 0);
        stem.lineTo(.36, 1);
        stem.lineTo(-.36, 1);
        stem.closePath();
        return new Area(stem);
    }

    /** The land of the cheetah in the evening. */
    private static void savanna(Graphics2D g, int w, int h) {
        boolean dark = Theme.isDarkMode();
        Random random = new Random(11);
        Path2D edge = tornEdge(w, h, random);
        g.setColor(new Color(0, 0, 0, 70));
        g.fill(AffineTransform.getTranslateInstance(3, 5).createTransformedShape(edge));
        g.setPaint(new LinearGradientPaint(0, 0, 0, h, new float[]{0, .34f, .62f, 1}, new Color[]{new Color(dark ? 0xE58A4E : 0xF7A05C),
                new Color(dark ? 0xEFB468 : 0xFFCB7D), new Color(dark ? 0xE3B263 : 0xF6CC79), new Color(dark ? 0xC48A3C : 0xDDA24C)}));
        g.fill(edge);
        Shape before = g.getClip();
        g.clip(edge);
        double unit = Math.min(w / 760.0, h / 480.0);
        double sun = 62 * unit, x = w * .5, y = h * .34;
        g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y), (float) (sun * 2.4), new float[]{0, .4f, 1},
                new Color[]{new Color(255, 246, 200, 220), new Color(255, 226, 150, 120), new Color(255, 226, 150, 0)}));
        g.fill(new Ellipse2D.Double(x - sun * 2.4, y - sun * 2.4, sun * 4.8, sun * 4.8));
        g.setColor(new Color(255, 243, 196, 210));
        g.fill(new Ellipse2D.Double(x - sun, y - sun, 2 * sun, 2 * sun));
        for (int row = 0; row < 3; row++) {                                   // soft hills, one behind the other
            double high = h * (.44 + row * .19);
            Path2D hill = new Path2D.Double();
            hill.moveTo(0, h);
            hill.lineTo(0, high);
            for (int i = 0; i < 3; i++)
                hill.quadTo(w * (i * 2 + 1) / 6.0, high + (i + row) % 2 * 44 * unit - 26 * unit, w * (i + 1) / 3.0, high);
            hill.lineTo(w, h);
            hill.closePath();
            g.setColor(new Color(196, 116, 48, 34 + row * 8));
            g.fill(hill);
        }
        tree(g, w * .87, h * .335, unit * 1.3);
        tree(g, w * .055, h * .40, unit * 1.1);
        tree(g, w * .33, h * .75, unit * 1.2);
        tree(g, w * .93, h * .93, unit * 1.3);
        tree(g, w * .06, h * .95, unit);
        g.setStroke(new BasicStroke((float) (1.8 * unit), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(140, 82, 26, 120));
        for (int i = 0; i < 70; i++) {
            double gx = random.nextDouble() * w, gy = h * (.46 + random.nextDouble() * .52), size = (4 + random.nextDouble() * 5) * unit;
            g.draw(new Line2D.Double(gx, gy, gx - size * .5, gy - size));
            g.draw(new Line2D.Double(gx, gy, gx + size * .1, gy - size * 1.2));
            g.draw(new Line2D.Double(gx, gy, gx + size * .6, gy - size * .8));
        }
        g.setColor(new Color(66, 34, 12, 150));                               // the spots of its fur along the edge
        for (int i = 0; i < 2 * (w + h) / (30 * unit); i++) {
            double way = i * 30 * unit, in = (12 + random.nextDouble() * 5) * unit, size = (4 + random.nextDouble() * 3.4) * unit;
            double sx = way < w ? way : way < w + h ? w - in : way < 2 * w + h ? 2 * w + h - way : in;
            double sy = way < w ? in : way < w + h ? way - w : way < 2 * w + h ? h - in - 3 : 2.0 * w + 2 * h - way;
            g.fill(new Ellipse2D.Double(sx - size, sy - size * .8, size * 2, size * 1.6));
        }
        g.setClip(before);
        g.setStroke(new BasicStroke(2.4f));
        g.setColor(new Color(0x7A3E16));
        g.draw(edge);
    }


    /** An acacia of the savanna. */
    private static void tree(Graphics2D g, double x, double y, double unit) {
        g.setStroke(new BasicStroke((float) (2.4 * unit), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(FADED);
        g.draw(new Line2D.Double(x, y, x, y - 18 * unit));
        g.draw(new Line2D.Double(x, y - 9 * unit, x + 9 * unit, y - 20 * unit));
        g.setColor(new Color(150, 150, 84, 190));
        g.fill(new Ellipse2D.Double(x - 20 * unit, y - 32 * unit, 42 * unit, 15 * unit));
        g.setColor(new Color(120, 118, 60, 190));
        g.fill(new Ellipse2D.Double(x - 10 * unit, y - 26 * unit, 30 * unit, 9 * unit));
    }



    // ---- the stops

    static final class Stop extends JButton {
        private final Topic topic;
        private final boolean hunt;
        private boolean chosen;
        private double unit = 1;

        Stop(Topic topic, boolean hunt) {
            this.topic = topic;
            this.hunt = hunt;
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getModel().addChangeListener(event -> { if (getParent() != null) getParent().repaint(); });
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent event) { getParent().repaint(); }
                @Override public void focusLost(java.awt.event.FocusEvent event) { getParent().repaint(); }
            });
            Messages.bind(this, () -> {
                getAccessibleContext().setAccessibleName(topic.heading());
                repaint();
            });
        }

        Topic topic() { return topic; }
        boolean near() { return getModel().isRollover(); }
        void choose(boolean chosen) { this.chosen = chosen; }

        void put(Point2D place, double unit) {
            this.unit = unit;
            boolean die = topic.mark() == Mark.DIE;
            int width = (int) Math.round((die ? 62 : 128) * unit), above = (int) Math.round((die ? 28 : 34) * unit);
            int height = above + (int) Math.round((die ? 28 : 36) * unit) + (int) Math.round(die ? 0 : LABEL * unit);
            setBounds((int) Math.round(place.getX() - width / 2.0), (int) Math.round(place.getY()) - above, width, height);
        }

        /** Two lines are never higher than this, whatever the font of the computer, so they end above the next row. */
        private static final double LABEL = 29;

        private Font letters() {
            Font wanted = Theme.font((float) Math.max(10, Math.min(14, 12.5 * unit)), Font.BOLD);
            double height = 2.0 * getFontMetrics(wanted).getHeight(), most = LABEL * unit;
            return height <= most ? wanted : wanted.deriveFont((float) (wanted.getSize2D() * most / height));
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = MenuStyle.smooth(graphics);
            boolean die = topic.mark() == Mark.DIE;
            double x = getWidth() / 2.0, y = (die ? 28 : 34) * unit, r = (die ? 21 : 27) * unit * (near() || hasFocus() ? 1.12 : 1);
            token(g, topic, x, y, r, chosen);
            if (hasFocus()) {
                g.setColor(new Color(0x7FD0FF));
                g.setStroke(new BasicStroke((float) (2.5 * unit)));
                g.draw(new Ellipse2D.Double(x - r - 3 * unit, y - r - 3 * unit, 2 * r + 6 * unit, 2 * r + 6 * unit));
            }
            if (!die) name(g, x, y + 31 * unit);
            g.dispose();
        }

        /** The round or square plate of a stop with its drawing. */
        static void token(Graphics2D g, Topic topic, double x, double y, double r, boolean chosen) {
            boolean die = topic.mark() == Mark.DIE;
            g.setColor(new Color(60, 35, 10, 60));
            g.fill(new Ellipse2D.Double(x - r * .9, y + r * .72, r * 1.8, r * .45));
            g.setColor(chosen ? new Color(0xC2261C) : INK);
            Shape plate = die ? new RoundRectangle2D.Double(x - r * .84, y - r * 1.12, r * 1.68, r * 2.24, r * .4, r * .4) : new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r);
            g.fill(plate);
            double in = chosen ? .82 : .89;
            g.setColor(die ? new Color(0xFFFDF6) : new Color(0xFFF3D0));
            g.fill(new AffineTransform(in, 0, 0, in, x * (1 - in), y * (1 - in)).createTransformedShape(plate));
            Graphics2D d = (Graphics2D) g.create();
            d.translate(x, y);
            d.scale(r / 27, r / 27);
            draw(d, topic);
            d.dispose();
        }

        private void name(Graphics2D g, double x, double y) {
            g.setFont(letters());
            FontMetrics metrics = g.getFontMetrics();
            List<String> lines = lines(topic.heading(), metrics, getWidth());
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                float left = (float) (x - metrics.stringWidth(lines.get(i)) / 2.0), base = (float) (y + i * metrics.getHeight() * .92 + metrics.getAscent());
                g.setColor(hunt ? new Color(0xFFE2A6) : new Color(0x0D3B2B));
                for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) g.drawString(lines.get(i), left + dx * 1.4f, base + dy * 1.4f);
                g.setColor(hunt ? chosen ? new Color(0x8E150D) : INK : chosen ? GOLD : Color.WHITE);
                g.drawString(lines.get(i), left, base);
            }
        }

        private static void line(Graphics2D g, double x1, double y1, double x2, double y2) { g.draw(new Line2D.Double(x1, y1, x2, y2)); }
        private static Shape polygon(double... xy) {
            Path2D shape = new Path2D.Double();
            for (int i = 0; i < xy.length; i += 2) if (i == 0) shape.moveTo(xy[0], xy[1]); else shape.lineTo(xy[i], xy[i + 1]);
            shape.closePath();
            return shape;
        }

        /** Around (0, 0), inside a circle of 24. */
        private static void draw(Graphics2D g, Topic topic) {
            g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Color red = new Color(0xC8372B), gold = new Color(0xE9A92C), blue = new Color(0x2C66B0), green = new Color(0x2F8A5B);
            switch (topic.mark()) {
                case DIE -> {                                                // a playing card
                    int side = List.of("A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K").indexOf(topic.sign());
                    g.setColor(side % 2 == 0 ? new Color(0xB3201A) : INK);
                    g.setFont(Theme.font(14, Font.BOLD).deriveFont(topic.sign().length() > 1 ? 20f : 24f));
                    FontMetrics letters = g.getFontMetrics();
                    g.drawString(topic.sign(), -letters.stringWidth(topic.sign()) / 2f, letters.getAscent() * .5f - 9);
                    g.fill(suit(new int[]{0, 1, 2, 3}[side % 4], 0, 15, 8));
                }
                case CASTLE -> {
                    Shape wall = polygon(-15, 14, -15, -8, -10, -8, -10, -4, -5, -4, -5, -8, 5, -8, 5, -4, 10, -4, 10, -8, 15, -8, 15, 14);
                    g.setColor(new Color(0xC9B28A));
                    g.fill(wall);
                    g.setColor(INK);
                    g.draw(wall);
                    g.fill(new RoundRectangle2D.Double(-4, 3, 8, 11, 7, 7));
                    line(g, 0, -8, 0, -19);
                    g.setColor(red);
                    g.fill(polygon(0, -19, 11, -15.5, 0, -12));
                }
                case FLAG -> {
                    g.setColor(INK);
                    line(g, -8, 16, -8, -17);
                    g.setColor(green);
                    g.fill(polygon(-7, -17, 13, -11, -7, -3));
                    g.setColor(INK);
                    g.draw(polygon(-7, -17, 13, -11, -7, -3));
                    line(g, -14, 16, 4, 16);
                }
                case STAR -> {
                    Path2D star = new Path2D.Double();
                    for (int i = 0; i < 10; i++) {
                        double turn = Math.PI * i / 5, far = i % 2 == 0 ? 18 : 8;
                        if (i == 0) star.moveTo(0, -18); else star.lineTo(Math.sin(turn) * far, -Math.cos(turn) * far);
                    }
                    star.closePath();
                    g.setColor(gold);
                    g.fill(star);
                    g.setColor(INK);
                    g.draw(star);
                }
                case SWORDS -> {
                    for (int side : new int[]{-1, 1}) {
                        g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g.setColor(INK);
                        line(g, -13 * side, -14, 9 * side, 9);
                        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g.setColor(new Color(0xE4ECF4));
                        line(g, -13 * side, -14, 9 * side, 9);
                        g.setColor(red);
                        g.setStroke(new BasicStroke(3.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        line(g, 4 * side, 12, 12 * side, 4);
                        line(g, 9 * side, 9, 14 * side, 14);
                    }
                }
                case ROAD -> {
                    g.setColor(new Color(0xD8B47C));
                    g.fill(polygon(-13, 17, 13, 17, 4, -14, -4, -14));
                    g.setColor(INK);
                    line(g, -13, 17, -4, -14);
                    line(g, 13, 17, 4, -14);
                    g.setColor(red);
                    g.setStroke(new BasicStroke(3.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    line(g, 0, 13, 0, -6);
                    line(g, 0, -6, -5, 0);
                    line(g, 0, -6, 5, 0);
                }
                case HOME -> {
                    g.setColor(new Color(0xF0D9A8));
                    g.fill(new Rectangle2D.Double(-11, -2, 22, 16));
                    g.setColor(red);
                    g.fill(polygon(-16, -1, 0, -17, 16, -1));
                    g.setColor(INK);
                    g.draw(new Rectangle2D.Double(-11, -2, 22, 16));
                    g.draw(polygon(-16, -1, 0, -17, 16, -1));
                    g.setColor(gold);
                    g.fill(new RoundRectangle2D.Double(-4, 4, 8, 10, 6, 6));
                }
                case CHEETAH -> CheetahArt.paintHead(g, -19, -18, 2.15, false);
                case PAW -> {
                    g.setColor(red);
                    pawPrint(g);
                }
                case FRIENDS -> {
                    BoardPanel.paintHero(g, 0, Theme.player(PlayerColor.RED), -8, 1, 23, false);
                    BoardPanel.paintHero(g, 1, Theme.player(PlayerColor.GREEN), 10, 1, 23, false);
                }
                case BLOCK -> {                                              // a wall that nobody passes
                    g.setColor(new Color(0xC9B28A));
                    Shape wall = new Rectangle2D.Double(-17, -11, 34, 24);
                    g.fill(wall);
                    g.setColor(INK);
                    g.draw(wall);
                    line(g, -17, -3, 17, -3);
                    line(g, -17, 5, 17, 5);
                    for (int row = 0; row < 3; row++) for (int x = row % 2 == 0 ? -6 : -11; x < 17; x += 11) line(g, x, -11 + row * 8, x, -3 + row * 8);
                    g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.setColor(red);
                    line(g, -10, -10, 10, 12);
                    line(g, 10, -10, -10, 12);
                }
                case TEAM -> {
                    BoardPanel.paintHero(g, 0, Theme.player(PlayerColor.RED), -8, 1, 23, false);
                    BoardPanel.paintHero(g, 1, Theme.player(PlayerColor.YELLOW), 10, 1, 23, false);
                }
                case EXACT -> {                                              // a target with an arrow in its middle
                    for (int ring = 0; ring < 4; ring++) {
                        double far = 18 - ring * 5;
                        g.setColor(ring % 2 == 0 ? red : Color.WHITE);
                        g.fill(new Ellipse2D.Double(-far, -far, 2 * far, 2 * far));
                    }
                    g.setColor(INK);
                    g.draw(new Ellipse2D.Double(-18, -18, 36, 36));
                    g.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    line(g, 0, 0, 14, -14);
                    line(g, 14, -14, 14, -19);
                    line(g, 14, -14, 19, -14);
                }
                case CLOCK -> {
                    g.setColor(Color.WHITE);
                    g.fill(new Ellipse2D.Double(-15, -15, 30, 30));
                    g.setColor(INK);
                    g.draw(new Ellipse2D.Double(-15, -15, 30, 30));
                    line(g, 0, 0, 0, -10);
                    line(g, 0, 0, 7, 4);
                    g.setColor(red);
                    g.setStroke(new BasicStroke(4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    line(g, -14, 14, 14, -14);
                }
                case SAME -> {
                    g.setColor(green);
                    g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    line(g, -12, -5, 12, -5);
                    line(g, -12, 6, 12, 6);
                }
                case CAREFUL -> {
                    Shape sign = polygon(0, -17, 18, 14, -18, 14);
                    g.setColor(new Color(0xFFD43B));
                    g.fill(sign);
                    g.setColor(INK);
                    g.draw(sign);
                    g.setStroke(new BasicStroke(4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    line(g, 0, -6, 0, 3);
                    g.fill(new Ellipse2D.Double(-2.2, 7, 4.4, 4.4));
                }
                case HEART -> {
                    Path2D heart = new Path2D.Double();
                    heart.moveTo(0, 16);
                    heart.curveTo(-26, -2, -14, -20, 0, -8);
                    heart.curveTo(14, -20, 26, -2, 0, 16);
                    g.setColor(new Color(0xE23042));
                    g.fill(heart);
                    g.setColor(INK);
                    g.draw(heart);
                }
                case BACK -> {
                    g.setColor(blue);
                    g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(new Arc2D.Double(-11, -11, 24, 24, -60, 200, Arc2D.OPEN));
                    g.fill(polygon(-19, -5, -4, -5, -12, 8));
                }
            }
        }
    }
}
