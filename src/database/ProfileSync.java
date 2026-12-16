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
            for (int attempt = 0; ; attempt++) {
                try { work.run(); return; }
                catch (Exception error) {
                    if (attempt == 0 && error.getCause() instanceof java.sql.SQLException sql
                            && (sql.getErrorCode() == 5 || sql.getErrorCode() == 6)) continue;
                    System.getLogger("database").log(System.Logger.Level.WARNING, "Profile sync pending until restart", error);
                    return;
                }
            }
        });
    }

    private static volatile DatabaseManager desktop;
    private static final java.util.concurrent.atomic.AtomicBoolean queued = new java.util.concurrent.atomic.AtomicBoolean();

    /** Only the running desktop owns background backups. Offline tools rotate synchronously. */
    public static void startBackups(DatabaseManager db) {
        desktop = db;
        snapshot(db);
    }

    public static void snapshot(DatabaseManager db) {
        if (db == desktop && queued.compareAndSet(false,true)) submit(() -> {
            queued.set(false); // changes during VACUUM must enqueue another snapshot
            DatabaseBackup.rotate(db);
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
                DatabaseManager.update(c,"INSERT INTO application_settings VALUES(?,?) ON CONFLICT(name) DO UPDATE SET value=excluded.value WHERE value<>excluded.value",item.getKey(),item.getValue());
            return missing;
        });
        restored.forEach(prefs::put);
        snapshot(db);
    }
}
