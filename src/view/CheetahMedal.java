package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.awt.event.HierarchyEvent;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import javax.swing.*;

import model.PlayerColor;

/**
 * The round picture of the cheetah: the ring around it has one red part for every heart of the team. The setup page,
 * the opening, the card beside the board and the team result all show it, so they look like one family.
 */
final class CheetahMedal extends JComponent {
    private static final Color HEART = new Color(226, 48, 66), HEART_LIGHT = new Color(255, 190, 196);
    private static final String[] HEART_ART = {".XX.XX.", "XWXXXXX", "XXXXXXX", ".XXXXX.", "..XXX..", "...X..."};
    private static final int FILL = 900, LOSE = 600;

    private int left, total = 1;
    private double from, shown;
    private long changed;
    private int lasts = FILL;
    private final Timer motion = new Timer(30, event -> step());

    CheetahMedal(int size) {
        setPreferredSize(new Dimension(size, size));
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && !isShowing()) finish();
        });
    }

    /** For a screen that opens with it: the ring fills when it appears, and the cheetah moves a little. */
    CheetahMedal lively(boolean hops) {
        this.hops = hops;
        Timer life = new Timer(66, event -> { if (!still()) repaint(); });
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) == 0) return;
            alive = isShowing();
            if (alive) { life.start(); fill(); } else life.stop();
        });
        return this;
    }

    private boolean alive, hops;

    /** How far the cheetah is off the ground now: it breathes, or hops when it has won. */
    private double lift() {
        if (!alive || still()) return 0;
        double time = System.nanoTime() / 1e9;
        return hops ? Math.abs(Math.sin(time * 4.2)) * getHeight() * .04 : Math.sin(time * 2.4) * getHeight() * .007;
    }

    static boolean still() { return SoftUi.still(); }

    /** The hearts from now on. Lost hearts fade one by one; the first hearts of a match are simply there. */
    void set(int left, int total) {
        boolean same = this.total == total;
        if (same && this.left == left) return;
        this.left = left;
        this.total = Math.max(1, total);
        if (same && isShowing() && !still()) glide(shown, LOSE); else finish();
    }

    /** Fills the ring from empty, for a screen that has just opened. */
    void fill() {
        if (still()) finish(); else glide(0, FILL);
    }

    private void glide(double start, int time) {
        from = shown = start;
        lasts = time;
        changed = System.nanoTime();
        motion.start();
        repaint();
    }

    private void finish() {
        motion.stop();
        shown = left;
        repaint();
    }

    private void step() {
        double at = (System.nanoTime() - changed) / 1e6 / lasts;
        if (at >= 1) { finish(); return; }
        shown = from + (left - from) * slowing(at);
        repaint();
    }

    private boolean away;
    void away(boolean on) {
        away = on;
        repaint();
    }

    @Override protected void paintComponent(Graphics graphics) {
        if (away) return;
        Graphics2D g = MenuStyle.smooth(graphics);
        double size = Math.min(getWidth(), getHeight()) - 6;
        paint(g, getWidth() / 2.0, getHeight() / 2.0 - 1, size, shown, total, getComponentOrientation().isLeftToRight());
        if (!getComponentOrientation().isLeftToRight()) {          // it looks into the page
            g.translate(getWidth(), 0);
            g.scale(-1, 1);
        }
        CheetahArt.paint(g, getWidth() / 2.0, getHeight() / 2.0 - lift(), size * .6);
        g.dispose();
    }

    // ---- the drawing, also for the opening, where it moves

    static double slowing(double at) { return 1 - Math.pow(1 - Math.max(0, Math.min(1, at)), 3); }

    /** The disc and the ring. A part of {@code left} is a heart that is just coming or going. */
    static void paint(Graphics2D g, double cx, double cy, double size, double left, int total, boolean ltr) {
        double line = size * .062;
        disc(g, cx, cy, size);
        Rectangle2D ring = ring(cx, cy, size, line);
        g.setStroke(new BasicStroke((float) line, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        double part = 360.0 / total, gap = Math.min(part * .5, Math.toDegrees(line * 1.6 / (size / 2 - line)));
        int way = ltr ? -1 : 1;
        for (int i = 0; i < total; i++) {
            double start = 90 + way * (i * part + gap / 2), length = way * (part - gap), full = Math.max(0, Math.min(1, left - i));
            g.setColor(faint(BORDER.color(), 80));
            g.draw(new Arc2D.Double(ring, start, length, Arc2D.OPEN));
            if (full <= 0) continue;
            g.setColor(faint(HEART, (int) (255 * Math.min(1, full * 2))));
            g.draw(new Arc2D.Double(ring, start, length * Math.max(.02, full), Arc2D.OPEN));
        }
    }

    private static void disc(Graphics2D g, double cx, double cy, double size) {
        int depth = (int) Math.max(2, Math.min(6, size / 24));
        g.setColor(faint(OUTLINE.color(), 16));
        for (int i = depth; i > 0; i--) g.fill(new Ellipse2D.Double(cx - size / 2 - i, cy - size / 2 - i + 2, size + 2 * i, size + 2 * i));
        boolean dark = Theme.isDarkMode();
        g.setPaint(new RadialGradientPaint(new Point((int) cx, (int) (cy - size * .15)), (float) (size * .7), new float[]{0, 1},
                new Color[]{Theme.blend(SECONDARY.color(), Color.WHITE, dark ? .1f : .28f), (dark ? BACKGROUND : SECONDARY).color()}));
        g.fill(new Ellipse2D.Double(cx - size / 2, cy - size / 2, size, size));
    }

    private static Rectangle2D ring(double cx, double cy, double size, double line) {
        double inside = size - 2 * line;
        return new Rectangle2D.Double(cx - inside / 2, cy - inside / 2, inside, inside);
    }

    static Color faint(Color c, int alpha) { return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, alpha))); }

    /** The small pixel heart; an empty one is only a shape. */
    static Icon heart(int pixel, boolean full) {
        return new Icon() {
            @Override public int getIconWidth() { return pixel * HEART_ART[0].length(); }
            @Override public int getIconHeight() { return pixel * HEART_ART.length; }
            @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                for (int row = 0; row < HEART_ART.length; row++) for (int column = 0; column < HEART_ART[row].length(); column++) {
                    char dot = HEART_ART[row].charAt(column);
                    if (dot == '.') continue;
                    g.setColor(!full ? Theme.blend(SURFACE.color(), BORDER.color(), .45f) : dot == 'W' ? HEART_LIGHT : HEART);
                    g.fillRect(x + column * pixel, y + row * pixel, pixel, pixel);
                }
            }
        };
    }

    /**
     * One player in the team result: a hero, and a ring that shows how many of the four are Home. The text of the
     * label is the whole sentence, for screen readers; it is drawn as the name and the number.
     */
    static final class Seat extends JLabel {
        private static final int RING = 84;
        private final String name;
        private final PlayerColor color;
        private final int hero, home;
        private final Font small = Theme.font(12, Font.BOLD);
        private long opened;
        private final Timer motion = new Timer(30, event -> step());

        Seat(String name, PlayerColor color, int home) {
            this.name = name;
            this.color = color;
            this.home = home;
            hero = color.ordinal();
            setFont(Theme.font(14, Font.BOLD));
            Theme.foreground(this, TEXT);
            Messages.set(this, name + "'s heroes Home: " + home + "/4");
            addHierarchyListener(event -> {
                if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) == 0) return;
                motion.stop();
                if (isShowing() && !still()) { opened = System.nanoTime(); motion.start(); }
            });
        }

        private double grown() { return motion.isRunning() ? slowing(((System.nanoTime() - opened) / 1e6 - 250 - hero * 120) / FILL) : 1; }

        private void step() {
            if (System.nanoTime() - opened > 1_600_000_000L) motion.stop();
            repaint();
        }

        @Override public Dimension getPreferredSize() {
            return new Dimension(RING + 26, RING + 14 + getFontMetrics(getFont()).getHeight() + getFontMetrics(small).getHeight());
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = MenuStyle.smooth(graphics);
            FontMetrics big = g.getFontMetrics(getFont()), little = g.getFontMetrics(small);
            int top = Math.max(0, (getHeight() - getPreferredSize().height) / 2);
            double cx = getWidth() / 2.0, cy = top + 4 + RING / 2.0, line = RING * .08, done = grown();
            disc(g, cx, cy, RING);
            Rectangle2D ring = ring(cx, cy, RING, line);
            g.setStroke(new BasicStroke((float) line, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(faint(BORDER.color(), 70));
            g.draw(new Ellipse2D.Double(ring.getX(), ring.getY(), ring.getWidth(), ring.getHeight()));
            if (home * done > 0) {
                g.setColor(Theme.player(color));
                g.draw(new Arc2D.Double(ring, 90, (getComponentOrientation().isLeftToRight() ? -1 : 1) * 360 * done * home / 4, Arc2D.OPEN));
            }
            BoardPanel.paintHero(g, hero, Theme.player(color), cx, cy, 44, false);
            int baseline = top + RING + 10 + big.getAscent();
            g.setFont(getFont());
            g.setColor(TEXT.color());
            centre(g, big, shortened(name, big), cx, baseline);
            g.setFont(small);
            g.setColor(Theme.playerText(color).color());
            centre(g, little, Messages.get((int) Math.round(home * done) + "/4 HOME"), cx, baseline + big.getDescent() + little.getAscent());
            g.dispose();
        }

        private String shortened(String text, FontMetrics letters) {
            String shown = text;
            while (shown.length() > 2 && letters.stringWidth(shown) > getWidth() - 4) shown = shown.substring(0, shown.length() - 2) + "…";
            return shown;
        }

        private static void centre(Graphics2D g, FontMetrics letters, String text, double cx, int baseline) {
            g.drawString(text, (float) (cx - letters.stringWidth(text) / 2.0), baseline);
        }
    }
}
