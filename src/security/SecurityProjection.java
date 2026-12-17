package security;

import database.DatabaseManager;
import database.ProfileSync;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.sql.*;
import java.util.HashMap;

/** One-way, non-authoritative mirror. Authentication never consults a restored database. */
public final class SecurityProjection {
    private SecurityProjection() {}

    static void changed(Path file) {
        var db = DatabaseManager.forFile(file);
        if (db != null) ProfileSync.submit(() -> sync(db,file.toAbsolutePath().normalize().getParent(),
                file.endsWith("admin-audit.tsv")));
    }

    public static void sync(DatabaseManager db, Path directory) throws IOException {
        sync(db,directory,true);
    }

    private static void sync(DatabaseManager db,Path directory,boolean includeAudit) throws IOException {
        if (DatabaseManager.forFile(directory.resolve("admin.credentials")) != db)
            throw new IOException("Inactive security profile");
        // Serialize readers across processes before sampling the atomic files. No JDBC on the auth path.
        boolean incomplete = db.transaction(c -> {
            try {
                for (String name : java.util.List.of("admin.credentials","admin.email","admin.lockout",
                        "admin.code.lockout","admin-audit.tsv","admin-audit.tsv.lock")) {
                    Path path = directory.resolve(name);
                    if (!Files.notExists(path,LinkOption.NOFOLLOW_LINKS)
                            && !Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))
                        throw new IOException("Unsafe security file: " + name);
                }
                var credentials = new AdminCredentialRepository(directory);
                var email = new AdminEmailRepository(directory).load();
                var password = new AdminLockoutRepository(directory.resolve("admin.lockout")).load();
                var code = new AdminLockoutRepository(directory.resolve("admin.code.lockout")).load();
                var audit = includeAudit ? new SecurityEventRepository(directory.resolve("admin-audit.tsv")).read()
                        : new AdminAudit.Snapshot(java.util.List.of(),false);
                if (!credentials.exists() && email.isEmpty() && audit.events().isEmpty()
                        && Files.notExists(directory.resolve("admin.lockout"))
                        && Files.notExists(directory.resolve("admin.code.lockout"))) return audit.incomplete();
                execute(c,"""
                        INSERT INTO administrators(id,username,email) VALUES(1,'admin',?)
                        ON CONFLICT(id) DO UPDATE SET email=excluded.email
                        WHERE excluded.email IS NOT NULL AND email IS NOT excluded.email""",email.orElse(null));
                if (credentials.exists()) {
                    var account = credentials.load();
                    verifier(c,"PASSWORD",account.password());
                    if (account.code()!=null) verifier(c,"CODE",account.code());
                }
                execute(c,"""
                        INSERT INTO administrator_lockouts(admin,failures,until_time,code_failures,code_until)
                        VALUES(1,?,?,?,?) ON CONFLICT(admin) DO UPDATE SET failures=excluded.failures,
                        until_time=excluded.until_time,code_failures=excluded.code_failures,code_until=excluded.code_until
                        WHERE (failures,until_time,code_failures,code_until) IS NOT
                              (excluded.failures,excluded.until_time,excluded.code_failures,excluded.code_until)""",
                        password.failedAttempts(),password.lockedUntil(),code.failedAttempts(),code.lockedUntil());
                if (audit.events().isEmpty()) return audit.incomplete();
                // Identical events can legitimately share a clock tick. Keep their multiplicity on retries.
                var counts = new HashMap<AdminAudit.Event,Integer>();
                try (var s = c.prepareStatement("""
                        INSERT INTO security_events(admin,kind,occurred,method,success,occurrence)
                        VALUES(1,?,?,?,?,?) ON CONFLICT(occurred,kind,method,success,occurrence) DO NOTHING""")) {
                    for (var event : audit.events()) {
                        s.setString(1,event.type().name());
                        s.setString(2,event.time().toString());
                        s.setString(3,event.method().name());
                        s.setInt(4,event.success()?1:0);
                        s.setInt(5,counts.merge(event,1,Integer::sum));
                        s.executeUpdate();
                    }
                }
                return audit.incomplete();
            } catch (IOException invalid) { throw new SQLException("Security projection pending",invalid); }
        });
        if (incomplete) throw new IOException("Partial audit import. Unreadable records preserved in admin-audit.tsv");
    }

    private static void verifier(Connection c,String purpose,AdminCredentialRepository.Credentials record)
            throws SQLException {
        // Same protected PBKDF2 representation as the owner-only profile, never the submitted secret.
        byte[] value = ByteBuffer.allocate(48).put(record.salt()).put(record.hash()).array();
        try {
            execute(c,"""
                    INSERT INTO authentication_verifiers(admin,purpose,protected_record) VALUES(1,?,?)
                    ON CONFLICT(admin,purpose) DO UPDATE SET protected_record=excluded.protected_record
                    WHERE protected_record<>excluded.protected_record""",purpose,value);
        } finally { java.util.Arrays.fill(value,(byte)0); }
    }

    private static void execute(Connection c,String sql,Object... args) throws SQLException {
        try (var s = c.prepareStatement(sql)) {
            for (int i=0;i<args.length;i++) s.setObject(i+1,args[i]);
            s.executeUpdate();
        }
    }
}
