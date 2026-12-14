package view;

import model.PlayerColor;

import java.awt.Color;
import java.awt.Component;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/**
 * Accessibility settings of this computer: a colour profile for the four teams and the player symbols.
 * Every team colour of the game comes from {@link Theme#player}, which reads the profile here, so a new
 * profile changes the board, the heroes, the castles, the paths, the cards and the texts at once.
 * The palettes are real colours chosen to stay apart for each kind of colour blindness (no simulation filter);
 * AccessibilityTest checks them with the Machado (2009) simulation.
 * The choice is saved with the other appearance settings and restored when the game starts.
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

    private static final String PROFILE_KEY = "accessibility.profile", SYMBOLS_KEY = "accessibility.symbols";
    private static Profile profile = Profile.DEFAULT;
    private static boolean symbols;
    private static Preferences settings;
    /** Screens to update after a change. Weak keys: a closed window does not stay in memory. */
    private static final Map<Component, Consumer<Component>> listeners = new WeakHashMap<>();

    private Accessibility() {}

    /** Reads the saved choice (once, from the appearance settings). */
    static void load() {
        if (settings == null) load(Theme.preferences());
    }

    static void load(Preferences from) {
        settings = from;
        try {
            profile = parse(from.get(PROFILE_KEY, Profile.DEFAULT.name()));
            symbols = from.getBoolean(SYMBOLS_KEY, false);
        } catch (SecurityException | IllegalStateException ignored) {
            profile = Profile.DEFAULT;
            symbols = false;
        }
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

    static boolean symbols() {
        load();
        return symbols;
    }

    /** The colour of a team in the chosen profile. */
    static Color color(PlayerColor team) {
        load();
        return profile.color(team);
    }

    static void setProfile(Profile chosen) {
        if (chosen == null || chosen == profile) return;
        profile = chosen;
        saveAndNotify();
    }

    static void setSymbols(boolean on) {
        if (on == symbols) return;
        symbols = on;
        saveAndNotify();
    }

    /** Back to the original colours without symbols. */
    static void reset() {
        if (profile == Profile.DEFAULT && !symbols) return;
        profile = Profile.DEFAULT;
        symbols = false;
        saveAndNotify();
    }

    /** A value that changes whenever the look of the teams changes (for cached images). */
    static int key() { return profile.ordinal() * 2 + (symbols ? 1 : 0); }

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
                settings.putBoolean(SYMBOLS_KEY, symbols);
                settings.flush();
            } catch (BackingStoreException | SecurityException | IllegalStateException ignored) {
                // the choice still works for this game even if it cannot be saved
            }
        }
        List<Map.Entry<Component, Consumer<Component>>> updates;
        synchronized (listeners) {
            updates = List.copyOf(listeners.entrySet());
        }
        for (var update : updates) update.getValue().accept(update.getKey());
    }
}
