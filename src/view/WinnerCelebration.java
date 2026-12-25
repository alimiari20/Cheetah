package view;

import java.awt.*;
import java.util.Random;
import javax.swing.*;
import model.PlayerColor;

/**
 * The end of a match: the four heroes of the winner jump one after the other in a short rain of confetti, in the
 * winner's colour of the chosen accessibility profile. After {@link #DURATION} they stand still. With reduced motion
 * they stand still from the start, without confetti. It is only a picture: it takes no clicks and holds nothing up.
 */
final class WinnerCelebration extends JPanel {
    /** How long the celebration moves, in milliseconds. */
    static final int DURATION = 4000;
    static final int HEIGHT = 148;
    /** Below this height the heroes would be too small to enjoy, and the dialog leaves them out. */
    static final int SMALLEST = 74;
    private static final int HEROES = 4, HOP = 560, NEXT_HERO = 140, FADE = 900, PIECES = 130;
    private static final Color GOLD = new Color(0xF0C36A);
    private final PlayerColor winner;
    private final Timer clock = new Timer(30, event -> tick());
    /** When it was first painted, in nanoseconds; the dialog may need a moment to open. */
    private Long started;

    WinnerCelebration(PlayerColor winner, int height) {
        this.winner = winner;
        setOpaque(false);
        setPreferredSize(new Dimension(500, height));
    }

    /** The height that is left for it in {@code room} pixels: 0 when it does not fit. */
    static int heightIn(int room) { return room < SMALLEST ? 0 : Math.min(HEIGHT, room); }

    private static boolean still() {
        return FamilySettings.reduced || Accessibility.on(Accessibility.Option.REDUCE_MOTION);
    }

    boolean moving() { return clock.isRunning(); }

    @Override public void addNotify() {
        super.addNotify();
        if (!still() && age() < DURATION) clock.start();
    }

    @Override public void removeNotify() {
        clock.stop();
        super.removeNotify();
    }

    private long age() { return started == null ? 0 : (System.nanoTime() - started) / 1_000_000; }

    private void tick() {
        if (still() || age() >= DURATION) clock.stop();
        repaint();
    }

    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        if (started == null) started = System.nanoTime();
        Graphics2D g = MenuStyle.smooth(graphics);
        paintAt(g, age());
        g.dispose();
    }

    /** The picture {@code age} milliseconds after the start. */
    void paintAt(Graphics2D g, long age) {
        boolean resting = still() || age >= DURATION;
        Color team = Theme.player(winner);
        if (!resting) confetti(g, team, age);
        double scale = Math.max(g.getTransform().getScaleX(), 1e-6);
        double unit = getHeight() * .84 / (BoardPanel.BIG_ROWS * BoardPanel.MAX_GROWTH);
        BoardPanel.HeroScale art = BoardPanel.heroScale(unit * scale);      // the art that will be drawn, to know its real height
        int rows = art.compact() ? BoardPanel.SMALL_ROWS : BoardPanel.BIG_ROWS;
        double pixel = art.pixel() / scale, tall = (rows + 1) * pixel;
        double ground = getHeight() - 1 - (rows * .45 + 1) * pixel, jump = Math.max(0, getHeight() - 2 - tall);
        double step = Math.min(tall, getWidth() / (double) HEROES), left = getWidth() / 2.0 - step * (HEROES - 1) / 2;
        for (int hero = 0; hero < HEROES; hero++) {
            double height = resting ? 0 : hop(hero, age) * jump;
            BoardPanel.paintHero(g, hero, team, left + hero * step, Math.round(ground - height), unit * 38 / 1.3, false);
        }
    }

    /** How high this hero is, from 0 (on the ground) to 1. Everyone lands before the celebration ends. */
    static double hop(int hero, long age) {
        long own = age - (long) hero * NEXT_HERO;
        if (own < 0 || own >= (DURATION - (long) HEROES * NEXT_HERO) / HOP * HOP) return 0;
        return Math.sin(Math.PI * (own % HOP) / HOP);
    }

    private void confetti(Graphics2D g, Color team, long age) {
        Color[] colors = {team, GOLD, Theme.blend(team, Color.WHITE, .45f)};
        Random random = new Random(7);                         // the same rain in every frame
        Composite before = g.getComposite();
        float shown = Math.min(1f, (DURATION - age) / (float) FADE);
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, shown));
        for (int piece = 0; piece < PIECES; piece++) {
            double x = random.nextDouble() * getWidth(), delay = random.nextDouble() * 2400;
            double speed = .06 + random.nextDouble() * .06, sway = random.nextDouble() * Math.PI * 2;
            int width = 4 + random.nextInt(4);
            double y = (age - delay) * speed - 8;
            g.setColor(colors[piece % colors.length]);
            if (y < -8 || y > getHeight()) continue;
            double turn = Math.abs(Math.cos(sway + age * .006));   // a paper that turns looks lower and higher
            g.fillRect((int) (x + Math.sin(sway + age * .003) * 9), (int) y, width, 2 + (int) (turn * 6));
        }
        g.setComposite(before);
    }
}
