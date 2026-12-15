package database;

import java.io.IOException;
import java.util.concurrent.*;
import java.util.prefs.*;

/** Serialized projections. Durable source files are retried on the next startup. */
public final class ProfileSync {
    private ProfileSync() {}
    private static final ThreadPoolExecutor worker = new ThreadPoolExecutor(0, 1, 1, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>());
    @FunctionalInterface
    public interface Work { void run() throws IOException, BackingStoreException; }

    public static void submit(Work work) {
        worker.execute(() -> {
            try { work.run(); }
            catch (Exception error) {
                System.getLogger("database").log(System.Logger.Level.WARNING, "Profile sync pending until restart", error);
            }
        });
    }

    public static void settings(DatabaseManager db, Preferences prefs) throws IOException, BackingStoreException {
        var values = new java.util.HashMap<String,String>();
        for (String key : prefs.keys()) values.put(key,prefs.get(key,""));
        var restored = db.transaction(c -> {
            var missing = new java.util.HashMap<String,String>();
            try (var s = c.prepareStatement("SELECT name,value FROM application_settings"); var r = s.executeQuery()) {
                while (r.next()) if (!values.containsKey(r.getString(1))) missing.put(r.getString(1),r.getString(2));
            }
            for (var item : values.entrySet())
                DatabaseManager.update(c,"INSERT OR REPLACE INTO application_settings VALUES(?,?)",item.getKey(),item.getValue());
            return missing;
        });
        restored.forEach(prefs::put);
    }
}
