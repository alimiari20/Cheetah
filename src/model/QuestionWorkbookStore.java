package model;

import database.DatabaseManager;
import database.QuestionStore;
import storage.FileReplacement;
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
    private final Path offline;
    private final Path lock;
    private final Operation<List<Question>> initialize;

    QuestionWorkbookStore(Path primary, Operation<List<Question>> initialize) {
        this.primary = primary.toAbsolutePath().normalize();
        String name = this.primary.getFileName().toString();
        String stem = name.substring(0, name.length() - ".xlsx".length());
        backup = this.primary.resolveSibling(stem + ".backup.xlsx");
        pending = this.primary.resolveSibling(stem + ".pending.xlsx");
        offline = this.primary.resolveSibling(stem + ".offline-sync");
        lock = this.primary.resolveSibling(stem + ".workbook.lock");
        this.initialize = initialize;
    }

    QuestionRepository.GameplayQuestions load() throws IOException {
        var db = database();
        if (db != null && javax.swing.SwingUtilities.isEventDispatchThread() && !db.questions().isEmpty()
                && !exists(pending) && !exists(offline) && exists(primary)) {
            var cached = db.questions();
            try {
                if (cached.equals(parse(readFile(primary))))
                    return new QuestionRepository.GameplayQuestions(cached, false);
            } catch (IOException damaged) {
                // The worker will check the authenticated checkpoint under the workbook lock.
            }
        }
        return locked(() -> readCurrent(db));
    }

    private DatabaseManager database() {
        return primary.endsWith("questions.xlsx") ? DatabaseManager.forFile(primary) : null;
    }

    private QuestionRepository.GameplayQuestions readCurrent(DatabaseManager db) throws IOException {
        if (exists(offline)) return resumeOffline(db);
        if (db == null) return loadLocked();
        var snapshot = QuestionStore.load(db);
        if (snapshot == null || snapshot.sealed() == null) {
            // Legacy databases without a checkpoint must agree with the authenticated file.
            if (snapshot != null && !exists(primary) && !exists(backup))
                throw new IOException("Missing question checkpoint and recovery workbooks");
            if (!exists(pending) && exists(primary) && exists(backup)) {
                List<Question> questions = null;
                try { questions = parse(readFile(primary)); }
                catch (IOException damaged) { /* loadLocked checks the recovery copy below */ }
                if (questions != null) rejectConflictingCopy(backup,questions);
            }
            var imported = loadLocked();
            if (snapshot != null && !snapshot.questions().equals(imported.questions()))
                throw new IOException("Conflicting questions preserved. Restore the authenticated checkpoint.");
            byte[] image = readFile(primary);
            var rows = QuestionStore.commit(db, imported.questions(), image);
            if (!matches(backup,image)) {
                preserveCopy(backup);
                publishSealed(image);
            }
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
            // A staged copy matching SQLite proves publication was interrupted after commit.
            // Otherwise a different authenticated workbook could be newer than a restored DB.
            if (!matches(pending, sealed)) {
                rejectConflictingCopy(primary, verified);
                rejectConflictingCopy(backup, verified);
            }
            if (exists(pending) && !matches(pending, sealed)) preserveCopy(pending);
            if (exists(primary) && !matches(primary, sealed)) preserveCopy(primary);
            if (exists(backup) && !matches(backup, sealed)) preserveCopy(backup);
            publishSealed(sealed);
            repaired = true;
        }
        return new QuestionRepository.GameplayQuestions(rows, repaired);
    }

    private void recordOffline(OfflineQuestionEdit edit) throws IOException {
        Path temp = stage(edit.signed(primary));
        try {
            replace(temp, offline);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static IOException conflict() {
        return new IOException("The offline question bank and the saved checkpoint disagree. "
                + "Both versions were preserved. Restore the matching profile before retrying.");
    }

    private byte[] validCopy(Path path) throws IOException {
        if (!exists(path)) return null;
        try {
            byte[] bytes = readFile(path);
            parse(bytes);
            return bytes;
        } catch (IOException invalid) {
            return null;
        }
    }

    // Called under both workbook locks. Never infer recency from a valid HMAC alone.
    private QuestionRepository.GameplayQuestions resumeOffline(DatabaseManager db) throws IOException {
        OfflineQuestionEdit edit;
        try {
            edit = OfflineQuestionEdit.read(primary, offline);
        } catch (IOException unverified) {
            // Fail closed like an unusable workbook pair; the cause keeps the exact reason (key or signature).
            throw new IOException("The offline question changes could not be verified. Existing files were preserved.", unverified);
        }
        byte[] main = validCopy(primary);
        byte[] saved = validCopy(backup);
        boolean committed = saved != null && matches(pending, saved);
        if (main != null && saved != null && !Arrays.equals(main, saved)
                && !(committed && edit.previous().equals(OfflineQuestionEdit.digest(main))
                        && edit.next().equals(OfflineQuestionEdit.digest(saved)))) throw conflict();
        byte[] image = committed || main == null ? saved : main;
        if (image == null) throw conflict();
        String hash = OfflineQuestionEdit.digest(image);
        if (!hash.equals(edit.previous()) && !hash.equals(edit.next())) throw conflict();

        var snapshot = db == null ? null : QuestionStore.load(db);
        var local = parse(image);
        if (snapshot != null) {
            if (snapshot.sealed() == null) {
                if (!snapshot.questions().equals(local)) throw conflict();
            } else {
                var remote = parse(snapshot.sealed());
                if (!remote.equals(snapshot.questions())) throw conflict();
                if (!edit.base().equals(OfflineQuestionEdit.digest(snapshot.sealed()))
                        && !Arrays.equals(snapshot.sealed(), image)) throw conflict();
            }
        }
        // Replay the original Excel commit or roll back a pending-only write before SQL.
        var result = loadLocked();
        if (!matches(primary, image) || !local.equals(result.questions())) throw conflict();
        if (db != null && saved == null) {
            preserveCopy(backup);
            Path temp = stage(image);
            try { replace(temp, backup); }
            finally { Files.deleteIfExists(temp); }
        }
        if (db == null) {
            if (!edit.previous().equals(edit.next()))
                recordOffline(new OfflineQuestionEdit(edit.base(), hash, hash));
        } else {
            if (snapshot == null || !Arrays.equals(snapshot.sealed(), image)) {
                QuestionStore.synchronizeOffline(db, snapshot, local, image);
                database.ProfileSync.snapshot(db);
            } else {
                db.cache(local); // Previous SQL commit succeeded before journal cleanup.
            }
            Files.delete(offline);
        }
        return result;
    }

    private void rejectConflictingCopy(Path file, List<Question> verified) throws IOException {
        if (!exists(file)) return;
        byte[] bytes = readFile(file);
        List<Question> local;
        try { local = parse(bytes); }
        catch (IOException damaged) { return; }
        if (!verified.equals(local)) throw new IOException("Conflicting authenticated question workbook preserved: " + file);
    }

    private static boolean matches(Path file, byte[] sealed) throws IOException {
        if (!exists(file)) return false;
        return Arrays.equals(readFile(file), sealed);
    }

    boolean save(List<Question> expected, List<Question> replacement, Runnable authorize) throws IOException {
        return locked(() -> {
            var db = database();
            var current = readCurrent(db).questions();
            if (expected != null && !expected.equals(current)) return false;
            byte[] sealed = seal(replacement);
            publishSealed(sealed, db, replacement, authorize);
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
            preserveCopy(primary);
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
            if (corrupt) preserveCopy(primary);
        }
        replace(pending, primary);
        QuestionFileProtection.commitAuthentication(primary);
    }

    private void preserveCopy(Path file) throws IOException {
        if (!exists(file)) return;
        QuestionFileProtection.protectExistingBank(file);
        Path quarantined = Files.createTempFile(file.getParent(), "questions-corrupt-", ".xlsx");
        try {
            QuestionFileProtection.restrictToOwner(quarantined);
            replace(file, quarantined);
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
        publishSealed(sealed, null, null, () -> {});
    }

    private void publishSealed(byte[] sealed, DatabaseManager db, List<Question> replacement,
                               Runnable authorize) throws IOException {
        if (exists(primary)) QuestionFileProtection.protectExistingBank(primary);
        if (exists(backup)) QuestionFileProtection.protectExistingBank(backup);
        if (exists(pending) && !matches(pending,sealed))
            throw new IOException("A question workbook transaction is already pending.");
        Path newPrimary = stage(sealed);
        try {
            Path newBackup = stage(sealed);
            try {
                OfflineQuestionEdit intent = null;
                if (db == null) {
                    authorize.run();
                    // Only explicit edits to the application bank, never factory creation,
                    // SQL recovery publication or unrelated workbook repositories.
                    if (replacement != null && primary.endsWith("questions.xlsx")) {
                        byte[] priorImage = readFile(primary);
                        byte[] other = validCopy(backup);
                        if (other != null && !Arrays.equals(priorImage, other)) throw conflict();
                        String prior = OfflineQuestionEdit.digest(priorImage);
                        String base = exists(offline) ? OfflineQuestionEdit.read(primary, offline).base() : prior;
                        intent = new OfflineQuestionEdit(base, prior, OfflineQuestionEdit.digest(sealed));
                        recordOffline(intent);
                    }
                }
                replace(newPrimary, pending);
                if (db != null) {
                    try {
                        QuestionStore.commit(db, replacement, sealed, authorize);
                        database.ProfileSync.snapshot(db);
                    }
                    catch (SecurityException denied) {
                        Files.deleteIfExists(pending);
                        throw denied;
                    }
                }
                try {
                    replace(newBackup, backup);
                } catch (IOException failure) {
                    if (db == null && database() == null) Files.deleteIfExists(pending);
                    if (db != null) throw new QuestionRepository.PublicationPendingException(failure);
                    throw failure;
                }
                try {
                    replace(pending, primary);
                    QuestionFileProtection.commitAuthentication(primary);
                    // Once both renames succeeded, a replay of the previous pair is stale.
                    if (intent != null)
                        recordOffline(new OfflineQuestionEdit(intent.base(), intent.next(), intent.next()));
                } catch (IOException committed) {
                    if (replacement != null) throw new QuestionRepository.PublicationPendingException(committed);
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
        FileReplacement.replace(source, target);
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
        // Preserve synchronous repository semantics without running JDBC or waiting for locks on Swing.
        if (database() != null && javax.swing.SwingUtilities.isEventDispatchThread()) {
            var loop = java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
            var task = new java.util.concurrent.FutureTask<T>(() -> locked(operation));
            database.ProfileSync.submit(() -> {
                try { task.run(); }
                finally { javax.swing.SwingUtilities.invokeLater(loop::exit); }
            });
            loop.enter();
            try { return task.get(); }
            catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException(interrupted);
            } catch (java.util.concurrent.ExecutionException failure) {
                if (failure.getCause() instanceof IOException io) throw io;
                if (failure.getCause() instanceof RuntimeException runtime) throw runtime;
                throw new IOException(failure.getCause());
            }
        }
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
