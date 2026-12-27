package view;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.util.prefs.BackingStoreException;

import static view.Theme.Tone.*;

/** Shared appearance and language controls for the frame and modal windows. */
final class GlobalHeader extends JPanel {
    private final JToggleButton theme = new ThemeSwitch();
    private final JComboBox<String> language = new JComboBox<>(new String[]{"English", "עברית"});
    private final JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
    private boolean syncing;
    /** The switch (28 pixels high) may grow to 35 pixels in the game's top row. */
    static final double GAME_ROW_FACTOR = 1.25;

    GlobalHeader() {
        super(new BorderLayout(10, 0));
        setBorder(new EmptyBorder(0, 4, 0, 6));
        Theme.background(this, SURFACE);
        language.setPreferredSize(new Dimension(84, 28));          // narrow: "English" / "עברית" and the arrow still fit
        controls.setOpaque(false);
        controls.add(theme);
        controls.add(language);
        add(controls, BorderLayout.EAST);
        Theme.onAppearance(this, this::sync);
        Messages.bind(this, this::sync);
        theme.addActionListener(event -> change(() -> Theme.setDarkMode(theme.isSelected())));
        language.addActionListener(event -> {
            boolean hebrew = language.getSelectedIndex() == 1;
            if (hebrew != Messages.isHebrew()) change(() -> Messages.select(hebrew));
        });
    }

    /**
     * The game screen has no header row (the board gets that height): it shows the day/night switch and the
     * language box itself, in {@code slot} at the top of its right column. A null slot puts them back in this row.
     */
    void lendControls(Container slot) {
        Container target = slot == null ? this : slot;
        if (controls.getParent() == target) return;
        Container old = controls.getParent();
        if (old != null) old.remove(controls);
        target.add(controls, slot == null ? BorderLayout.EAST : BorderLayout.LINE_END);
        // the game's top row is 36 pixels high: there the switch grows with Larger buttons, but no taller than the row
        theme.putClientProperty(TextScale.MAX_FACTOR, slot == null ? null : GAME_ROW_FACTOR);
        TextScale.apply(theme);
        setVisible(slot == null);
        for (Container c : new Container[]{old, target}) if (c != null) { c.revalidate(); c.repaint(); }
    }

    /** The day/night switch and the language box, wherever they are shown now. */
    Component controls() {
        return controls;
    }

    private void sync() {
        syncing = true;
        try {
            boolean dark = Theme.isDarkMode();
            theme.setSelected(dark);
            String action = Messages.get(dark ? "Switch to Day Mode" : "Switch to Dark Mode");
            theme.setToolTipText(action);
            theme.getAccessibleContext().setAccessibleName(action);
            language.getAccessibleContext().setAccessibleName(Messages.get("Language"));
            language.setSelectedIndex(Messages.isHebrew() ? 1 : 0);
        } finally {
            syncing = false;
        }
    }

    private void change(PreferenceChange change) {
        if (syncing) return;
        try {
            change.apply();
        } catch (BackingStoreException | SecurityException | IllegalStateException error) {
            Dialogs.showMessageDialog(this, "The change applies to this session. Saving the preference failed.");
        }
    }

    @FunctionalInterface
    private interface PreferenceChange { void apply() throws BackingStoreException; }

    private static final class ThemeSwitch extends JToggleButton {
        ThemeSwitch() {
            setPreferredSize(new Dimension(68, 28));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = MenuStyle.smooth(graphics);
            int width=getWidth(), height=getHeight();
            g.setColor(SECONDARY.color());
            g.fillRoundRect(1,1,width-3,height-3,24,24);
            g.setColor((hasFocus()||getModel().isRollover()?ACCENT:BORDER).color());
            g.drawRoundRect(1,1,width-3,height-3,24,24);
            g.setColor(PRIMARY.color());
            g.fillRoundRect(isSelected()?width/2:3,3,width/2-4,height-7,20,20);
            int cy=height/2-1, sun=width/4, moon=width*3/4-1;
            g.setColor((isSelected()?TEXT:ON_PRIMARY).color());
            g.fillOval(sun-4,cy-4,8,8);
            g.setStroke(new BasicStroke(1.1f));
            for(int i=0;i<8;i++){
                double a=i*Math.PI/4;
                g.drawLine(sun+(int)Math.round(5.5*Math.cos(a)),cy+(int)Math.round(5.5*Math.sin(a)),
                        sun+(int)Math.round(8*Math.cos(a)),cy+(int)Math.round(8*Math.sin(a)));
            }
            g.setColor((isSelected()?ON_PRIMARY:TEXT).color());
            Area crescent=new Area(new Ellipse2D.Double(moon-7,cy-7,14,14));
            crescent.subtract(new Area(new Ellipse2D.Double(moon-2,cy-9,12,12)));
            g.fill(crescent);
            g.dispose();
        }
    }

    static JPanel wrap(Component body, GlobalHeader header) {
        JPanel shell = new JPanel(new BorderLayout());
        shell.add(header, BorderLayout.NORTH);
        shell.add(body, BorderLayout.CENTER);
        return shell;
    }

    /** At the start of the row: the way back, and the name of the page or prompt. A null part is left out. */
    private void lead(Runnable back, String title) {
        JPanel lead = UiKit.transparent(new FlowLayout(FlowLayout.CENTER, 8, 4));
        if (back != null) {
            JButton arrow = Theme.button("← BACK", false);
            arrow.setPreferredSize(new Dimension(120, 38));
            arrow.addActionListener(event -> back.run());
            lead.add(arrow);
        }
        if (title != null) lead.add(Theme.label(title, 14, Font.BOLD, TEXT));
        Messages.bind(lead, () -> {                            // where reading starts, with the switch and the language opposite
            add(lead, Messages.isHebrew() ? BorderLayout.EAST : BorderLayout.WEST);
            add(controls, Messages.isHebrew() ? BorderLayout.WEST : BorderLayout.EAST);
        });
    }

    static void install(JDialog dialog, Container body) { install(dialog, body, false); }

    /** @param named shows the title of the dialog in this row, for a dialog whose content has no heading */
    static void install(JDialog dialog, Container body, boolean named) {
        String title = dialog.getTitle();
        GlobalHeader header = new GlobalHeader();
        // The shop has room for the full language name even at maximum text size.
        if (java.util.Arrays.stream(body.getComponents()).anyMatch(ShopPage.class::isInstance))
            header.language.setPreferredSize(null);
        boolean page = dialog instanceof GameDialog game && game.isPage();
        if (page || named) header.lead(page ? ((GameDialog) dialog)::goBack : null, named ? title : null);
        JPanel shell = wrap(page ? new GameDialog.PageBody((GameDialog) dialog, body) : body, header);
        Messages.bind(shell, () -> dialog.setTitle(Messages.get(title)));
        dialog.setContentPane(shell);
        Messages.refresh(dialog);
    }
}
