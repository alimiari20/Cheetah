package view;

import javax.swing.*;
import javax.swing.border.*;

import model.PlayerColor;

import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.metal.DefaultMetalTheme;
import javax.swing.plaf.metal.MetalLookAndFeel;
import java.awt.*;
import java.util.EnumMap;
import java.util.function.Consumer;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/** Prototype-inspired shared palette and cross-platform Swing components. */
public final class Theme {
    private Theme() {}
    /**
     * Semantic Swing colors: Dark Mode, Day Mode, and, where they differ, the same two for the match against the
     * cheetah, which is played at sunset, and for the 2 vs 2 match, which is royal blue and gold in both. Board and character artwork use their own fixed colors.
     */
    enum Tone {
        PAGE_TOP(0x111C30, 0x1D54A6, 0x2E1512, 0xFFD9A8, 0x081634, 0x163F8E),
        PAGE_BOTTOM(0x0B1120, 0x2A6AB6, 0x1C0C0C, 0xFFEFD0, 0x040B1E, 0x0E2D6E),
        BACKGROUND(0x0B1120, 0x143F82, 0x1C0E0B, 0xFFFAEC, 0x040A1C, 0x0A2152),
        SURFACE(0x111C30, 0x1F5FAE, 0x2C1610, 0xFFF0D0, 0x0A1A3E, 0x133576),
        SECONDARY(0x1B2940, 0x174A93, 0x472519, 0xF6DCB0, 0x1A3468, 0x22509C),
        TEXT(0xF8FAFC, 0xFFFFFF, 0xFFF4E2, 0x3A1A0C, 0xF8FAFF, 0xFFFFFF),
        MUTED(0xA5B4CC, 0xD6E8FF, 0xD3AE8C, 0x6E4224, 0xAFC2E4, 0xCFE0FB),
        BORDER(0x344560, 0x7DB8F5, 0x7A4526, 0x8A4B20, 0xB08A3E, 0xE2B454),
        PRIMARY(0xF0C36A, 0x8FD4FF, 0xF2A03D, 0x1A7A4C, 0xE6B850, 0xFFD268),
        ON_PRIMARY(0x0B1120, 0x0B2450, 0x1C0C05, 0xFFFFFF, 0x1A1404, 0x271B04),
        PRIMARY_EDGE(0xF0C36A, 0xE2F5FF, 0xFFD08A, 0x8ADBAA, 0xFFE9B0, 0xFFF3CC),
        BUTTON(0x1B2940, 0x143F82, 0x472519, 0x8A4B20, 0x07122C, 0x0D2A62),
        ON_BUTTON(0xF8FAFC, 0xF2F8FF, 0xFFF4E2, 0xFFF3DC, 0xF6F1E2, 0xFFFAEA),
        BUTTON_EDGE(0x344560, 0x6AA5EC, 0x8A5230, 0xC47F40, 0xA8833C, 0xDDAF50),
        OUTLINE(0x050A14, 0x0B2450, 0x100605, 0x3A1A0C, 0x01040E, 0x040F2C),
        ON_SCENE(0xF0C36A, 0xF2F9FF, 0xFFD08A, 0xFFF6E0, 0xF8FAFF, 0xFFFFFF),
        ACCENT(0xF0C36A, 0xBFE6FF, 0xFFB45E, 0x9A380C, 0xF6D078, 0xFFDF8C),
        SUCCESS(0x83D8B3, 0xCBFFDD, 0x83D8B3, 0x0A6038, 0xA6EBC8, 0xC6F9DC),
        DANGER(0xFF9AA8, 0xFFE1E8, 0xFF9AA8, 0xB01228, 0xFFB0BA, 0xFFD6DC),
        SURPRISE(0xC9A0FF, 0xF1DFFF, 0xC9A0FF, 0x6A2BB0, 0xDCC4FF, 0xEBDCFF),
        RED_TEXT(0xFF8794, 0xFFE1E8, 0xFF8794, 0xB01228, 0xFFB0BA, 0xFFD6DC),
        GREEN_TEXT(0x78D5AD, 0xCBFFDD, 0x78D5AD, 0x0A6038, 0xA6EBC8, 0xC4F7DA),
        YELLOW_TEXT(0xF0C36A, 0xFFE0A2, 0xF0C36A, 0x7A4E00, 0xF6D27A, 0xFFE492),
        BLUE_TEXT(0x8AB9FF, 0xE0EEFF, 0x8AB9FF, 0x1250C0, 0xA9CCFF, 0xD8E8FF),
        SHADOW(new Color(0, 0, 0, 65), new Color(41, 32, 17, 30)),
        SCRIM(new Color(11, 17, 32, 180), new Color(25, 35, 52, 120));

        private final Color dark;
        private final Color light;
        private final Color darkSunset;
        private final Color lightSunset;
        private final Color darkDeluxe;
        private final Color lightDeluxe;

        Tone(int dark, int light, int darkSunset, int lightSunset, int darkDeluxe, int lightDeluxe) {
            this(new Color(dark), new Color(light), new Color(darkSunset), new Color(lightSunset),
                    new Color(darkDeluxe), new Color(lightDeluxe));
        }

        Tone(Color dark, Color light) {
            this(dark, light, dark, light, dark, light);
        }

        Tone(Color dark, Color light, Color darkSunset, Color lightSunset, Color darkDeluxe, Color lightDeluxe) {
            this.dark = dark;
            this.light = light;
            this.darkSunset = darkSunset;
            this.lightSunset = lightSunset;
            this.darkDeluxe = darkDeluxe;
            this.lightDeluxe = lightDeluxe;
        }

        Color color() {
            return switch (look) {
                case BLUE -> darkMode ? dark : light;
                case SUNSET -> darkMode ? darkSunset : lightSunset;
                case DELUXE -> darkMode ? darkDeluxe : lightDeluxe;
            };
        }
    }

    /** The dark ink of the dice and of text on a light team colour: the same in both appearances. */
    static final Color INK = new Color(0x0B1120);
    /** The warm side of a die, the same in both appearances. */
    static final Color DIE = new Color(0xF3D18D);

    private enum Property { FOREGROUND, BACKGROUND, SELECTION, SELECTED_TEXT, CARET, BORDER, CONTENT }
    private static final String STYLES = Theme.class.getName() + ".styles";
    private static boolean darkMode = true;
    private enum Look { BLUE, SUNSET, DELUXE }
    private static Look look = Look.BLUE;

    static boolean isDarkMode() { return darkMode; }

    /** The orange look of the match against the cheetah; the menus and the usual game are blue. It is never saved. */
    static boolean isSunset() { return look == Look.SUNSET; }
    static void setSunset(boolean on) {
        if (isSunset() != on) setLook(on ? Look.SUNSET : Look.BLUE);
    }

    /** The royal blue and gold look of the 2 vs 2 match. It is never saved. */
    static boolean isDeluxe() { return look == Look.DELUXE; }
    static void setDeluxe(boolean on) {
        if (isDeluxe() != on) setLook(on ? Look.DELUXE : Look.BLUE);
    }

    private static void setLook(Look next) {
        look = next;
        restyle();
    }

    public static void initializeSettings() throws java.io.IOException, BackingStoreException {
        var prefs = preferences();
        var db = database.DatabaseManager.forFile(java.nio.file.Path.of(System.getProperty("user.home"), ".cheetah-ludo", "history.csv"));
        if (db == null) return;
        database.ProfileSync.settings(db,prefs);
        prefs.addPreferenceChangeListener(event ->
                database.ProfileSync.submit(() -> database.ProfileSync.settings(db,prefs)));
    }

    static Preferences preferences() {
        return Preferences.userRoot().node("/com/cheetahludo/appearance");
    }

    static boolean loadDarkMode(Preferences preferences) {
        return preferences.getBoolean("darkMode", true);
    }

    static void saveDarkMode(Preferences preferences, boolean dark) throws BackingStoreException {
        preferences.putBoolean("darkMode", dark);
        preferences.flush();
    }

    /** Restore the saved appearance before the first Swing window is built. */
    public static void install() {
        try {
            darkMode = loadDarkMode(preferences());
        } catch (SecurityException | IllegalStateException ignored) {
            darkMode = true;
        }
        installSwingDefaults();
        FamilySettings.load(preferences());
        Messages.install();
    }

    static void setDarkMode(boolean dark) throws BackingStoreException {
        applyAppearance(dark);
        saveDarkMode(preferences(), dark);
    }

    static void applyAppearance(boolean dark) {
        if (darkMode == dark) return;
        darkMode = dark;
        restyle();
    }

    private static void restyle() {
        installSwingDefaults();
        Messages.installSwingLabels();
        for (Window window : Window.getWindows()) {
            if (!window.isDisplayable()) continue;
            SwingUtilities.updateComponentTreeUI(window);
            applyStyles(window);
            Messages.refresh(window);
            window.validate();
            window.repaint();
        }
    }

    private static void applyStyles(Component component) {
        if (component instanceof JComponent swing && swing.getClientProperty(STYLES) instanceof Styles styles) {
            styles.values.values().forEach(Runnable::run);
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) applyStyles(child);
        }
    }

    private static final class Styles {
        private final EnumMap<Property, Runnable> values = new EnumMap<>(Property.class);
    }

    private static void bind(JComponent component, Property property, Runnable apply) {
        Styles styles = (Styles) component.getClientProperty(STYLES);
        if (styles == null) {
            styles = new Styles();
            component.putClientProperty(STYLES, styles);
        }
        styles.values.put(property, apply);
        apply.run();
    }

    private static void bind(JComponent component, Property property, Tone tone, Consumer<Color> setter) {
        bind(component, property, () -> setter.accept(tone.color()));
    }

    static void onAppearance(JComponent component, Runnable apply) {
        bind(component, Property.CONTENT, apply);
    }

    static void foreground(JComponent c, Tone tone) { bind(c, Property.FOREGROUND, tone, c::setForeground); }
    static void background(JComponent c, Tone tone) { bind(c, Property.BACKGROUND, tone, c::setBackground); }
    static void textSelection(javax.swing.text.JTextComponent c) {
        bind(c, Property.SELECTION, Tone.PRIMARY, c::setSelectionColor);
        bind(c, Property.SELECTED_TEXT, Tone.ON_PRIMARY, c::setSelectedTextColor);
        bind(c, Property.CARET, Tone.ACCENT, c::setCaretColor);
    }
    static void tableSelection(JTable c) {
        bind(c, Property.SELECTION, Tone.PRIMARY, c::setSelectionBackground);
        bind(c, Property.SELECTED_TEXT, Tone.ON_PRIMARY, c::setSelectionForeground);
    }
    static void listSelection(JList<?> c) {
        bind(c, Property.SELECTION, Tone.SECONDARY, c::setSelectionBackground);
        bind(c, Property.SELECTED_TEXT, Tone.TEXT, c::setSelectionForeground);
    }
    static void lineBorder(JComponent c, Border padding) {
        bind(c, Property.BORDER, Tone.BORDER, color -> {
            Border line = BorderFactory.createLineBorder(color);
            c.setBorder(padding == null ? line : BorderFactory.createCompoundBorder(line, padding));
        });
    }

    private static ColorUIResource resource(Tone tone) { return new ColorUIResource(tone.color()); }

    /** Install shared defaults before building the Swing component tree. */
    private static void installSwingDefaults() {
        MetalLookAndFeel.setCurrentTheme(new DefaultMetalTheme() {
            @Override protected ColorUIResource getPrimary1() { return resource(Tone.BORDER); }
            @Override protected ColorUIResource getPrimary2() { return resource(Tone.ACCENT); }
            @Override protected ColorUIResource getPrimary3() { return resource(Tone.SECONDARY); }
            @Override protected ColorUIResource getSecondary1() { return resource(Tone.BORDER); }
            @Override protected ColorUIResource getSecondary2() { return resource(Tone.MUTED); }
            @Override protected ColorUIResource getSecondary3() { return resource(Tone.SURFACE); }
            @Override protected ColorUIResource getBlack() { return resource(Tone.TEXT); }
            @Override protected ColorUIResource getWhite() { return resource(Tone.BACKGROUND); }
            @Override public FontUIResource getControlTextFont() { return new FontUIResource(new Font("SansSerif", Font.BOLD, 13)); }   // TextScale resizes these
            @Override public FontUIResource getSystemTextFont() { return new FontUIResource(new Font("SansSerif", Font.PLAIN, 13)); }
            @Override public FontUIResource getUserTextFont() { return getSystemTextFont(); }
        });
        try {
            UIManager.setLookAndFeel(new MetalLookAndFeel());
        } catch (UnsupportedLookAndFeelException ex) {
            throw new IllegalStateException("Could not initialize Swing appearance", ex);
        }

        UIDefaults defaults = UIManager.getLookAndFeelDefaults();
        for (String control : new String[]{"TextField", "PasswordField", "FormattedTextField", "TextArea",
                "List", "Table", "ComboBox"}) {
            defaults.put(control + ".background", resource(Tone.BACKGROUND));
            defaults.put(control + ".foreground", resource(Tone.TEXT));
            defaults.put(control + ".selectionBackground", resource(Tone.PRIMARY));
            defaults.put(control + ".selectionForeground", resource(Tone.ON_PRIMARY));
            defaults.put(control + ".caretForeground", resource(Tone.ACCENT));
        }
        defaults.put("OptionPane.messageForeground", resource(Tone.TEXT));
        defaults.put("Button.background", resource(Tone.SECONDARY));
        defaults.put("Button.foreground", resource(Tone.TEXT));
        defaults.put("Button.select", resource(Tone.BORDER));
        defaults.put("Button.focus", resource(Tone.ACCENT));
        defaults.put("Button.disabledText", resource(Tone.MUTED));
        defaults.put("Menu.selectionForeground", resource(Tone.TEXT));
        defaults.put("MenuItem.selectionForeground", resource(Tone.TEXT));
        defaults.put("RadioButton.focus", resource(Tone.ACCENT));
        defaults.put("ProgressBar.selectionBackground", resource(Tone.TEXT));
        defaults.put("ProgressBar.selectionForeground", resource(Tone.ON_PRIMARY));
        defaults.put("ScrollBar.thumb", resource(Tone.BORDER));
        defaults.put("ComboBoxUI", ChoiceBox.class.getName());
        defaults.put("ScrollBarUI", SlimScrollBar.class.getName());
    }

    static Tone playerText(PlayerColor color) {
        return switch (color) {
            case RED -> Tone.RED_TEXT;
            case GREEN -> Tone.GREEN_TEXT;
            case YELLOW -> Tone.YELLOW_TEXT;
            case BLUE -> Tone.BLUE_TEXT;
        };
    }

    static Color teamInk(Color team) {
        return team.getGreen() < 120 ? Color.WHITE : INK;
    }

    /** The team colour of the chosen accessibility colour profile (the original colours by default). */
    public static Color player(PlayerColor color) {
        return Accessibility.color(color);
    }
    public static Color light(Color c) { return blend(c,Color.WHITE,.82f); }
    public static Color blend(Color a, Color b,float k) {
        k=Math.max(0,Math.min(1,k));
        return new Color((int)(a.getRed()*(1-k)+b.getRed()*k),(int)(a.getGreen()*(1-k)+b.getGreen()*k),
                (int)(a.getBlue()*(1-k)+b.getBlue()*k));
    }
    /** A font of the game: its size, family and weight follow the accessibility text settings (see TextScale). */
    public static Font font(float size,int style){return TextScale.font(size,style);}
    static JLabel label(String text, int size, int weight, Tone tone) {
        JLabel label = label(text, size, weight, tone.color());
        foreground(label, tone);
        return label;
    }
    public static JLabel label(String text,int size,int weight,Color color){
        JLabel l=new JLabel();Messages.set(l,text);l.setFont(font(size,weight));l.setForeground(color);return l;
    }
    public static JButton button(String text,boolean primary){return new UiKit.GlowButton(text,primary?UiKit.Kind.GOLD:UiKit.Kind.BLUE);}
    public static JPanel surface(LayoutManager layout,int pad) {
        JPanel p=new UiKit.GlassCard(layout);
        p.setBorder(new EmptyBorder(pad,pad,pad,pad));
        return p;
    }
}
