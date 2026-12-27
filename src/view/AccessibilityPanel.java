package view;

import model.PlayerColor;

import javax.swing.AbstractAction;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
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
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.KeyStroke;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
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
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.ComponentListener;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import static view.Theme.Tone.*;

/**
 * The ♿ button of the game screen and the accessibility sidebar it opens. The sidebar stands at the side of the
 * window (the side of the button, so it covers the dice column and not the board) and stays open while the player
 * plays, so every change is seen at once on the board. Its settings are in sections that open and close:
 * quick profiles, board and zoom, heroes and symbols, colours, text, visual help and comfort.
 * Every change is saved at once ({@link Accessibility}). The sidebar closes with Esc, its close button or the ♿ button.
 * Raghad Tarabeh, Iteration 3 (bonus).
 */
final class AccessibilityPanel {
    static final String BUTTON_TEXT = "Accessibility settings (Alt+A)";
    private static final int FADE_MILLIS = 160;
    private static final String SYNC = "AccessibilityPanel.sync";

    private AccessibilityPanel() {}

    /** The ♿ button for the game's top row. */
    static JButton button() {
        Accessibility.load();
        JButton open = Theme.button("", false);
        open.setIcon(new AccessIcon());
        open.setPreferredSize(new Dimension(48, 30));
        open.setFocusable(false);                       // Space and Enter keep rolling the dice
        open.setMnemonic(KeyEvent.VK_A);               // Alt+A opens the sidebar from the keyboard
        Messages.bind(open, () -> {
            open.setToolTipText(Messages.get(BUTTON_TEXT));
            open.getAccessibleContext().setAccessibleName(Messages.get(BUTTON_TEXT));
        });
        open.addActionListener(e -> show(open));
        return open;
    }

    /** Opens the sidebar at the side of the window (or closes it when it is already open). */
    static JDialog show(JComponent anchor) {
        Window owner = SwingUtilities.getWindowAncestor(anchor);
        JDialog open = openPanel(owner);
        if (open != null) {
            close(open);
            return null;
        }
        JDialog panel = build(owner);
        place(panel, owner);
        follow(panel, owner);
        fadeIn(panel);
        return panel;
    }

    /** The sidebar of this window when it is open, else null. */
    static JDialog openPanel(Window owner) {
        for (Window window : owner == null ? new Window[0] : owner.getOwnedWindows()) {
            if (window instanceof JDialog open && open.isShowing()
                    && Boolean.TRUE.equals(open.getRootPane().getClientProperty(AccessibilityPanel.class))
                    && !Boolean.TRUE.equals(open.getRootPane().getClientProperty("closing"))) return open;
        }
        return null;
    }

    static JDialog build(Window owner) {
        JDialog dialog = new JDialog(owner);
        dialog.setUndecorated(true);
        dialog.setModal(false);
        dialog.getRootPane().putClientProperty(AccessibilityPanel.class, Boolean.TRUE);
        Messages.bind(dialog.getRootPane(), () -> dialog.getAccessibleContext().setAccessibleName(Messages.get("ACCESSIBILITY")));

        UiKit.GlassCard root = new UiKit.GlassCard(new BorderLayout(0, 10));
        root.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ACCENT.color(), 2, true), new EmptyBorder(12, 14, 12, 14)));
        List<Runnable> syncs = new ArrayList<>();
        root.putClientProperty(SYNC, syncs);

        // heading: icon, title and close button
        JPanel heading = UiKit.transparent(new BorderLayout(10, 0));
        JLabel title = Theme.label("ACCESSIBILITY", 17, Font.BOLD, TEXT);
        title.setIcon(new AccessIcon());
        title.setIconTextGap(10);
        heading.add(title, BorderLayout.CENTER);
        JButton close = Theme.button("✕", false);
        close.setPreferredSize(new Dimension(44, 30));
        Messages.bind(close, () -> {
            close.getAccessibleContext().setAccessibleName(Messages.get("Close (Esc)"));
            close.setToolTipText(Messages.get("Close (Esc)"));
        });
        close.addActionListener(e -> close(dialog));
        heading.add(close, BorderLayout.LINE_END);
        root.add(heading, BorderLayout.NORTH);

        JPanel body = UiKit.transparent();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));

        // 1. heroes and symbols
        section(body, "HEROES AND SYMBOLS", false,
                slider(syncs, Accessibility.Size.TOKEN_SIZE),
                slider(syncs, Accessibility.Size.SYMBOL_SIZE),
                toggle(syncs, Accessibility.Option.SYMBOLS),
                hint("A symbol on every hero, castle, home path, player card and in LAST MOVES."),
                toggle(syncs, Accessibility.Option.PATTERNS));

        // 2. colours, with the live preview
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
        syncs.add(() -> profiles.setSelectedItem(Accessibility.profile()));
        Preview preview = new Preview();
        Accessibility.whenChanged(preview, Component::repaint);
        section(body, "COLOURS", false, profileLabel, profiles,
                hint("New team colours that stay apart for this kind of colour blindness."), preview);

        // 3. text and buttons
        section(body, "TEXT AND BUTTONS", false,
                slider(syncs, Accessibility.Size.TEXT_SIZE),
                toggle(syncs, Accessibility.Option.BOLD_TEXT),
                toggle(syncs, Accessibility.Option.READABLE_FONT),
                toggle(syncs, Accessibility.Option.LARGE_BUTTONS));

        // 4. comfort
        JCheckBox dark = new JCheckBox();
        styleSwitch(dark, "Dark mode");
        dark.setSelected(Theme.isDarkMode());
        dark.addActionListener(e -> {
            try {
                Theme.setDarkMode(dark.isSelected());
            } catch (java.util.prefs.BackingStoreException ignored) {
                // the look still changes for this game
            }
        });
        syncs.add(() -> dark.setSelected(Theme.isDarkMode()));
        section(body, "COMFORT", false, dark,
                toggle(syncs, Accessibility.Option.REDUCE_MOTION),
                toggle(syncs, Accessibility.Option.READ_ALOUD),
                hint("A question also has a READ button. The S key starts and stops the voice."));
        JPanel top = UiKit.transparent(new BorderLayout());        // the sections keep their own height at the top
        top.add(body, BorderLayout.NORTH);
        JScrollPane scroll = FitWidthPanel.scroll(top);            // as wide as the sidebar, scrolls up and down
        root.add(scroll, BorderLayout.CENTER);

        JButton reset = Theme.button("RESET ALL SETTINGS", false);
        reset.addActionListener(e -> Accessibility.reset());
        root.add(reset, BorderLayout.SOUTH);
        Accessibility.whenChanged(root, AccessibilityPanel::sync);

        dialog.setContentPane(root);
        Messages.bind(root, () -> {});
        Messages.refresh(dialog);
        TextScale.apply(root);

        // Esc closes the sidebar
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        root.getActionMap().put("close", new AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { close(dialog); }
        });
        dialog.setFocusableWindowState(true);
        return dialog;
    }

    /** Shows the settings again after a profile, a reset or a change made somewhere else (zoom keys, F11). */
    @SuppressWarnings("unchecked")
    private static void sync(JComponent root) {
        Object list = root.getClientProperty(SYNC);
        if (list instanceof List<?> syncs) for (Object sync : syncs) ((Runnable) sync).run();
    }

    /** A section with a heading button that opens and closes it. */
    /** Client property of the sidebar body: every section and its heading, so only one is open at a time. */
    private static final String SECTIONS = "AccessibilityPanel.sections";

    private static void section(JPanel body, String title, boolean open, JComponent... parts) {
        JPanel content = UiKit.transparent();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBorder(new EmptyBorder(4, 6, 10, 6));
        for (JComponent part : parts) {
            part.setAlignmentX(Component.LEFT_ALIGNMENT);
            content.add(part);
            content.add(Box.createVerticalStrut(6));
        }
        content.setVisible(open);
        JButton heading = new JButton();
        heading.setContentAreaFilled(false);
        heading.setBorder(new EmptyBorder(8, 2, 6, 2));
        heading.setHorizontalAlignment(javax.swing.SwingConstants.LEADING);
        heading.setFont(Theme.font(13, Font.BOLD));
        Theme.foreground(heading, ACCENT);
        Messages.bind(heading, () -> {
            heading.setText((content.isVisible() ? "▾  " : "▸  ") + Messages.get(title));
            heading.getAccessibleContext().setAccessibleDescription(Messages.get(content.isVisible() ? "Open" : "Closed"));
        });
        @SuppressWarnings("unchecked")
        java.util.Map<JComponent, JButton> sections = (java.util.Map<JComponent, JButton>) body.getClientProperty(SECTIONS);
        if (sections == null) body.putClientProperty(SECTIONS, sections = new java.util.LinkedHashMap<>());
        sections.put(content, heading);
        java.util.Map<JComponent, JButton> all = sections;
        heading.addActionListener(e -> {
            boolean opening = !content.isVisible();
            if (opening) all.forEach((other, otherHeading) -> {    // one section open at a time
                if (other != content && other.isVisible()) {
                    other.setVisible(false);
                    Messages.refresh(otherHeading);
                }
            });
            content.setVisible(opening);
            Messages.refresh(heading);
            body.revalidate();
            body.repaint();
        });
        JPanel line = UiKit.transparent(new BorderLayout());
        line.add(heading, BorderLayout.CENTER);
        line.setAlignmentX(Component.LEFT_ALIGNMENT);
        line.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(128, 140, 180)));   // a thin line above each section
        body.add(line);
        content.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(content);
    }

    /** An on/off switch for one setting. */
    private static JCheckBox toggle(List<Runnable> syncs, Accessibility.Option option) {
        JCheckBox box = new JCheckBox();
        styleSwitch(box, option.label);
        box.setSelected(Accessibility.on(option));
        box.addActionListener(e -> Accessibility.set(option, box.isSelected()));
        syncs.add(() -> box.setSelected(Accessibility.on(option)));
        return box;
    }

    private static void styleSwitch(JCheckBox box, String text) {
        box.setOpaque(false);
        box.setFont(Theme.font(13, Font.PLAIN));
        Theme.foreground(box, TEXT);
        box.setIcon(new SwitchIcon(false));
        box.setSelectedIcon(new SwitchIcon(true));
        box.setIconTextGap(10);
        Messages.bind(box, () -> {
            box.setText("<html><div style='width: 205px'>" + escape(Messages.get(text)) + "</div></html>");
            box.getAccessibleContext().setAccessibleName(Messages.get(text));
        });
    }

    /** A slider over the steps of one size, with its name and value above it. */
    private static JPanel slider(List<Runnable> syncs, Accessibility.Size size) {
        JPanel row = UiKit.transparent(new BorderLayout(0, 2));
        JLabel name = Theme.label(size.label, 13, Font.BOLD, TEXT);
        JLabel value = Theme.label("", 13, Font.BOLD, ACCENT);
        JPanel top = UiKit.transparent(new BorderLayout());
        top.add(name, BorderLayout.LINE_START);
        top.add(value, BorderLayout.LINE_END);
        JSlider slider = new JSlider(0, size.steps.length - 1, indexOf(size, Accessibility.size(size)));
        slider.setOpaque(false);
        slider.setSnapToTicks(true);
        slider.setPaintTicks(true);
        slider.setMajorTickSpacing(1);
        Theme.foreground(slider, TEXT);
        IntSupplier shownValue = () -> size.steps[slider.getValue()];
        Runnable showValue = () -> value.setText(shownValue.getAsInt() + " %");
        Messages.bind(slider, () -> {
            slider.getAccessibleContext().setAccessibleName(Messages.get(size.label));
            showValue.run();
        });
        IntConsumer apply = index -> Accessibility.set(size, size.steps[index]);
        slider.addChangeListener(e -> {
            showValue.run();
            if (!slider.getValueIsAdjusting()) apply.accept(slider.getValue());
        });
        syncs.add(() -> slider.setValue(indexOf(size, Accessibility.size(size))));
        name.setLabelFor(slider);
        row.add(top, BorderLayout.NORTH);
        row.add(slider, BorderLayout.CENTER);
        return row;
    }


    private static int indexOf(Accessibility.Size size, int value) {
        for (int i = 0; i < size.steps.length; i++) if (size.steps[i] == value) return i;
        return 0;
    }

    /** A short help line that wraps (Hebrew texts are longer). */
    private static JLabel hint(String text) {
        JLabel hint = new JLabel();
        hint.setFont(Theme.font(11, Font.PLAIN));
        Theme.foreground(hint, MUTED);
        Messages.bind(hint, () -> hint.setText("<html><div style='width: 235px' align='" + (Messages.isHebrew() ? "right" : "left") + "'>"
                + escape(Messages.get(text)) + "</div></html>"));
        return hint;
    }

    private static String escape(String text) { return text.replace("&", "&amp;").replace("<", "&lt;"); }

    /** At the side of the window where the ♿ button is (the left, the right in Hebrew), as tall as the window. */
    static void place(JDialog panel, Window owner) {
        panel.pack();
        if (owner == null || !owner.isShowing()) {
            panel.setSize(new Dimension(Math.max(panel.getWidth(), 420), Math.min(panel.getHeight(), 760)));
            panel.setLocationRelativeTo(owner);
            return;
        }
        Component content = owner instanceof javax.swing.RootPaneContainer c ? c.getContentPane() : owner;
        Point at = content.getLocationOnScreen();
        int width = (int) Math.round(400 * Math.min(TextScale.textFactor(), 1.5));
        int height = content.getHeight();
        int x = Messages.isHebrew() ? at.x + content.getWidth() - width : at.x;
        panel.setBounds(x, at.y, width, height);
        panel.validate();
    }

    /** Keeps the sidebar at the side of the window when the window moves or changes size. */
    private static void follow(JDialog panel, Window owner) {
        if (owner == null) return;
        ComponentListener keep = new ComponentAdapter() {
            @Override public void componentMoved(ComponentEvent e) { if (panel.isDisplayable()) place(panel, owner); }
            @Override public void componentResized(ComponentEvent e) { if (panel.isDisplayable()) place(panel, owner); }
        };
        owner.addComponentListener(keep);
        panel.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) { owner.removeComponentListener(keep); }
        });
    }

    private static boolean canFade(JDialog panel) {
        if (Accessibility.on(Accessibility.Option.REDUCE_MOTION)) return false;
        GraphicsDevice device = panel.getGraphicsConfiguration().getDevice();
        return device.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.TRANSLUCENT);
    }

    /** A short fade in (skipped with Reduce motion, or where the screen cannot fade a window). */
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

    /** An on/off switch: a rounded track with a knob, green with a tick when on. */
    static final class SwitchIcon implements Icon {
        private final boolean on;

        SwitchIcon(boolean on) { this.on = on; }

        @Override public int getIconWidth() { return 40; }
        @Override public int getIconHeight() { return 22; }

        @Override public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D d = (Graphics2D) g.create();
            d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            d.setColor(on ? new Color(20, 150, 100) : new Color(90, 98, 125));
            d.fill(new RoundRectangle2D.Double(x, y + 1, 40, 20, 20, 20));
            d.setColor(new Color(14, 18, 40));
            d.setStroke(new BasicStroke(1.5f));
            d.draw(new RoundRectangle2D.Double(x, y + 1, 40, 20, 20, 20));
            double knob = on ? x + 21 : x + 3;
            d.setColor(Color.WHITE);
            d.fill(new Ellipse2D.Double(knob, y + 4, 16, 14));
            if (on) {                                          // a tick: on/off is not shown by colour alone
                d.setColor(new Color(20, 150, 100));
                d.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                d.draw(new Line2D.Double(knob + 4, y + 11, knob + 7, y + 14));
                d.draw(new Line2D.Double(knob + 7, y + 14, knob + 12, y + 7));
            }
            if (c instanceof AbstractButton b && b.hasFocus()) {   // visible keyboard focus
                d.setColor(ACCENT.color());
                d.setStroke(new BasicStroke(2f));
                d.draw(new RoundRectangle2D.Double(x - 2, y - 1, 44, 24, 24, 24));
            }
            d.dispose();
        }
    }

    /** Live preview: the four heroes in the chosen colours, each with its symbol, pattern and name. */
    static final class Preview extends JPanel {
        private static final PlayerColor[] TEAMS = {PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE};

        Preview() {
            setOpaque(false);
            setPreferredSize(new Dimension(360, 104));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 104));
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
                Color card = Theme.blend(color, Color.WHITE, .55f);
                var box = new RoundRectangle2D.Double(cx - slot / 2 + 4, 2, slot - 8, 72, 12, 12);
                d.setColor(card);
                d.fill(box);
                if (Accessibility.on(Accessibility.Option.PATTERNS)) PlayerSymbols.pattern(d, team, box, 30, card);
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
