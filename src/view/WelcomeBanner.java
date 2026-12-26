package view;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;

/**
 * "Welcome to the Ludo game!" over the main menu for a few seconds after the game opens. It never blocks the game:
 * it takes no focus, and a click on it or any key closes it at once. With reduced motion it does not grow or fade.
 */
final class WelcomeBanner extends JPanel {
    static final String ENGLISH = "Welcome to the Ludo game!";
    private static final int GROW = 350, STAY = 3300, FADE = 450;
    private final long opened = System.nanoTime();
    private final Timer clock = new Timer(33, event -> tick());
    private final Runnable stopListening, whenGone;
    private final ComponentAdapter follow = new ComponentAdapter() {
        @Override public void componentResized(ComponentEvent event) { place(); }
    };

    private WelcomeBanner(Runnable whenGone) {
        this.whenGone = whenGone;
        setOpaque(false);
        getAccessibleContext().setAccessibleName(Messages.get(ENGLISH));
        addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) { close(); }
        });
        AWTEventListener keys = event -> { if (event.getID() == KeyEvent.KEY_PRESSED) close(); };
        Toolkit.getDefaultToolkit().addAWTEventListener(keys, AWTEvent.KEY_EVENT_MASK);
        stopListening = () -> Toolkit.getDefaultToolkit().removeAWTEventListener(keys);
    }

    static WelcomeBanner show(JLayeredPane pane) { return show(pane, () -> {}); }

    /** @param whenGone runs once, after the greeting has gone away by itself or was closed */
    static WelcomeBanner show(JLayeredPane pane, Runnable whenGone) {
        WelcomeBanner banner = new WelcomeBanner(whenGone);
        pane.add(banner, Integer.valueOf(GameDialog.LAYER - 10));
        pane.addComponentListener(banner.follow);
        banner.place();
        banner.clock.start();
        return banner;
    }

    private static boolean still() {
        return FamilySettings.reduced || Accessibility.on(Accessibility.Option.REDUCE_MOTION);
    }

    private void place() {
        Container pane = getParent();
        if (pane == null) return;
        int width = Math.min(820, pane.getWidth() - 40), height = Math.min(230, width * 30 / 100);
        setBounds((pane.getWidth() - width) / 2, (pane.getHeight() - height) / 2, width, height);
    }

    private long age() { return (System.nanoTime() - opened) / 1_000_000; }

    private void tick() {
        if (age() >= GROW + STAY + FADE || !isShowing()) close();
        else if (!still() && (age() < GROW + 100 || age() > GROW + STAY)) repaint();
    }

    void close() {
        clock.stop();
        stopListening.run();
        Container pane = getParent();
        if (pane == null) return;
        pane.removeComponentListener(follow);
        pane.remove(this);
        pane.repaint(getX(), getY(), getWidth(), getHeight());
        SwingUtilities.invokeLater(whenGone);                      // the key that closed it does nothing else
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = MenuStyle.smooth(graphics);
        int w = getWidth(), h = getHeight();
        if (!still()) {
            double in = Math.min(1, age() / (double) GROW), out = Math.min(1, Math.max(0, (age() - GROW - STAY) / (double) FADE));
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (Math.min(1, in * 1.5) * (1 - out))));
            double size = 1 - .25 * Math.pow(1 - in, 2);
            g.translate(w / 2.0, h / 2.0);
            g.scale(size, size);
            g.translate(-w / 2.0, -h / 2.0);
        }
        UiKit.frame(g, 0, 0, w, h, 24, 5, Theme.Tone.BUTTON_EDGE.color(), Theme.Tone.BUTTON.color());
        double cheetah = h * .8;
        boolean ltr = !Messages.isHebrew();
        CheetahArt.paint(g, ltr ? 24 + cheetah / 2 : w - 24 - cheetah / 2, h / 2.0, cheetah);
        double left = ltr ? cheetah + 40 : 28, room = w - cheetah - 68;
        String translated = Messages.get(ENGLISH);
        if (translated.equals(ENGLISH)) {
            line(g, ENGLISH, left, room, h * .60, h * .30);
        } else {
            line(g, translated, left, room, h * .48, h * .30);
            line(g, ENGLISH, left, room, h * .80, h * .19);
        }
        g.dispose();
    }

    /** One line in the letters of the title, centred in its room and made smaller when it does not fit. */
    private static void line(Graphics2D g, String text, double left, double room, double baseline, double size) {
        double width = g.getFontMetrics(GameTitle.font(size)).stringWidth(text);
        if (width > room) {
            size *= room / width;
            width = room;
        }
        GameTitle.paint(g, text, size, left + (room - width) / 2, baseline);
    }
}
