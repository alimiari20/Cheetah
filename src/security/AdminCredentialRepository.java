package security;

import storage.FileReplacement;
import model.AdminStateStore;
import model.QuestionFileProtection;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

public final class AdminCredentialRepository {
    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final String TWO_FACTOR_HEADER = "CHEETAH-ADMIN-2 " + ALGORITHM;
    private final Path file;

    public AdminCredentialRepository() {
        this(Path.of(System.getProperty("user.home"), ".cheetah-ludo"));
    }

    AdminCredentialRepository(Path directory) {
        file = directory.resolve("admin.credentials");
    }

    public boolean exists() {
        return state().exists() || !Files.notExists(file, LinkOption.NOFOLLOW_LINKS)
                || !Files.notExists(directory().resolve("admin.lockout"), LinkOption.NOFOLLOW_LINKS)
                || !Files.notExists(directory().resolve("admin.code.lockout"), LinkOption.NOFOLLOW_LINKS);
    }

    private AdminStateStore state() {
        return new AdminStateStore(directory());
    }

    // Only called while holding admin.security.lock. Legacy profiles did not create
    // a counter until that factor's first attempt. Reject malformed legacy data.
    private void migrateOrRecover() throws IOException {
        if (state().exists()) {
            var data = state().read();
            var encoded = data.subList(4, data.size());
            decodeAccount(encoded);
            if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
                mirror(encoded);
            } else {
                var current = readFile();
                decodeAccount(current);
                if (!current.equals(encoded)) mirror(encoded);
            }
        } else if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            var encoded = readFile();
            decodeAccount(encoded);
            var data = new ArrayList<String>();
            for (String name : List.of("admin.lockout", "admin.code.lockout")) {
                var counter = new AdminLockoutRepository(directory().resolve(name)).load();
                data.add(Integer.toString(counter.failedAttempts()));
                data.add(Long.toString(counter.lockedUntil()));
            }
            data.addAll(encoded);
            state().write(data);
        }
    }

    // Serialize credential changes and attempt counters across app instances.
    <T> T exclusive(IoOperation<T> operation) throws IOException {
        Files.createDirectories(file.getParent());
        try (var channel = FileChannel.open(file.resolveSibling("admin.security.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            var lock = channel.tryLock();
            if (lock == null) {
                throw new IOException("Administrator security is busy. Try again.");
            }
            try (lock) {
                migrateOrRecover();
                return operation.run();
            }
        } catch (java.nio.channels.OverlappingFileLockException ex) {
            throw new IOException("Administrator security is busy. Try again.", ex);
        }
    }

    void save(Account account) throws IOException {
        var encoded = encodeAccount(TWO_FACTOR_HEADER, account);
        var data = new ArrayList<>(state().read().subList(0, 4));
        data.addAll(encoded);
        state().write(data);
        mirror(encoded);
    }

    private void mirror(List<String> encoded) throws IOException {
        Path temp = Files.createTempFile(file.getParent(), "admin-credentials-", ".tmp");
        try {
            QuestionFileProtection.restrictToOwner(temp);
            Files.write(temp, encoded);
            FileReplacement.replace(temp, file);
            SecurityProjection.changed(file);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    // Called inside exclusive(). The signed state survives a failed mirror write.
    void installFirst(Account account) throws IOException {
        if (exists()) throw new IOException("Administrator records already exist.");
        var encoded = encodeAccount(TWO_FACTOR_HEADER, account);
        var data = new ArrayList<>(List.of("0", "0", "0", "0"));
        data.addAll(encoded);
        state().write(data);
        mirror(encoded);
    }

    static List<String> encodeAccount(String header, Account account) {
        List<String> lines = new ArrayList<>();
        lines.add(header);
        encode(lines, account.password());
        encode(lines, account.code());
        return lines;
    }

    static Account decodeEvaluationAccount(List<String> lines, String header) throws IOException {
        if (lines.size() != 5 || !header.equals(lines.get(0))) {
            throw new IOException("Invalid evaluation credential bundle.");
        }
        Account account = new Account(decode(lines, 1), decode(lines, 3));
        if (java.util.Arrays.equals(account.password().salt(), account.code().salt())) {
            throw new IOException("Invalid evaluation credential bundle.");
        }
        return account;
    }

    private static void encode(List<String> lines, Credentials credentials) {
        lines.add(Base64.getEncoder().encodeToString(credentials.salt()));
        lines.add(Base64.getEncoder().encodeToString(credentials.hash()));
    }

    Account load() throws IOException {
        if (!state().exists()) return decodeAccount(readFile());
        var data = state().read();
        return decodeAccount(data.subList(4, data.size()));
    }

    private List<String> readFile() throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Unsafe or missing administrator credentials.");
        try (var input = Files.newInputStream(file)) {
            byte[] bytes = input.readNBytes(1025);
            if (bytes.length > 1024) throw new IOException("Invalid administrator credentials file.");
            return new String(bytes, java.nio.charset.StandardCharsets.US_ASCII).lines().toList();
        }
    }

    private static Account decodeAccount(List<String> lines) throws IOException {
        boolean legacy = !lines.isEmpty() && ALGORITHM.equals(lines.get(0));
        boolean twoFactor = !lines.isEmpty() && TWO_FACTOR_HEADER.equals(lines.get(0));
        if (!(legacy && (lines.size() == 3 || lines.size() == 5) || twoFactor && lines.size() == 5)) {
            throw new IOException("Invalid administrator credentials file.");
        }

        return new Account(decode(lines, 1), lines.size() == 5 ? decode(lines, 3) : null);
    }

    private static Credentials decode(List<String> lines, int start) throws IOException {
        try {
            byte[] salt = Base64.getDecoder().decode(lines.get(start));
            byte[] hash = Base64.getDecoder().decode(lines.get(start + 1));
            if (salt.length == 16 && hash.length == 32) {
                return new Credentials(salt, hash);
            }
        } catch (IllegalArgumentException ex) {
            throw new IOException("Corrupted administrator credentials file.", ex);
        }
        throw new IOException("Invalid administrator credential lengths.");
    }

    Path directory() {
        return file.getParent();
    }

    record Credentials(byte[] salt, byte[] hash) {}
    record Account(Credentials password, Credentials code) {}

    @FunctionalInterface
    interface IoOperation<T> {
        T run() throws IOException;
    }
}
