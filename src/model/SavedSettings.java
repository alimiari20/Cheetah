package model;

import database.DatabaseManager;
import database.ProfileSync;
import java.io.IOException;
import java.nio.file.Path;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/** Keeps the player's preferences and their copy in the local database the same. */
public final class SavedSettings {
    private SavedSettings() {}

    /** Restores missing preferences from the database once, then copies every change into it. */
    public static void connect(Preferences prefs) throws IOException, BackingStoreException {
        var db = DatabaseManager.forFile(Path.of(System.getProperty("user.home"), ".cheetah-ludo", "history.csv"));
        if (db == null) return;
        ProfileSync.settings(db, prefs);
        prefs.addPreferenceChangeListener(event -> ProfileSync.submit(() -> ProfileSync.settings(db, prefs)));
    }

    /** Writes the preferences to the disk without holding up the screen. */
    public static void flush(Preferences prefs) {
        ProfileSync.submit(prefs::flush);
    }
}
