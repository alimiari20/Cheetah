package security;

import database.DatabaseManager;
import database.ProfileSync;
import database.SecurityStore;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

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
        boolean[] incomplete = {false};
        SecurityStore.copy(db, () -> {
            for (String name : List.of("admin.credentials","admin.email","admin.lockout",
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
                    : new AdminAudit.Snapshot(List.of(),false);
            incomplete[0] = audit.incomplete();
            if (!credentials.exists() && email.isEmpty() && audit.events().isEmpty()
                    && Files.notExists(directory.resolve("admin.lockout"))
                    && Files.notExists(directory.resolve("admin.code.lockout"))) return Optional.empty();
            var verifiers = new ArrayList<SecurityStore.Verifier>();
            if (credentials.exists()) {
                var account = credentials.load();
                verifiers.add(verifier("PASSWORD",account.password()));
                if (account.code()!=null) verifiers.add(verifier("CODE",account.code()));
            }
            return Optional.of(new SecurityStore.Profile(email.orElse(null),verifiers,lockout(password),lockout(code),
                    audit.events().stream().map(event -> new SecurityStore.Event(event.time(),event.type().name(),
                            event.method().name(),event.success())).toList()));
        });
        if (incomplete[0]) throw new IOException("Partial audit import. Unreadable records preserved in admin-audit.tsv");
    }

    private static SecurityStore.Lockout lockout(AdminLockoutRepository.LockoutState state) {
        return new SecurityStore.Lockout(state.failedAttempts(),state.lockedUntil());
    }

    private static SecurityStore.Verifier verifier(String purpose,AdminCredentialRepository.Credentials record) {
        // Same protected PBKDF2 representation as the owner-only profile, never the submitted secret.
        return new SecurityStore.Verifier(purpose,
                ByteBuffer.allocate(48).put(record.salt()).put(record.hash()).array());
    }
}
