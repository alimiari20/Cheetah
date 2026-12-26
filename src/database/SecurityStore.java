package database;

import java.io.IOException;
import java.sql.*;
import java.time.Instant;
import java.util.*;

/** The copy of the administrator's files in the database. It is only written, never used for a sign-in. */
public final class SecurityStore {
    private SecurityStore() {}

    /** One protected PBKDF2 record, never the submitted secret. The store clears it after writing. */
    public record Verifier(String purpose, byte[] record) {}
    public record Event(Instant time, String kind, String method, boolean success) {}
    public record Lockout(int failures, long until) {}
    public record Profile(String email, List<Verifier> verifiers, Lockout password, Lockout code, List<Event> events) {}

    @FunctionalInterface
    public interface Source {
        /** Reads the files again; empty when there is nothing to copy. */
        Optional<Profile> read() throws IOException;
    }

    /** Writes in one transaction, which starts before the files are read, so that two processes do not mix their copies. */
    public static void copy(DatabaseManager db, Source source) throws IOException {
        db.transaction(c -> {
            try {
                var found = source.read();
                if (found.isPresent()) write(c, found.get());
                return null;
            } catch (IOException invalid) { throw new SQLException("Security projection pending",invalid); }
        });
    }

    private static void write(Connection c, Profile profile) throws SQLException {
        execute(c,"""
                INSERT INTO administrators(id,username,email) VALUES(1,'admin',?)
                ON CONFLICT(id) DO UPDATE SET email=excluded.email
                WHERE excluded.email IS NOT NULL AND email IS NOT excluded.email""",profile.email());
        for (var verifier : profile.verifiers()) verifier(c,verifier.purpose(),verifier.record());
        execute(c,"""
                INSERT INTO administrator_lockouts(admin,failures,until_time,code_failures,code_until)
                VALUES(1,?,?,?,?) ON CONFLICT(admin) DO UPDATE SET failures=excluded.failures,
                until_time=excluded.until_time,code_failures=excluded.code_failures,code_until=excluded.code_until
                WHERE (failures,until_time,code_failures,code_until) IS NOT
                      (excluded.failures,excluded.until_time,excluded.code_failures,excluded.code_until)""",
                profile.password().failures(),profile.password().until(),profile.code().failures(),profile.code().until());
        if (profile.events().isEmpty()) return;
        // Identical events can legitimately share a clock tick. Keep their multiplicity on retries.
        var counts = new HashMap<Event,Integer>();
        try (var s = c.prepareStatement("""
                INSERT INTO security_events(admin,kind,occurred,method,success,occurrence)
                VALUES(1,?,?,?,?,?) ON CONFLICT(occurred,kind,method,success,occurrence) DO NOTHING""")) {
            for (var event : profile.events()) {
                s.setString(1,event.kind());
                s.setString(2,event.time().toString());
                s.setString(3,event.method());
                s.setInt(4,event.success()?1:0);
                s.setInt(5,counts.merge(event,1,Integer::sum));
                s.executeUpdate();
            }
        }
    }

    private static void verifier(Connection c,String purpose,byte[] value)
            throws SQLException {
        try {
            execute(c,"""
                    INSERT INTO authentication_verifiers(admin,purpose,protected_record) VALUES(1,?,?)
                    ON CONFLICT(admin,purpose) DO UPDATE SET protected_record=excluded.protected_record
                    WHERE protected_record<>excluded.protected_record""",purpose,value);
        } finally { Arrays.fill(value,(byte)0); }
    }

    private static void execute(Connection c,String sql,Object... args) throws SQLException {
        try (var s = c.prepareStatement(sql)) {
            for (int i=0;i<args.length;i++) s.setObject(i+1,args[i]);
            s.executeUpdate();
        }
    }
}
