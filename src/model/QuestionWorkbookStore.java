package model;

import database.DatabaseManager;
import database.QuestionStore;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;

/** Serializes readers, saves and recovery. The backup rename is the transaction's commit point. */
final class QuestionWorkbookStore {
    @FunctionalInterface
    interface Operation<T> { T run() throws IOException; }

    private static final Object JVM_LOCK = new Object();
    final Path primary;
    final Path backup;
    private final Path pending;
    private final Path lock;
    private final Operation<List<Question>> initialize;

    QuestionWorkbookStore(Path primary, Operation<List<Question>> initialize) {
        this.primary = primary.toAbsolutePath().normalize();
        String name = this.primary.getFileName().toString();
        String stem = name.substring(0, name.length() - ".xlsx".length());
        backup = this.primary.resolveSibling(stem + ".backup.xlsx");
        pending = this.primary.resolveSibling(stem + ".pending.xlsx");
        lock = this.primary.resolveSibling(stem + ".workbook.lock");
        this.initialize = initialize;
    }

    QuestionRepository.GameplayQuestions load() throws IOException {
        return locked(() -> readCurrent(database(), true));
    }

    private DatabaseManager database() {
        return primary.endsWith("questions.xlsx") ? DatabaseManager.forFile(primary) : null;
    }

    private QuestionRepository.GameplayQuestions readCurrent(DatabaseManager db, boolean allowCache) throws IOException {
        if (db == null) return loadLocked();
        if (allowCache && javax.swing.SwingUtilities.isEventDispatchThread() && !db.questions().isEmpty()
                && !exists(pending) && exists(primary)) {
            var cached = db.questions();
            try {
                if (cached.equals(parse(readFile(primary))))
                    return new QuestionRepository.GameplayQuestions(cached, false);
            } catch (IOException damaged) {
                // Verify the SQL checkpoint before attempting to restore a damaged workbook.
            }
        }
        var snapshot = QuestionStore.load(db);
        if (snapshot == null) {
            // Only the initial import uses the legacy journal as the source of truth.
            var imported = loadLocked();
            var rows = QuestionStore.commit(db, imported.questions(), readFile(primary));
            return new QuestionRepository.GameplayQuestions(rows, imported.recovered());
        }
        // The signed image and normalized rows commit together. Never sign unverified SQL rows.
        byte[] sealed = snapshot.sealed();
        var verified = parse(sealed);
        var rows = snapshot.questions();
        boolean repaired = !verified.equals(rows);
        if (repaired) rows = QuestionStore.commit(db, verified, sealed);
        else db.cache(rows);
        if (!matches(primary, sealed) || !matches(backup, sealed) || exists(pending)) {
            discardPending();
            if (exists(primary) && !matches(primary, sealed)) preserveInvalidPrimary();
            publishSealed(sealed);
            repaired = true;
        }
        return new QuestionRepository.GameplayQuestions(rows, repaired);
    }

    private static boolean matches(Path file, byte[] sealed) throws IOException {
        if (!exists(file)) return false;
        return Arrays.equals(readFile(file), sealed);
    }

    boolean save(List<Question> expected, List<Question> replacement) throws IOException {
        return locked(() -> {
            var db = database();
            var current = readCurrent(db, false).questions();
            if (expected != null && !expected.equals(current)) return false;
            byte[] sealed = seal(replacement);
            if (db != null) QuestionStore.commit(db, replacement, sealed);
            try {
                publishSealed(sealed);
            } catch (IOException failure) {
                if (db == null) throw failure;
                throw new IOException("Questions committed to SQLite. Reopen the bank to repair the workbook copies.", failure);
            }
            return true;
        });
    }

    private QuestionRepository.GameplayQuestions loadLocked() throws IOException {
        // A pending workbook is a journal. Only a byte-for-byte match with the authenticated
        // backup proves the backup rename committed that transaction.
        if (exists(pending) && exists(backup)) {
            byte[] committed = null;
            try {
                byte[] staged = readFile(pending);
                byte[] candidate = readFile(backup);
                if (Arrays.equals(staged, candidate)) {
                    parse(candidate);
                    committed = candidate;
                }
            } catch (IOException ignored) {
                // No proof of a committed transaction. Try the stable files below.
            }
            if (committed != null) {
                installCommittedPending();
                return new QuestionRepository.GameplayQuestions(parse(committed), true);
            }
        }

        if (!exists(primary) && !exists(backup) && !exists(pending)
                && Files.size(lock) == 0 && !QuestionFileProtection.hasKey(primary)) {
            var original = initialize.run();
            publish(original);
            return new QuestionRepository.GameplayQuestions(original, false);
        }

        IOException primaryFailure = null;
        List<Question> current = null;
        try {
            current = parse(readFile(primary));
        } catch (IOException failure) {
            primaryFailure = failure;
        }
        if (current != null) {
            QuestionFileProtection.commitAuthentication(primary);
            discardPending();
            return new QuestionRepository.GameplayQuestions(current, false);
        }

        byte[] saved;
        List<Question> restored;
        try {
            saved = readFile(backup);
            restored = parse(saved);
        } catch (IOException backupFailure) {
            var unavailable = new IOException(
                    "Neither the question workbook nor its authenticated backup is usable. Existing files were preserved.",
                    primaryFailure);
            unavailable.addSuppressed(backupFailure);
            throw unavailable;
        }
        // Preserve an invalid primary for diagnosis. A symlink or other non-regular object is refused.
        Path copy = stage(saved);
        try {
            preserveInvalidPrimary();
            replace(copy, primary);
            discardPending();
            QuestionFileProtection.commitAuthentication(primary);
            return new QuestionRepository.GameplayQuestions(restored, true);
        } finally {
            Files.deleteIfExists(copy);
        }
    }

    private void installCommittedPending() throws IOException {
        if (exists(primary)) {
            boolean corrupt = false;
            try {
                parse(readFile(primary));
            } catch (IOException invalid) {
                corrupt = true;
            }
            if (corrupt) preserveInvalidPrimary();
        }
        replace(pending, primary);
        QuestionFileProtection.commitAuthentication(primary);
    }

    private void preserveInvalidPrimary() throws IOException {
        if (!exists(primary)) return;
        QuestionFileProtection.protectExistingBank(primary);
        Path quarantined = Files.createTempFile(primary.getParent(), "questions-corrupt-", ".xlsx");
        try {
            QuestionFileProtection.restrictToOwner(quarantined);
            replace(primary, quarantined);
        } catch (IOException failure) {
            Files.deleteIfExists(quarantined);
            throw failure;
        }
    }

    private void publish(List<Question> questions) throws IOException {
        publishSealed(seal(questions));
    }

    private byte[] seal(List<Question> questions) throws IOException {
        byte[] sealed = QuestionWorkbook.write(primary, questions);
        if (!parse(sealed).equals(questions)) throw new IOException("Workbook verification did not preserve all questions.");
        return sealed;
    }

    private void publishSealed(byte[] sealed) throws IOException {
        if (exists(primary)) QuestionFileProtection.protectExistingBank(primary);
        if (exists(backup)) QuestionFileProtection.protectExistingBank(backup);
        if (exists(pending)) throw new IOException("A question workbook transaction is already pending.");
        Path newPrimary = stage(sealed);
        try {
            Path newBackup = stage(sealed);
            try {
                replace(newPrimary, pending);
                try {
                    replace(newBackup, backup);
                } catch (IOException uncommitted) {
                    Files.deleteIfExists(pending);
                    throw uncommitted;
                }
                try {
                    replace(pending, primary);
                    QuestionFileProtection.commitAuthentication(primary);
                } catch (IOException committed) {
                    throw new IOException("The save reached the authenticated backup but could not finish. Reopen the question bank to recover it.",
                            committed);
                }
            } finally {
                Files.deleteIfExists(newBackup);
            }
        } finally {
            Files.deleteIfExists(newPrimary);
        }
    }

    private List<Question> parse(byte[] bytes) throws IOException {
        QuestionWorkbook.verify(primary, bytes);
        return QuestionRepository.readWorkbook(new ByteArrayInputStream(bytes), false);
    }

    private Path stage(byte[] bytes) throws IOException {
        Path temporary = Files.createTempFile(primary.getParent(), "cheetah-workbook-", ".tmp");
        boolean staged = false;
        try {
            QuestionFileProtection.restrictToOwner(temporary);
            try (FileChannel output = FileChannel.open(temporary, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) output.write(buffer);
                output.force(true);
            }
            staged = true;
            return temporary;
        } finally {
            if (!staged) Files.deleteIfExists(temporary);
        }
    }

    private static void replace(Path source, Path target) throws IOException {
        Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private void discardPending() throws IOException {
        if (exists(pending)) {
            QuestionFileProtection.protectExistingBank(pending);
            Files.delete(pending);
        }
    }

    static byte[] readFile(Path file) throws IOException {
        QuestionFileProtection.protectExistingBank(file);
        try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(QuestionWorkbook.MAX_BYTES + 1);
            if (bytes.length > QuestionWorkbook.MAX_BYTES) throw new IOException("Question bank exceeds 16 MiB.");
            return bytes;
        }
    }

    private <T> T locked(Operation<T> operation) throws IOException {
        synchronized (JVM_LOCK) {
            Path directory = primary.getParent();
            Files.createDirectories(directory);
            if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("The question bank directory must not be a symbolic link.");
            }
            try {
                Files.createFile(lock);
                QuestionFileProtection.restrictToOwner(lock);
            } catch (java.nio.file.FileAlreadyExistsException existing) {
                QuestionFileProtection.protectExistingBank(lock);
            }
            try (var channel = FileChannel.open(lock, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                 var ignored = channel.lock()) {
                T result = operation.run();
                if (channel.size() == 0) {
                    // Preserve the established-bank state even if both copies and the key go missing.
                    var initialized = ByteBuffer.wrap(new byte[]{1});
                    while (initialized.hasRemaining()) channel.write(initialized);
                    channel.force(true);
                }
                return result;
            }
        }
    }

    static boolean exists(Path file) {
        return !Files.notExists(file, LinkOption.NOFOLLOW_LINKS);
    }
}
