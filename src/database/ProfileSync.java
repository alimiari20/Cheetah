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
        if (db == desktop && queued.compareAndSet(false,true)) {
            int[] attempts = {0};
            submit(() -> {
                queued.set(false); // changes during VACUUM must enqueue another snapshot
                try {
                    DatabaseBackup.rotate(db);
                    failing = false;
                } catch (IOException failure) {
                    // submit retries a busy or locked database once; report only a failure that is not retried
                    boolean retried = attempts[0]++ == 0 && failure.getCause() instanceof java.sql.SQLException sql
                            && (sql.getErrorCode() == 5 || sql.getErrorCode() == 6);
                    if (!retried && !failing) {
                        failing = true;
                        notice(db, "Automatic backups of the game data are not working (" + failure.getMessage()
                                + "). Games and questions are still saved, and the backup will be tried again.");
                    }
                    throw failure;
                }
            });
        }
    }

    private static volatile boolean failing;
    private static java.util.function.Consumer<String> notices;
    private static String pendingNotice;

    /** The desktop shows backup problems to the player. A notice raised before this call is delivered at once. */
    public static synchronized void notices(java.util.function.Consumer<String> listener) {
        notices = listener;
        if (listener != null && pendingNotice != null) {
            String notice = pendingNotice;
            pendingNotice = null;
            listener.accept(notice);
        }
    }

    /** Only the running desktop's profile reports here; offline tools see the logged warning and the result. */
    static synchronized void notice(DatabaseManager db, String message) {
        if (db != desktop) return;
        if (notices != null) notices.accept(message);
        else pendingNotice = message;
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
