package database;

import java.sql.*;
import java.util.*;

/** Called under the history file lock. The exact CSV record includes the unique game number. */
public final class RewardStore {
    private final DatabaseManager db;
    public RewardStore(DatabaseManager db) { this.db = db; }

    public void prepare(UUID match, String line, Map<UUID,Long> amounts) throws DatabaseException {
        prepare(match,line,amounts,null);
    }

    public void prepare(UUID match, String line, Map<UUID,Long> amounts, Map<UUID,String> names) throws DatabaseException {
        db.transaction(c -> {
            DatabaseManager.update(c,"INSERT INTO shop_matches(match_id,history_line) VALUES(?,?)",match.toString(),line);
            // Reject a stale seat or overflow before the caller publishes an irrevocable history row.
            try (var check = c.prepareStatement("SELECT name,paws FROM player_profiles WHERE id=?")) {
                for (var entry : amounts.entrySet()) {
                    UUID id = entry.getKey();
                    long amount = entry.getValue();
                    check.setString(1,id.toString());
                    try (var row = check.executeQuery()) {
                        if (!row.next() || names!=null && !row.getString(1).equals(names.get(id)))
                            throw new SQLException("Profile identity mismatch");
                        if (amount<0 || row.getLong(2)>Long.MAX_VALUE-amount)
                            throw new SQLException("Invalid reward amount");
                    }
                    DatabaseManager.update(c,"INSERT INTO match_rewards VALUES(?,?,?)",match.toString(),id.toString(),amount);
                }
            }
            return null;
        });
    }

    public String receipt(UUID match) throws DatabaseException {
        return db.read(c -> {
            try (var s = c.prepareStatement("SELECT history_line FROM shop_matches WHERE match_id=? AND paid=1")) {
                s.setString(1,match.toString());
                try (var row = s.executeQuery()) { return row.next() ? row.getString(1) : null; }
            }
        });
    }

    /** A failed file replacement leaves an unconfirmed intent. Discard it before reusing a game number. */
    public void recover(List<String> records) throws DatabaseException {
        boolean paid = db.transaction(c -> {
            var pending = new LinkedHashMap<String,String>();
            try (var s = c.createStatement(); var rows = s.executeQuery(
                    "SELECT match_id,history_line FROM shop_matches WHERE paid=0")) {
                while (rows.next()) pending.put(rows.getString(1),rows.getString(2));
            }
            boolean changed = false;
            for (var entry : pending.entrySet()) {
                String match = entry.getKey();
                if (!records.contains(entry.getValue())) {
                    DatabaseManager.update(c,"DELETE FROM shop_matches WHERE match_id=?",match);
                    continue;
                }
                DatabaseManager.update(c,"""
                    UPDATE player_profiles SET paws=paws+(
                        SELECT amount FROM match_rewards WHERE match_id=? AND profile=player_profiles.id)
                    WHERE id IN (SELECT profile FROM match_rewards WHERE match_id=?)
                    """,match,match);
                DatabaseManager.update(c,"UPDATE shop_matches SET paid=1 WHERE match_id=?",match);
                changed = true;
            }
            return changed;
        });
        if (paid) ProfileSync.snapshot(db);
    }
}
