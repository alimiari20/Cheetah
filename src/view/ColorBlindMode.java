package view;

import model.PlayerColor;

import javax.swing.Icon;
import javax.swing.JButton;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/**
 * Colour-blind mode: when it is on, every team wears its own sign on its heroes' heads (see TeamMarks), not only its colour.
 * The eye button in the game's top row turns it on and off, and the choice is saved for the next game.
 * Raghad Tarabeh, Iteration 3 (bonus).
 */
final class ColorBlindMode {
    static final String OFF_TEXT = "Colour-blind mode: OFF. Click to put a team sign on every hero's head.";
    static final String ON_TEXT = "Colour-blind mode: ON. Click to hide the team signs.";
    private static final String KEY = "colorBlindMode";
    private static boolean on;
    private static final List<Runnable> listeners = new ArrayList<>();
    /** More than 0 while the game screen is painting (Swing paints on one thread). */
    private static int gameScreen;

    private ColorBlindMode() {}

    /**
     * True while the heroes being painted wear their team signs: the eye is on and the game screen is painting.
     * Other screens (first player selection, menus, tutorial) always show the plain heroes.
     */
    static boolean showsMarks() { return on && gameScreen > 0; }

    /** Paints part of the game screen: heroes painted inside get their team signs while the eye is on. */
    static void onGameScreen(Runnable paint) {
        gameScreen++;
        try {
            paint.run();
        } finally {
            gameScreen--;
        }
    }

    /** The team whose colour this is, or null for any other colour. */
    static PlayerColor teamOf(Color outfit) {
        for (PlayerColor team : PlayerColor.values()) if (Theme.player(team).getRGB() == outfit.getRGB()) return team;
        return null;
    }

    /** Paints the icon of a team's sign in the team colour (at most 9 x 8 pixels at pixel 1), for LAST MOVES. */
    static void paintMark(Graphics2D g, PlayerColor team, int left, int top, int pixel) {
        String[] art = TeamMarks.icon(team);
        Object antialias = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        for (int row = 0; row < art.length; row++) for (int col = 0; col < art[row].length(); col++) {
            if (art[row].charAt(col) != '#') continue;
            g.setColor(Theme.player(team));
            g.fillRect(left + col * pixel, top + row * pixel, pixel, pixel);
        }
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, antialias);
    }

    /** True while the team signs should be drawn. */
    static boolean isOn() { return on; }

    static boolean load(Preferences settings) {
        return settings.getBoolean(KEY, false);
    }

    static void save(Preferences settings, boolean value) throws BackingStoreException {
        settings.putBoolean(KEY, value);
        settings.flush();
    }

    /** Saves the choice for the next game; if the settings cannot be written, the mode still works for this game. */
    private static void saveQuietly(Preferences settings, boolean value) {
        try {
            save(settings, value);
        } catch (BackingStoreException | SecurityException | IllegalStateException ignored) {
            // the mode still works for this game even if it cannot be saved
        }
    }

    /** Runs after every change, for example to paint the board again. */
    static void whenChanged(Runnable listener) { listeners.add(listener); }

    /** The eye button for the game's top row, using the saved appearance settings. */
    static JButton button() {
        return button(Theme.preferences());
    }

    static JButton button(Preferences settings) {
        try {
            on = load(settings);
        } catch (SecurityException | IllegalStateException ignored) {
            on = false;
        }
        JButton eye = Theme.button("", false);
        eye.setIcon(new EyeIcon());
        eye.setPreferredSize(new Dimension(48, 30));
        eye.setFocusable(false);                       // Space and Enter keep rolling the dice
        show(eye);
        Messages.bind(eye, () -> describe(eye));
        eye.addActionListener(e -> {
            on = !on;
            saveQuietly(settings, on);
            show(eye);
            for (Runnable listener : List.copyOf(listeners)) listener.run();
        });
        return eye;
    }

    private static void show(JButton eye) {
        eye.setSelected(on);
        if (eye instanceof UiKit.GlowButton glow) glow.setActive(on);
        describe(eye);
        eye.repaint();
    }

    private static void describe(JButton eye) {
        String text = Messages.get(on ? ON_TEXT : OFF_TEXT);
        eye.setToolTipText(text);
        eye.getAccessibleContext().setAccessibleName(text);
    }

    /** A pixel-art eye: open and golden when the mode is on, crossed out when it is off. */
    static final class EyeIcon implements Icon {
        private static final String[] EYE = {
            "...OOOOO...",
            ".OOWWWWWOO.",
            "OWWWPPPWWWO",
            "OWWPPKPPWWO",
            "OWWWPPPWWWO",
            ".OOWWWWWOO.",
            "...OOOOO...",
        };
        private static final int PIXEL = 2, TOP = 1;

        @Override public int getIconWidth() { return EYE[0].length() * PIXEL; }
        @Override public int getIconHeight() { return (EYE.length + 2 * TOP) * PIXEL; }

        @Override public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D d = (Graphics2D) g.create();
            d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            Color line = c == null ? Color.WHITE : c.getForeground();
            Color iris = on ? Theme.Tone.ACCENT.color() : Theme.Tone.MUTED.color();
            for (int row = 0; row < EYE.length; row++) for (int col = 0; col < EYE[row].length(); col++) {
                Color color = switch (EYE[row].charAt(col)) {
                    case 'O' -> line;
                    case 'W' -> on ? Color.WHITE : new Color(255, 255, 255, 0);
                    case 'P' -> iris;
                    case 'K' -> new Color(14, 18, 40);
                    default -> null;
                };
                if (color == null || color.getAlpha() == 0) continue;
                d.setColor(color);
                d.fillRect(x + col * PIXEL, y + (row + TOP) * PIXEL, PIXEL, PIXEL);
            }
            if (!on) {                                   // a slash across the eye: the signs are hidden
                d.setColor(line);
                for (int step = 0; step <= EYE[0].length() - 1; step++) {
                    int row = Math.round(step * (EYE.length + 1f) / (EYE[0].length() - 1)) - 1 + TOP;
                    d.fillRect(x + step * PIXEL, y + row * PIXEL, PIXEL, PIXEL);
                }
            }
            d.dispose();
        }
    }
}
