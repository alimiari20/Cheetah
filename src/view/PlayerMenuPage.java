package view;

import static view.Theme.Tone.*;

import model.PlayerColor;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.*;

final class PlayerMenuPage extends MenuStyle.Page {
    PlayerMenuPage(Runnable play, Runnable history, Runnable login, Runnable rules, Runnable exit) {
        super(new BorderLayout(0, 22));
        setBorder(new EmptyBorder(24, 34, 24, 34));
        JPanel top = UiKit.transparent(new BorderLayout(12, 0));
        top.add(MenuStyle.label("CHEETAH LUDO", 17, Font.BOLD, ACCENT), BorderLayout.LINE_START);
        top.add(MenuStyle.button("ADMIN LOGIN", false, login), BorderLayout.LINE_END);
        add(top, BorderLayout.NORTH);

        JPanel feature = MenuStyle.card(new GridBagLayout(), 22);
        JPanel copy = MenuStyle.column();
        MenuStyle.addLine(copy, MenuStyle.label("LOCAL MULTIPLAYER  /  2–4 PLAYERS",
                12, Font.BOLD, ACCENT), 0);
        MenuStyle.addLine(copy, MenuStyle.label("Cheetah Ludo", 44, Font.BOLD, TEXT), 11);
        MenuStyle.addLine(copy, MenuStyle.label("Race your rivals to Home.", 17, Font.PLAIN, MUTED), 5);
        JButton start = MenuStyle.button("NEW GAME", "Choose a board and set up your match", true, play);
        start.setMaximumSize(start.getPreferredSize());
        MenuStyle.addLine(copy, start, 26);
        JButton teams=MenuStyle.button("LUDO 13  •  2 vs 2",false,
                () -> D13Mode.open((GameFrame)SwingUtilities.getWindowAncestor(this)));
        teams.setMaximumSize(teams.getPreferredSize());
        MenuStyle.addLine(copy, teams, 9);
        JButton matches = MenuStyle.button("GAME HISTORY", "Review past matches", false, history);
        matches.setMaximumSize(matches.getPreferredSize());
        MenuStyle.addLine(copy, matches, 9);

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = .42;
        c.weighty = 1;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(0, 14, 0, 12);
        feature.add(copy, c);
        c.gridx = 1;
        c.weightx = .58;
        c.fill = GridBagConstraints.BOTH;
        c.insets = new Insets(0, 0, 0, 0);
        feature.add(new HeroArtwork(), c);
        JPanel center = UiKit.transparent(new GridBagLayout());
        GridBagConstraints stage = new GridBagConstraints();
        stage.weightx = 1;
        stage.fill = GridBagConstraints.HORIZONTAL;
        center.add(feature, stage);
        add(MenuStyle.scroll(center), BorderLayout.CENTER);

        JPanel footer = UiKit.transparent(new FlowLayout(FlowLayout.LEADING, 8, 0));
        footer.add(MenuStyle.button("RULES & CONTROLS", false, rules));
        footer.add(MenuStyle.button("EXIT", false, exit));
        add(footer, BorderLayout.SOUTH);
    }

    private static final class HeroArtwork extends JComponent {
        private static final PlayerColor[] TEAMS = {
            PlayerColor.RED, PlayerColor.YELLOW, PlayerColor.GREEN, PlayerColor.BLUE
        };
        private long start;
        private final Timer motion = new Timer(66, event -> repaintHeroes());   // 15 frames a second for the slow floating

        /**
         * Less work for the computer: only the four floating heroes and their shadows move, so only their area
         * is painted again. Measured on the artwork: the heroes reach -117..135 by -144..140 artwork units.
         */
        void repaintHeroes() {
            double unit = Math.min(getWidth(), getHeight()) / 400.0;    // screen pixels in one artwork unit
            int left = (int) Math.floor(getWidth() / 2.0 - 155 * unit) - 2;
            int top = (int) Math.floor(getHeight() / 2.0 - 160 * unit) - 2;
            repaint(left, top, (int) Math.ceil(310 * unit) + 4, (int) Math.ceil(320 * unit) + 4);
        }
        private java.awt.image.BufferedImage backdrop;      // the still part of the artwork, painted once
        private int backdropKey;

        HeroArtwork() {
            // Opaque: each animation frame repaints only this component, not the card and page behind it.
            setOpaque(true);
            setPreferredSize(new Dimension(380, 365));
            setMinimumSize(new Dimension(215, 310));
            addHierarchyListener(event -> {
                if ((event.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) == 0) return;
                if (isShowing()) {
                    start = System.nanoTime();
                    motion.start();
                } else {
                    motion.stop();
                }
            });
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = MenuStyle.smooth(graphics);
            double size = Math.min(getWidth(), getHeight());
            if (size <= 0) {
                g.dispose();
                return;
            }
            double screenScale = Math.max(1, g.getTransform().getScaleX());
            // The backdrop is already in screen pixels: copy it as it is instead of scaling it on every frame.
            java.awt.geom.AffineTransform screen = g.getTransform();
            Graphics2D plain = (Graphics2D) g.create();
            plain.setTransform(new java.awt.geom.AffineTransform());
            plain.drawImage(backdrop(getWidth(), getHeight(), screenScale),
                    (int) Math.round(screen.getTranslateX()), (int) Math.round(screen.getTranslateY()), null);
            plain.dispose();
            g.translate(getWidth() / 2.0, getHeight() / 2.0);
            g.scale(size / 400, size / 400);
            double time = (System.nanoTime() - start) / 1_000_000_000.0;
            double pixel = g.getTransform().getScaleY();   // screen pixels in one artwork unit
            for (int i = 0; i < TEAMS.length; i++) {
                double x = i % 2 == 0 ? -66 : 66;
                double y = i < 2 ? -66 : 70;   // apart enough that the two rows of heroes do not touch
                // Float in whole screen pixels: the few positions repeat, so each hero is copied from its cached image.
                y += Math.round(2.6 * Math.sin(time * 1.5 + i) * pixel) / pixel;
                g.setColor(new Color(0, 0, 0, 90));
                g.fill(new Ellipse2D.Double(x - 50, y + 46, 100, 15));
                BoardPanel.paintHero(g, i, Theme.player(TEAMS[i]), x, y, 102, false);
            }
            g.dispose();
        }

        /** Card surface, gradient disc and the gold rings. Rebuilt only when the size, screen scale or theme changes. */
        private Image backdrop(int width, int height, double screenScale) {
            int pixelWidth = (int) Math.ceil(width * screenScale);
            int pixelHeight = (int) Math.ceil(height * screenScale);
            int key = java.util.Objects.hash(pixelWidth, pixelHeight,
                    SURFACE.color(), BORDER.color(), SECONDARY.color(), ACCENT.color());
            if (backdrop == null || key != backdropKey) {
                backdrop = new java.awt.image.BufferedImage(pixelWidth, pixelHeight,
                        java.awt.image.BufferedImage.TYPE_INT_RGB);
                backdropKey = key;
                Graphics2D g = backdrop.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(SURFACE.color());
                g.fillRect(0, 0, pixelWidth, pixelHeight);
                g.scale(pixelWidth / (double) width, pixelHeight / (double) height);
                double size = Math.min(width, height);
                g.translate(width / 2.0, height / 2.0);
                g.scale(size / 400, size / 400);
                g.setPaint(new RadialGradientPaint(new Point2D.Double(0, 0), 193,
                        new float[]{0, .67f, 1}, new Color[]{
                            Theme.blend(SURFACE.color(), BORDER.color(), .65f), SECONDARY.color(), SURFACE.color()
                        }));
                g.fillOval(-193, -193, 386, 386);
                // The rings used to be drawn on every frame with a pulse of a few percent that the eye cannot see.
                g.setColor(new Color(ACCENT.color().getRed(), ACCENT.color().getGreen(), ACCENT.color().getBlue(), 88));
                g.drawOval(-150, -150, 300, 300);
                g.drawOval(-166, -166, 332, 332);
                g.rotate(Math.PI / 4);
                g.drawRoundRect(-106, -106, 212, 212, 23, 23);
                g.dispose();
            }
            return backdrop;
        }
    }
}
