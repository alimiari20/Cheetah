package view;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;

/**
 * The start of a match against the cheetah: it walks in from the left, growls, says "Try to beat me!" in the middle
 * of the screen and runs out on the right. The match waits until it is gone; a click or any key sends it away at
 * once. With reduced motion it only stands in the middle and says its line.
 */
final class CheetahOpening extends JPanel {
    static final String LINE = "Try to beat me!";
    /** It arrives when its voice starts (see D13Soundscape.LINE_AT). */
    private static final int ENTER = 1700, STAY = 2000, LEAVE = 1000;
    private final long opened = System.nanoTime();
    private final Timer clock = new Timer(20, event -> tick());
    private final Runnable whenGone;
    private final boolean still = FamilySettings.reduced || Accessibility.on(Accessibility.Option.REDUCE_MOTION);
    private final KeyEventDispatcher keys = this::key;
    private final ComponentAdapter follow = new ComponentAdapter() {
        @Override public void componentResized(ComponentEvent event) { fill(); }
    };
    private Rectangle painted = new Rectangle();

    private CheetahOpening(Runnable whenGone) {
        this.whenGone = whenGone;
        setOpaque(false);
        getAccessibleContext().setAccessibleName(LINE);
        addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) { close(); }
        });
        addMouseMotionListener(new MouseMotionAdapter() {});       // the board under it does not react to the mouse
    }

    static CheetahOpening show(JLayeredPane pane, Runnable whenGone) {
        CheetahOpening opening = new CheetahOpening(whenGone);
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
        repaint();
    }

    private long age() { return (System.nanoTime() - opened) / 1_000_000; }

    private void tick() {
        if (age() >= ENTER + STAY + LEAVE || !isShowing()) {
            close();
        } else if (!still) {
            Rectangle now = area(age());                          // only the strip in which something moved
            repaint(now.union(painted));
            painted = now;
        }
    }

    void close() {
        Container pane = getParent();
        if (pane == null) return;
        clock.stop();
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

    private boolean speaks(long age) { return still || age >= ENTER && age < ENTER + STAY; }

    private Rectangle area(long age) {
        double size = cheetah();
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
        g.setColor(new Color(20, 6, 2, 120));                      // the board steps back while the cheetah is here
        g.fillRect(0, 0, getWidth(), getHeight());
        double size = cheetah();
        if (speaks(age)) CheetahArt.paint(g, middle(age), floor(), size);
        else CheetahArt.paintWalking(g, middle(age), floor() - Math.abs(Math.sin(age * .011)) * size * .015, size, (int) (age / (age < ENTER ? 130 : 80)));
        if (speaks(age)) say(g, still ? 1 : Math.min(1, (age - ENTER) / 180.0));
        g.dispose();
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
