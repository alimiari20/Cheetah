package view;

import model.PlayerColor;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsDevice;
import java.awt.GridLayout;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;

import static view.Theme.Tone.*;

/**
 * The ♿ button of the game screen and the accessibility panel it opens: colour profile, player symbols,
 * a live preview of the four players, and Reset. Every change applies at once and is saved.
 * The panel closes with Esc, with its close button, or with a click outside it.
 * Raghad Tarabeh, Iteration 3 (bonus).
 */
final class AccessibilityPanel {
    static final String BUTTON_TEXT = "Accessibility settings (Alt+A)";
    private static final int FADE_MILLIS = 160;

    private AccessibilityPanel() {}

    /** The ♿ button for the game's top row. */
    static JButton button() {
        Accessibility.load();
        JButton open = Theme.button("", false);
        open.setIcon(new AccessIcon());
        open.setPreferredSize(new Dimension(48, 30));
        open.setFocusable(false);                       // Space and Enter keep rolling the dice
        open.setMnemonic(KeyEvent.VK_A);               // Alt+A opens the panel from the keyboard
        Messages.bind(open, () -> {
            open.setToolTipText(Messages.get(BUTTON_TEXT));
            open.getAccessibleContext().setAccessibleName(Messages.get(BUTTON_TEXT));
        });
        open.addActionListener(e -> show(open));
        return open;
    }

    /** Opens the panel under the button (or closes it when it is already open). */
    static JDialog show(JComponent anchor) {
        Window owner = SwingUtilities.getWindowAncestor(anchor);
        for (Window window : owner == null ? new Window[0] : owner.getOwnedWindows()) {
            if (window instanceof JDialog open && open.isShowing() && Boolean.TRUE.equals(open.getRootPane().getClientProperty(AccessibilityPanel.class))) {
                close(open);
                return null;
            }
        }
        JDialog panel = build(owner);
        panel.pack();
        place(panel, anchor);
        fadeIn(panel);
        return panel;
    }

    static JDialog build(Window owner) {
        JDialog dialog = new JDialog(owner);
        dialog.setUndecorated(true);
        dialog.setModal(false);
        dialog.getRootPane().putClientProperty(AccessibilityPanel.class, Boolean.TRUE);
        dialog.getAccessibleContext().setAccessibleName("Accessibility");

        UiKit.GlassCard root = new UiKit.GlassCard(new BorderLayout(0, 12));
        root.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ACCENT.color(), 2, true), new EmptyBorder(14, 16, 14, 16)));

        // heading: icon, title and close button
        JPanel heading = UiKit.transparent(new BorderLayout(10, 0));
        JLabel title = Theme.label("ACCESSIBILITY", 17, Font.BOLD, TEXT);
        title.setIcon(new AccessIcon());
        title.setIconTextGap(10);
        heading.add(title, BorderLayout.CENTER);
        JButton close = Theme.button("✕", false);
        close.setPreferredSize(new Dimension(44, 30));
        Messages.bind(close, () -> close.getAccessibleContext().setAccessibleName(Messages.get("Close (Esc)")));
        Messages.bind(close, () -> close.setToolTipText(Messages.get("Close (Esc)")));
        close.addActionListener(e -> close(dialog));
        heading.add(close, BorderLayout.LINE_END);
        root.add(heading, BorderLayout.NORTH);

        JPanel body = new JPanel(new java.awt.GridBagLayout()) {
            private int row;
            @Override public Component add(Component part) {         // one row per part, full width, each at its own height
                java.awt.GridBagConstraints at = new java.awt.GridBagConstraints();
                at.gridx = 0; at.gridy = row++; at.weightx = 1;
                at.fill = java.awt.GridBagConstraints.HORIZONTAL;
                at.insets = new java.awt.Insets(0, 0, 8, 0);
                super.add(part, at);
                return part;
            }
        };
        body.setOpaque(false);

        // colour profile
        JLabel profileLabel = Theme.label("Colour profile", 13, Font.BOLD, ACCENT);
        JComboBox<Accessibility.Profile> profiles = new JComboBox<>(Accessibility.Profile.values());
        profiles.setSelectedItem(Accessibility.profile());
        profiles.setFont(Theme.font(13, Font.PLAIN));
        profiles.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                    boolean selected, boolean focus) {
                Object text = value instanceof Accessibility.Profile p ? Messages.get(p.label) : value;
                return super.getListCellRendererComponent(list, text, index, selected, focus);
            }
        });
        Messages.bind(profiles, () -> profiles.getAccessibleContext().setAccessibleName(Messages.get("Colour profile")));
        profileLabel.setLabelFor(profiles);
        profiles.addActionListener(e -> Accessibility.setProfile((Accessibility.Profile) profiles.getSelectedItem()));
        body.add(profileLabel);
        body.add(profiles);
        body.add(hint("New team colours that stay apart for this kind of colour blindness."));

        // player symbols
        JCheckBox symbols = new JCheckBox();
        Messages.set(symbols, "Player symbols: Red ◆  Green ▲  Blue ●  Yellow ■");
        symbols.setSelected(Accessibility.symbols());
        symbols.setOpaque(false);
        symbols.setFont(Theme.font(13, Font.BOLD));
        Theme.foreground(symbols, TEXT);
        symbols.addActionListener(e -> Accessibility.setSymbols(symbols.isSelected()));
        body.add(symbols);
        body.add(hint("A symbol on every hero, castle, home path, player card and in LAST MOVES."));
        root.add(body, BorderLayout.CENTER);

        // live preview and reset
        JPanel foot = UiKit.transparent(new BorderLayout(0, 10));
        Preview preview = new Preview();
        foot.add(preview, BorderLayout.CENTER);
        JButton reset = Theme.button("RESET TO DEFAULT", false);
        reset.addActionListener(e -> {
            Accessibility.reset();
            profiles.setSelectedItem(Accessibility.profile());
            symbols.setSelected(Accessibility.symbols());
        });
        foot.add(reset, BorderLayout.SOUTH);
        root.add(foot, BorderLayout.SOUTH);
        Accessibility.whenChanged(preview, Component::repaint);

        dialog.setContentPane(root);
        Messages.bind(root, () -> {});
        Messages.refresh(dialog);

        // Esc closes; a click outside (the panel loses the focus) closes too
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        root.getActionMap().put("close", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { close(dialog); }
        });
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowDeactivated(WindowEvent e) {
                if (!profiles.isPopupVisible()) close(dialog);
            }
        });
        dialog.setFocusableWindowState(true);
        return dialog;
    }

    /** A short help line that wraps (Hebrew texts are longer). */
    private static JLabel hint(String text) {
        JLabel hint = new JLabel();
        hint.setFont(Theme.font(11, Font.PLAIN));
        Theme.foreground(hint, MUTED);
        Messages.bind(hint, () -> hint.setText("<html><div style='width: 330px' align='" + (Messages.isHebrew() ? "right" : "left") + "'>"
                + Messages.get(text).replace("&", "&amp;").replace("<", "&lt;") + "</div></html>"));
        return hint;
    }

    /** Below the button, kept inside the screen. */
    private static void place(JDialog panel, JComponent anchor) {
        if (!anchor.isShowing()) {
            panel.setLocationRelativeTo(SwingUtilities.getWindowAncestor(anchor));
            return;
        }
        Point at = anchor.getLocationOnScreen();
        Rectangle screen = anchor.getGraphicsConfiguration().getBounds();
        int x = Messages.isHebrew() ? at.x + anchor.getWidth() - panel.getWidth() : at.x;
        int y = at.y + anchor.getHeight() + 6;
        x = Math.max(screen.x + 4, Math.min(x, screen.x + screen.width - panel.getWidth() - 4));
        y = Math.max(screen.y + 4, Math.min(y, screen.y + screen.height - panel.getHeight() - 4));
        panel.setLocation(x, y);
    }

    private static boolean canFade(JDialog panel) {
        GraphicsDevice device = panel.getGraphicsConfiguration().getDevice();
        return device.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.TRANSLUCENT);
    }

    /** A short fade in (skipped where the screen cannot fade a window). */
    private static void fadeIn(JDialog panel) {
        boolean fade = canFade(panel);
        if (fade) panel.setOpacity(0f);
        panel.setVisible(true);
        if (!fade) return;
        long start = System.nanoTime();
        Timer timer = new Timer(16, null);
        timer.addActionListener(e -> {
            float t = Math.min(1f, (System.nanoTime() - start) / 1_000_000f / FADE_MILLIS);
            if (panel.isDisplayable()) panel.setOpacity(t);
            if (t >= 1f || !panel.isDisplayable()) timer.stop();
        });
        timer.start();
    }

    /** Fades out and closes. */
    static void close(JDialog panel) {
        if (!panel.isDisplayable() || Boolean.TRUE.equals(panel.getRootPane().getClientProperty("closing"))) return;
        panel.getRootPane().putClientProperty("closing", Boolean.TRUE);
        if (!canFade(panel)) {
            panel.dispose();
            return;
        }
        long start = System.nanoTime();
        float from = panel.getOpacity();
        Timer timer = new Timer(16, null);
        timer.addActionListener(e -> {
            float t = Math.min(1f, (System.nanoTime() - start) / 1_000_000f / FADE_MILLIS);
            if (panel.isDisplayable()) panel.setOpacity(from * (1 - t));
            if (t >= 1f) {
                timer.stop();
                panel.dispose();
            }
        });
        timer.start();
    }

    /** Live preview: the four heroes in the chosen colours, each with its symbol and name. */
    static final class Preview extends JPanel {
        private static final PlayerColor[] TEAMS = {PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE};

        Preview() {
            setOpaque(false);
            setPreferredSize(new Dimension(360, 104));
            Messages.bind(this, () -> getAccessibleContext().setAccessibleName(Messages.get("Preview of the four players")));
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D d = (Graphics2D) g.create();
            d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            double slot = getWidth() / 4.0;
            for (int i = 0; i < TEAMS.length; i++) {
                int at = Messages.isHebrew() ? TEAMS.length - 1 - i : i;
                PlayerColor team = TEAMS[i];
                double cx = slot * (at + .5);
                Color color = Theme.player(team);
                d.setColor(Theme.blend(color, Color.WHITE, .55f));
                d.fill(new java.awt.geom.RoundRectangle2D.Double(cx - slot / 2 + 4, 2, slot - 8, 72, 12, 12));
                BoardPanel.paintHero(d, i, color, cx, 36, 40, false);
                if (Accessibility.symbols()) PlayerSymbols.badge(d, team, cx + 17, 52, 20);
                d.setFont(Theme.font(11, Font.BOLD));
                d.setColor(TEXT.color());
                String name = Messages.get(teamName(team)) + (Accessibility.symbols() ? " " + PlayerSymbols.letter(team) : "");
                FontMetrics fm = d.getFontMetrics();
                d.drawString(name, (float) (cx - fm.stringWidth(name) / 2.0), 94);
            }
            d.dispose();
        }

        static String teamName(PlayerColor team) {
            return switch (team) {
                case RED -> "Red";
                case GREEN -> "Green";
                case YELLOW -> "Yellow";
                case BLUE -> "Blue";
            };
        }
    }

    /** The universal accessibility sign: a person with open arms in a circle. */
    static final class AccessIcon implements Icon {
        @Override public int getIconWidth() { return 22; }
        @Override public int getIconHeight() { return 22; }

        @Override public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D d = (Graphics2D) g.create();
            d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color line = c == null ? Color.WHITE : c.getForeground();
            d.setColor(line);
            d.setStroke(new BasicStroke(1.8f));
            d.draw(new Ellipse2D.Double(x + 1, y + 1, 20, 20));
            d.fill(new Ellipse2D.Double(x + 9, y + 3.5, 4, 4));                    // head
            d.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            d.draw(new Line2D.Double(x + 5, y + 9, x + 17, y + 9));                  // open arms
            d.draw(new Line2D.Double(x + 11, y + 9, x + 11, y + 13.5));              // body
            d.draw(new Line2D.Double(x + 11, y + 13.5, x + 8, y + 18));              // legs
            d.draw(new Line2D.Double(x + 11, y + 13.5, x + 14, y + 18));
            d.dispose();
        }
    }
}
