package database;

import model.*;
import java.sql.*;
import java.util.*;
import static database.DatabaseManager.update;

/** The caller holds the workbook lock. Never expose unverified database content. */
public final class QuestionStore {
    private QuestionStore() {}

    public record Snapshot(List<Question> questions, byte[] sealed) {}

    public static Snapshot load(DatabaseManager db) throws DatabaseException {
        return db.read(c -> {
            try (var s = c.prepareStatement("SELECT sealed FROM question_checkpoint WHERE id=1");
                 var row = s.executeQuery()) {
                if (!row.next()) {
                    try (var check = c.createStatement(); var old = check.executeQuery("SELECT 1 FROM questions LIMIT 1")) {
                        if (!old.next()) return null;
                    }
                    return new Snapshot(read(c), null);
                }
                byte[] sealed = row.getBytes(1);
                return new Snapshot(read(c), sealed);
            }
        });
    }

    public static List<Question> commit(DatabaseManager db, List<Question> authenticated, byte[] sealed)
            throws DatabaseException {
        return commit(db,authenticated,sealed,() -> {});
    }

    public static List<Question> commit(DatabaseManager db, List<Question> authenticated, byte[] sealed,
                                        Runnable authorize) throws DatabaseException {
        return commit(db, authenticated, sealed, authorize, null);
    }

    /** Recheck the checkpoint inside the same transaction that replaces all question tables. */
    public static List<Question> synchronizeOffline(DatabaseManager db, Snapshot expected,
                                                  List<Question> authenticated, byte[] sealed) throws DatabaseException {
        var baseline = expected == null ? new Snapshot(List.of(), null) : expected;
        return commit(db, authenticated, sealed, () -> {}, baseline);
    }

    private static List<Question> commit(DatabaseManager db, List<Question> authenticated, byte[] sealed,
                                         Runnable authorize, Snapshot expected) throws DatabaseException {
        var verified = db.transaction(c -> {
            authorize.run(); // Recheck after obtaining SQLite's write lock.
            if (expected != null) {
                try (var s = c.createStatement(); var r = s.executeQuery("SELECT sealed FROM question_checkpoint WHERE id=1")) {
                    byte[] actual = r.next() ? r.getBytes(1) : null;
                    if (!Arrays.equals(actual, expected.sealed()))
                        throw new SQLException("Question checkpoint changed during offline synchronization.");
                }
                if (!read(c).equals(expected.questions()))
                    throw new SQLException("Question rows changed during offline synchronization.");
            }
            update(c, "INSERT OR REPLACE INTO question_checkpoint VALUES(1,?)", sealed);
            update(c, "DELETE FROM questions");
            try (var question = c.prepareStatement("INSERT INTO questions VALUES(?,?,?,?,?,?,?)");
                 var translation = c.prepareStatement("INSERT INTO question_translations VALUES(?,?,?)");
                 var answer = c.prepareStatement("INSERT INTO question_answers VALUES(?,?,?,?)")) {
                int order = 0;
                for (var q : authenticated) {
                    update(question, q.id(), order++, q.difficulty().name(),
                            q.category(), q.text(), q.correctIndex(), q.explanation());
                    var he = q.hebrew();
                    if (he != null) update(translation,
                            q.id(), he.prompt(), he.explanation());
                    for (int i = 0; i < 4; i++)
                        update(answer, q.id(), i,
                                q.choices().get(i), he == null ? null : he.choices().get(i));
                }
            }
            var result = read(c);
            if (!authenticated.equals(result)) throw new SQLException("Question verification failed");
            return result;
        });
        db.cache(verified);
        return verified;
    }

    static List<Question> read(Connection c) throws SQLException {
        var result = new ArrayList<Question>();
        try (var s = c.prepareStatement("""
                SELECT q.*, t.prompt AS translated, t.explanation AS rationale,
                       a.slot, a.answer, a.hebrew
                FROM questions q LEFT JOIN question_translations t ON t.question=q.id
                LEFT JOIN question_answers a ON a.question=q.id ORDER BY q.ordinal,a.slot
                """); var rows = s.executeQuery()) {
            while (rows.next()) {
                var en = new ArrayList<String>(4);
                var he = new ArrayList<String>(4);
                String id = rows.getString("id");
                for (int slot=0; slot<4; slot++) {
                    if (slot > 0 && !rows.next()) return List.of();
                    if (!id.equals(rows.getString("id")) || rows.getInt("slot") != slot
                            || rows.getInt("ordinal") != result.size()) return List.of();
                    en.add(rows.getString("answer"));
                    he.add(rows.getString("hebrew"));
                }
                var translation = rows.getString("translated") == null ? null :
                        new QuestionTranslation(rows.getString("translated"), he, rows.getString("rationale"));
                result.add(new Question(rows.getString("id"), Difficulty.valueOf(rows.getString("difficulty")),
                        rows.getString("category"), rows.getString("prompt"), en, rows.getInt("correct"),
                        rows.getString("explanation"), translation));
            }
        } catch (IllegalArgumentException | NullPointerException invalid) {
            return List.of();
        }
        return List.copyOf(result);
    }
}
