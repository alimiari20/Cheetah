package view;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.function.Supplier;

/**
 * The start of a match against the cheetah: it walks in from the left, growls, says "Try to beat me!" in the middle
 * of the screen and runs out on the right. The match opens in the blue look of the usual game, and turns orange
 * behind the cheetah. Then a ring with the cheetah and the hearts of the team comes in from the right and lands on its
 * card beside the board. The match waits until that is done; a click or any key ends it at once. With reduced motion
 * the match is orange at once, and the cheetah only stands in the middle and says its line.
 */
final class CheetahOpening extends JPanel {
    static final String LINE = "Try to beat me!";
    /** It laughs while it arrives, and its words come while it stands (see D13Soundscape.LINE_AT). */
    private static final int ENTER = 1700, STAY = 2000, LEAVE = 1000;
    private static final int WORDS = (int) (D13Soundscape.WORDS_AT * 1000);
    private static final int GONE = ENTER + STAY + LEAVE;
    /** The ring comes in, shows its hearts and flies to its card. */
    private static final int COME = 550, SHOW = 450, LAND = 550;
    private static final Color SHADE = new Color(20, 6, 2, 120), GLOW = new Color(255, 206, 110);
    private final long opened = System.nanoTime();
    private final Timer clock = new Timer(20, event -> tick());
    private final Runnable whenGone;
    /** All hearts of the team: the match has only begun. */
    private final int hearts;
    private final Supplier<Rectangle> card;
    /** The match in its usual look, for the part that the cheetah has not passed yet. */
    private BufferedImage usual;
    private Dimension usualSize;
    private final boolean still = CheetahMedal.still();
    private final KeyEventDispatcher keys = this::key;
    private final ComponentAdapter follow = new ComponentAdapter() {
        @Override public void componentResized(ComponentEvent event) { fill(); }
    };
    private Rectangle painted = new Rectangle();

    private CheetahOpening(int hearts, Supplier<Rectangle> card, Runnable whenGone) {
        this.hearts = hearts;
        this.card = card;
        this.whenGone = whenGone;
        setOpaque(false);
        getAccessibleContext().setAccessibleName(LINE);
        addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) { close(); }
        });
        addMouseMotionListener(new MouseMotionAdapter() {});       // the board under it does not react to the mouse
    }

    /**
     * @param hearts all hearts of the team
     * @param usual  draws the match in the look of the usual game
     * @param card   where the ring of the cheetah stands during the match, or null when it is not on the screen
     */
    static CheetahOpening show(JLayeredPane pane, int hearts, Supplier<BufferedImage> usual, Supplier<Rectangle> card, Runnable whenGone) {
        BufferedImage picture = CheetahMedal.still() || pane.getWidth() <= 0 || pane.getHeight() <= 0 ? null : usual.get();
        CheetahOpening opening = new CheetahOpening(hearts, card, whenGone);      // its time starts when the picture is ready
        opening.usual = picture;
        opening.usualSize = pane.getSize();
        pane.add(opening, Integer.valueOf(GameDialog.LAYER - 10));
        pane.addComponentListener(opening.follow);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(opening.keys);
        opening.fill();
        opening.clock.start();
        return opening;
    }

    /** The key that sends it away does nothing else: R does not roll, Escape does not pause. */
    private boolean key(KeyEvent event) {
        if (event.getID() != KeyEvent.KEY_PRESSED
                || !SwingUtilities.getWindowAncestor(this).isActive()) return false;
        close();
        return true;
    }

    private void fill() {
        Container pane = getParent();
        if (pane == null) return;
        setBounds(0, 0, pane.getWidth(), pane.getHeight());
        if (!getSize().equals(usualSize)) usual = null;            // it does not fit any more
        repaint();
    }

    private long age() { return (System.nanoTime() - opened) / 1_000_000; }

    private void tick() {
        if (age() >= (still ? GONE : GONE + COME + SHOW + LAND) || !isShowing()) {
            close();
        } else if (!still) {
            long age = age();
            Rectangle now = area(age);                            // only the strip in which something moved
            if (age < GONE || age > GONE + COME + 60) repaint(now.union(painted));
            else repaint();                                       // the whole board comes forward again
            painted = now;
        }
    }

    void close() {
        Container pane = getParent();
        if (pane == null) return;
        clock.stop();
        usual = null;
        KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(keys);
        pane.removeComponentListener(follow);
        pane.remove(this);
        pane.repaint();
        whenGone.run();
    }

    private double cheetah() { return Math.min(getWidth() * .34, getHeight() * .62); }
    private double floor() { return getHeight() * .62; }

    /** The middle of the cheetah on its way: it slows down when it arrives and speeds up when it leaves. */
    private double middle(long age) {
        double size = cheetah(), centre = getWidth() / 2.0, out = centre + size;
        if (still) return centre;
        double in = Math.min(1, age / (double) ENTER), away = Math.max(0, (age - ENTER - STAY) / (double) LEAVE);
        return centre - out * Math.pow(1 - in, 1.6) + out * away * away;
    }

    private static double part(long age, int from, int time) { return Math.max(0, Math.min(1, (age - from) / (double) time)); }

    /** The middle and the size of the ring: in from the right, and then to its card. */
    private double[] ring(long age) {
        double size = getHeight() * .36, in = CheetahMedal.slowing(part(age, GONE, COME)), away = part(age, GONE + COME + SHOW, LAND);
        away = away * away * (3 - 2 * away);
        double x = getWidth() + size - (getWidth() * .28 + size) * in, y = getHeight() * .5;
        Rectangle goal = away > 0 ? card.get() : null;
        if (goal == null) return new double[]{x, y, size * (1 - away)};
        return new double[]{x + (goal.getCenterX() - x) * away, y + (goal.getCenterY() - 1 - y) * away,
                size + (Math.min(goal.width, goal.height) - 6 - size) * away};
    }

    private boolean stands(long age) { return still || age >= ENTER && age < ENTER + STAY; }
    private boolean speaks(long age) { return still || stands(age) && age >= WORDS; }

    private Rectangle area(long age) {
        if (age >= GONE + 60) {
            double[] at = ring(age);
            double half = at[2] / 2 + 9;
            return new Rectangle((int) (at[0] - half), (int) (at[1] - half), (int) (2 * half) + 2, (int) (2 * half) + 2);
        }
        double size = cheetah();
        if (!stands(age)) return new Rectangle((int) (middle(age) - size * .7), 0, (int) (size * 1.4) + 2, getHeight());
        Rectangle area = new Rectangle((int) (middle(age) - size * .55), (int) (floor() - size * .55), (int) (size * 1.1) + 2, (int) size);
        return speaks(age) ? area.union(bubble().getBounds()) : area;
    }

    private RoundRectangle2D bubble() {
        double height = cheetah() * .3, width = Math.min(getWidth() - 40, height * 3.7);
        double left = Math.min(getWidth() / 2.0 - width * .3, getWidth() - width - 20);
        return new RoundRectangle2D.Double(left, Math.max(10, floor() - cheetah() * .55 - height), width, height, height * .5, height * .5);
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = MenuStyle.smooth(graphics);
        long age = age();
        if (!still && age < GONE) usualLook(g, middle(age));
        double seen = still ? 0 : part(age, GONE, COME);
        g.setColor(CheetahMedal.faint(SHADE, (int) (SHADE.getAlpha() * (1 - seen))));   // the board steps back while the cheetah is here
        g.fillRect(0, 0, getWidth(), getHeight());
        if (!still && age >= GONE) {
            comeIn(g, age);
            g.dispose();
            return;
        }
        double size = cheetah();
        if (stands(age)) CheetahArt.paint(g, middle(age), floor(), size);
        else CheetahArt.paintWalking(g, middle(age), floor() - Math.abs(Math.sin(age * .011)) * size * .015, size, (int) (age / (age < ENTER ? 130 : 80)));
        if (speaks(age)) say(g, still ? 1 : Math.min(1, (age - WORDS) / 180.0));
        g.dispose();
    }

    /** On the right of the cheetah the match still has its usual look; the border between the two glows. */
    private void usualLook(Graphics2D g, double border) {
        if (usual != null && border < getWidth()) {
            Shape clip = g.getClip();
            g.clip(new Rectangle2D.Double(border, 0, getWidth() - border, getHeight()));
            g.drawImage(usual, 0, 0, getWidth(), getHeight(), null);
            g.setClip(clip);
        }
        double wide = cheetah() * .45;
        g.setPaint(new GradientPaint((float) border, 0, CheetahMedal.faint(GLOW, 170), (float) (border - wide), 0, CheetahMedal.faint(GLOW, 0)));
        g.fill(new Rectangle2D.Double(border - wide, 0, wide, getHeight()));
        g.setColor(new Color(255, 243, 208));
        g.fill(new Rectangle2D.Double(border - 1.5, 0, 3, getHeight()));
    }

    private void comeIn(Graphics2D g, long age) {
        double[] at = ring(age);
        if (at[2] < 2) return;
        boolean ltr = Messages.orientation().isLeftToRight();
        CheetahMedal.paint(g, at[0], at[1], at[2], hearts * CheetahMedal.slowing(part(age, GONE + 250, COME + SHOW - 250)), hearts, ltr);
        if (!ltr) {                                                // on its card it looks to the left in Hebrew
            g.translate(2 * at[0], 0);
            g.scale(-1, 1);
        }
        CheetahArt.paint(g, at[0], at[1] + 1, at[2] * .6);
    }

    private void say(Graphics2D g, double grown) {
        RoundRectangle2D box = bubble();
        double pointX = getWidth() / 2.0 + cheetah() * .24, bottom = box.getMaxY(), unit = box.getHeight();
        double scale = .7 + .3 * grown;
        g.translate(pointX, bottom);
        g.scale(scale, scale);
        g.translate(-pointX, -bottom);
        Path2D tail = new Path2D.Double();
        tail.moveTo(pointX - unit * .16, bottom - 3);
        tail.lineTo(pointX, bottom + unit * .26);
        tail.lineTo(pointX + unit * .16, bottom - 3);
        tail.closePath();
        Area shape = new Area(box);
        shape.add(new Area(tail));
        g.setColor(new Color(0x3A1A0C));
        g.setStroke(new BasicStroke((float) Math.max(4, unit * .07), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(shape);
        g.setColor(new Color(0xFFF7E2));
        g.fill(shape);
        Font font = GameTitle.font(unit * .5);
        double width = g.getFontMetrics(font).stringWidth(LINE), room = box.getWidth() - unit * .5;
        if (width > room) {
            font = font.deriveFont((float) (font.getSize2D() * room / width));
            width = room;
        }
        g.setFont(font);
        g.setColor(new Color(0x9A380C));
        g.drawString(LINE, (float) (box.getCenterX() - width / 2), (float) (box.getCenterY() + font.getSize2D() * .33));
    }
}
