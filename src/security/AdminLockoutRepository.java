
package security;

import storage.FileReplacement;
import model.AdminStateStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class AdminLockoutRepository {

    private final Path file;

    AdminLockoutRepository(Path file) {
        this.file = file;
    }

    public record LockoutState(
            int failedAttempts,
            long lockedUntil
    ) {}

    private int offset() {
        return file.endsWith("admin.code.lockout") ? 2 : 0;
    }

    public LockoutState load() throws IOException {
        var store = new AdminStateStore(file.getParent());
        if (store.exists()) return parse(store.read().subList(offset(), offset() + 2));
        if (Files.notExists(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            return new LockoutState(0, 0L);
        }
        if (!Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 128)
            throw new IOException("Unsafe admin lockout file.");
        return parse(Files.readAllLines(file));
    }

    private static LockoutState parse(List<String> lines) throws IOException {

        if (lines.size() != 2) {
            throw new IOException("Invalid admin lockout file.");
        }

        try {
            int attempts = Integer.parseInt(lines.get(0));
            long lockedUntil = Long.parseLong(lines.get(1));

            if (attempts < 0 || attempts >= AdminAuthService.MAX_ATTEMPTS || lockedUntil < 0) {
                throw new IOException("Invalid admin lockout values.");
            }

            return new LockoutState(attempts, lockedUntil);

        } catch (NumberFormatException ex) {
            throw new IOException(
                    "Corrupted admin lockout file.", ex
            );
        }
    }

    public void save(int failedAttempts, long lockedUntil)
            throws IOException {

        Files.createDirectories(file.getParent());
        var store = new AdminStateStore(file.getParent());
        if (store.exists()) {
            var data = new java.util.ArrayList<>(store.read());
            data.set(offset(), Integer.toString(failedAttempts));
            data.set(offset() + 1, Long.toString(lockedUntil));
            parse(data.subList(offset(), offset() + 2));
            store.write(data);
        }

        Path temp = Files.createTempFile(
                file.getParent(),
                "admin-lockout-",
                ".tmp"
        );

        try {
            Files.write(
                    temp,
                    List.of(
                            Integer.toString(failedAttempts),
                            Long.toString(lockedUntil)
                    )
            );

            FileReplacement.replace(temp, file);
            SecurityProjection.changed(file);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
