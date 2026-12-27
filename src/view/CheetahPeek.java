package view;

import static view.Theme.Tone.*;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import javax.swing.JComponent;
import javax.swing.Timer;

/**
 * The cheetah keeps a question card covered: it looks over its edge, blinks and swings its tail. When the player is
 * ready it ducks and runs away with a short dash. With reduced motion it sits still and leaves at once.
 */
final class CheetahPeek extends JComponent {
    static final int DUCK = 130, DASH = 420;                 // milliseconds; the match must not wait for a show
    private static final int WIDTH = 330, HEIGHT = 180, CARD_WIDTH = 210, CARD_TOP = 84, DOT = 5;
    private final long born = System.nanoTime();
    private final Timer motion = new Timer(33, event -> step());
    private final Color color;
    private long leaving;
    private Runnable gone;

    /** @param color of the covered card */
    CheetahPeek(Color color) {
        this.color = color;
        setPreferredSize(new Dimension(WIDTH, HEIGHT));
        setMinimumSize(getPreferredSize());
    }

    @Override public void addNotify() {
        super.addNotify();
        if (!PlayerMenuPage.still()) motion.start();
    }

    /** Also ends the dash when the window closes or the question opens by itself. */
    @Override public void removeNotify() {
        motion.stop();
        super.removeNotify();
    }

    /** Runs away and then calls {@code then}, once. */
    void leave(Runnable then) {
        if (gone != null) return;
        gone = then;
        leaving = System.nanoTime();
        if (motion.isRunning() && !PlayerMenuPage.still()) return;
        motion.stop();
        then.run();
    }

    private void step() {
        if (gone != null && since(leaving) >= DUCK + DASH) {
            motion.stop();
            gone.run();
        } else repaint();
    }

    private static double since(long start) { return (System.nanoTime() - start) / 1e6; }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = MenuStyle.smooth(graphics);
        g.translate((getWidth() - WIDTH) / 2, (getHeight() - HEIGHT) / 2);
        boolean still = !motion.isRunning();
        paint(g, still ? 0 : since(born), gone == null ? 0 : since(leaving), color);
        g.dispose();
    }

    /** @param age how long it has been sitting, @param left how long ago it began to leave; 0 while it stays */
    static void paint(Graphics2D g, double age, double left, Color color) {
        double duck = Math.min(1, left / DUCK), middle = WIDTH / 2.0;
        double drop = duck * 17 * DOT;
        if (duck < 1) {
            // ducking behind the card: nothing below its upper edge may show at the sides
            Graphics2D behind = (Graphics2D) g.create();
            behind.clipRect(0, -40, WIDTH, 40 + CARD_TOP + 30);
            double bob = Math.round(1 + Math.sin(age * .0025)) * 2;
            CheetahArt.paintTail(behind, middle + 34, CARD_TOP - 66 + drop, 4, Math.sin(age * .0042));
            CheetahArt.paintHead(behind, middle - 17 * DOT / 2.0 - 8, CARD_TOP - 15.4 * DOT + bob + drop, DOT, blinks(age));
            behind.dispose();
        }
        card(g, middle - CARD_WIDTH / 2.0, color);
        if (left == 0) {
            double tap = Math.sin(age * .0025) > .92 ? 3 : 0;            // now and then it taps with one paw
            CheetahArt.paintPaw(g, middle - 88, CARD_TOP - 16, 4);
            CheetahArt.paintPaw(g, middle + 36, CARD_TOP - 16 - tap, 4);
        } else if (left > DUCK) {
            double way = (left - DUCK) / DASH, x = middle + way * way * (WIDTH / 2.0 + 90);
            CheetahArt.paintWalking(g, x, HEIGHT - 62 - Math.abs(Math.sin(left * .02)) * 8, 120, (int) (left / 60));
        }
    }

    private static boolean blinks(double age) { return age % 2600 > 2450; }

    /** The covered question: a large question mark and grey lines instead of words. */
    private static void card(Graphics2D g, double x, Color color) {
        double h = HEIGHT - CARD_TOP - 4;
        UiKit.frame(g, x, CARD_TOP, CARD_WIDTH, h, 18, 3, color, SECONDARY.color());
        g.setColor(color);
        g.setFont(new Font(TextScale.family(), Font.BOLD, 46));
        FontMetrics size = g.getFontMetrics();
        g.drawString("?", (float) (x + 26), (float) (CARD_TOP + h / 2 + size.getAscent() * .36));
        g.setColor(CheetahMedal.faint(TEXT.color(), 90));
        int[] lines = {112, 92, 104};
        for (int i = 0; i < lines.length; i++)
            g.fill(new RoundRectangle2D.Double(x + 72, CARD_TOP + 31 + i * 17, lines[i], 7, 7, 7));
    }
}
