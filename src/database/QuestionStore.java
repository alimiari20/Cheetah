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
        return db.transaction(c -> {
            try (var s = c.prepareStatement("SELECT sealed FROM question_checkpoint WHERE id=1");
                 var row = s.executeQuery()) {
                if (!row.next()) return null;
                return new Snapshot(read(c), row.getBytes(1));
            }
        });
    }

    public static List<Question> commit(DatabaseManager db, List<Question> authenticated, byte[] sealed)
            throws DatabaseException {
        var verified = db.transaction(c -> {
            update(c, "INSERT OR REPLACE INTO question_checkpoint VALUES(1,?)", sealed);
            update(c, "DELETE FROM questions");
            int order = 0;
            for (var q : authenticated) {
                update(c, "INSERT INTO questions VALUES(?,?,?,?,?,?,?)", q.id(), order++, q.difficulty().name(),
                        q.category(), q.text(), q.correctIndex(), q.explanation());
                var he = q.hebrew();
                if (he != null) update(c, "INSERT INTO question_translations VALUES(?,?,?)",
                        q.id(), he.prompt(), he.explanation());
                for (int i = 0; i < 4; i++)
                    update(c, "INSERT INTO question_answers VALUES(?,?,?,?)", q.id(), i,
                            q.choices().get(i), he == null ? null : he.choices().get(i));
            }
            var result = read(c);
            if (!authenticated.equals(result)) throw new SQLException("Question verification failed");
            return result;
        });
        db.cache(verified);
        return verified;
    }

    private static List<Question> read(Connection c) throws SQLException {
        var result = new ArrayList<Question>();
        try (var s = c.prepareStatement("""
                SELECT q.*, t.prompt AS translated, t.explanation AS rationale FROM questions q
                LEFT JOIN question_translations t ON t.question=q.id ORDER BY q.ordinal
                """);
             var rows = s.executeQuery();
             var choices = c.prepareStatement("SELECT answer,hebrew FROM question_answers WHERE question=? ORDER BY slot")) {
            while (rows.next()) {
                var en = new ArrayList<String>();
                var he = new ArrayList<String>();
                choices.setString(1, rows.getString("id"));
                try (var answers = choices.executeQuery()) {
                    while (answers.next()) {
                        en.add(answers.getString(1));
                        he.add(answers.getString(2));
                    }
                }
                if (en.size() != 4) return List.of();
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
