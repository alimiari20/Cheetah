package view;

import model.PlayerColor;

import java.awt.Color;
import java.awt.Component;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/**
 * Accessibility settings of this computer, in one place: the colour profile of the four teams, on/off options
 * ({@link Option}) and sizes ({@link Size}). Every screen reads them from here and is told after each change
 * ({@link #whenChanged}), so a change shows at once. Every team colour of the game comes from {@link Theme#player},
 * which reads the profile here. The palettes are real colours chosen to stay apart for each kind of colour
 * blindness (no simulation filter); AccessibilityTest checks them with the Machado (2009) simulation.
 * The settings are saved with the other appearance settings and restored when the game starts.
 * These are only settings of how the game looks: they never change a rule, a die or a move.
 * Raghad Tarabeh, Iteration 3 (bonus).
 */
final class Accessibility {

    /** Colour profiles. The four colours are in team order RED, GREEN, YELLOW, BLUE. */
    enum Profile {
        DEFAULT("Default (original colours)", 0xE61832, 0x069E67, 0xFFB30D, 0x1B6FEC),
        PROTANOPIA("Protanopia (red-blind)", 0xC84600, 0x78C8F0, 0xFAE650, 0x1937A0),
        DEUTERANOPIA("Deuteranopia (green-blind)", 0xB43200, 0x64BEFF, 0xFFEB5A, 0x1E1E64),
        TRITANOPIA("Tritanopia (blue-blind)", 0xE62828, 0x28BEC8, 0xFAA0D2, 0x3C145A),
        ACHROMATOPSIA("Achromatopsia (greyscale)", 0x232323, 0x696969, 0xF0F0F0, 0xAFAFAF);

        final String label;
        private final Color[] colors;

        Profile(String label, int red, int green, int yellow, int blue) {
            this.label = label;
            this.colors = new Color[]{new Color(red), new Color(green), new Color(yellow), new Color(blue)};
        }

        Color color(PlayerColor team) {
            return colors[switch (team) {
                case RED -> 0;
                case GREEN -> 1;
                case YELLOW -> 2;
                case BLUE -> 3;
            }];
        }
    }

    /** On/off settings, each with its label in the panel and its value before anything is changed. */
    enum Option {
        SYMBOLS("Player symbols: Red ◆  Green ▲  Blue ●  Yellow ■", false),
        PATTERNS("Player patterns: Red stripes, Green dots, Blue lines, Yellow grid", false),
        BOLD_TEXT("Bold text", false),
        READABLE_FONT("Readable font (Verdana)", false),
        LARGE_BUTTONS("Larger buttons", false),
        REDUCE_MOTION("Reduce motion (no walking, blinking or pulsing)", false);

        final String label;
        final boolean standard;

        Option(String label, boolean standard) {
            this.label = label;
            this.standard = standard;
        }

        String key() { return "accessibility." + name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** Sizes in percent, each with its allowed steps; the first step is the default. */
    enum Size {
        TOKEN_SIZE("Hero size", 100, 110, 120, 130),
        SYMBOL_SIZE("Symbol and icon size", 100, 125, 150, 175, 200),
        TEXT_SIZE("Text size", 100, 125, 150, 175, 200);

        final String label;
        final int[] steps;

        Size(String label, int... steps) {
            this.label = label;
            this.steps = steps;
        }

        int standard() { return steps[0]; }

        /** The allowed step nearest to {@code value}. */
        int snap(int value) {
            int best = steps[0];
            for (int step : steps) if (Math.abs(step - value) < Math.abs(best - value)) best = step;
            return best;
        }

        /** The next step up (+1) or down (-1), staying inside the steps. */
        int next(int value, int direction) {
            int at = 0;
            for (int i = 0; i < steps.length; i++) if (steps[i] == snap(value)) at = i;
            return steps[Math.max(0, Math.min(steps.length - 1, at + direction))];
        }

        String key() { return "accessibility." + name().toLowerCase(java.util.Locale.ROOT); }
    }

    private static final String PROFILE_KEY = "accessibility.profile";
    private static Profile profile = Profile.DEFAULT;
    private static final Map<Option, Boolean> options = new EnumMap<>(Option.class);
    private static final Map<Size, Integer> sizes = new EnumMap<>(Size.class);
    private static Preferences settings;
    /** Screens to update after a change. Weak keys: a closed window does not stay in memory. */
    private static final Map<Component, Consumer<Component>> listeners = new WeakHashMap<>();

    static {
        defaults();
    }

    private Accessibility() {}

    private static void defaults() {
        profile = Profile.DEFAULT;
        for (Option option : Option.values()) options.put(option, option.standard);
        for (Size size : Size.values()) sizes.put(size, size.standard());
    }

    /** Reads the saved choice (once, from the appearance settings). */
    static void load() {
        if (settings == null) load(Theme.preferences());
    }

    static void load(Preferences from) {
        settings = from;
        defaults();
        try {
            profile = parse(from.get(PROFILE_KEY, Profile.DEFAULT.name()));
            for (Option option : Option.values()) options.put(option, from.getBoolean(option.key(), option.standard));
            for (Size size : Size.values()) sizes.put(size, size.snap(from.getInt(size.key(), size.standard())));
        } catch (SecurityException | IllegalStateException ignored) {
            defaults();
        }
        TextScale.settle();                                  // the fonts made from now on carry this text size
    }

    private static Profile parse(String name) {
        try {
            return Profile.valueOf(name);
        } catch (IllegalArgumentException unknown) {
            return Profile.DEFAULT;
        }
    }

    static Profile profile() {
        load();
        return profile;
    }

    static boolean on(Option option) {
        load();
        return options.get(option);
    }

    static int size(Size size) {
        load();
        return sizes.get(size);
    }

    /** A size as a factor: 125 % gives 1.25. */
    static double factor(Size size) { return size(size) / 100.0; }

    static boolean symbols() { return on(Option.SYMBOLS); }

    /** The colour of a team in the chosen profile. */
    static Color color(PlayerColor team) {
        load();
        return profile.color(team);
    }

    static void setProfile(Profile chosen) {
        load();
        if (chosen == null || chosen == profile) return;
        profile = chosen;
        saveAndNotify();
    }

    static void set(Option option, boolean on) {
        load();
        if (options.get(option) == on) return;
        options.put(option, on);
        saveAndNotify();
    }

    static void set(Size size, int value) {
        load();
        int snapped = size.snap(value);
        if (sizes.get(size) == snapped) return;
        sizes.put(size, snapped);
        saveAndNotify();
    }

    static void setSymbols(boolean on) { set(Option.SYMBOLS, on); }

    /** Back to the original look: every setting to its default. */
    static void reset() {
        load();
        Profile before = profile;
        Map<Option, Boolean> oldOptions = new EnumMap<>(options);
        Map<Size, Integer> oldSizes = new EnumMap<>(sizes);
        defaults();
        if (before == profile && oldOptions.equals(options) && oldSizes.equals(sizes)) return;
        saveAndNotify();
    }

    /** True when nothing differs from the defaults. */
    static boolean isDefault() {
        load();
        if (profile != Profile.DEFAULT) return false;
        for (Option option : Option.values()) if (options.get(option) != option.standard) return false;
        for (Size size : Size.values()) if (sizes.get(size) != size.standard()) return false;
        return true;
    }

    /** A value that changes whenever the look of the board changes (for cached images). */
    static int key() {
        load();
        return Objects.hash(profile, options, sizes);
    }

    /**
     * Calls {@code update} with {@code owner} after every change while the owner exists.
     * The update must not hold the owner itself (use a method reference such as {@code GameFrame::restyle}).
     */
    @SuppressWarnings("unchecked")
    static <T extends Component> void whenChanged(T owner, Consumer<T> update) {
        synchronized (listeners) {
            listeners.put(owner, (Consumer<Component>) update);
        }
    }

    private static void saveAndNotify() {
        if (settings != null) {
            try {
                settings.put(PROFILE_KEY, profile.name());
                for (Option option : Option.values()) settings.putBoolean(option.key(), options.get(option));
                for (Size size : Size.values()) settings.putInt(size.key(), sizes.get(size));
                settings.flush();
            } catch (BackingStoreException | SecurityException | IllegalStateException ignored) {
                // the choice still works for this game even if it cannot be saved
            }
        }
        TextScale.applyAll();
        List<Map.Entry<Component, Consumer<Component>>> updates;
        synchronized (listeners) {
            updates = List.copyOf(listeners.entrySet());
        }
        for (var update : updates) update.getValue().accept(update.getKey());
    }
}
