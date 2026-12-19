package model;

import storage.FileReplacement;
import java.io.IOException;
import java.nio.file.*;
import java.util.List;

/** Single commit point for both administrator factors and their counters.
 * Uses a dedicated key, independent of question data and SQLite snapshots. */
public final class AdminStateStore {
    private final Path file;

    public AdminStateStore(Path directory) {
        file = directory.resolve("admin.state");
    }

    public boolean exists() {
        return !Files.notExists(file, LinkOption.NOFOLLOW_LINKS) || QuestionFileProtection.hasKey(file);
    }

    public List<String> read() throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 2048)
            throw new IOException("Missing or unsafe administrator state. Restore the protected profile backup.");
        var lines = Files.readAllLines(file);
        if (lines.size() < 9 || !"CHEETAH-SECURITY-1".equals(lines.get(1)))
            throw new IOException("Invalid administrator state.");
        try {
            QuestionFileProtection.verify(file, String.join("\n", lines.subList(1, lines.size())), lines.get(0));
        } catch (IOException e) {
            throw new IOException("Administrator state authentication failed. Restore the protected profile backup.", e);
        }
        return List.copyOf(lines.subList(2, lines.size()));
    }

    public void write(List<String> data) throws IOException {
        String body = "CHEETAH-SECURITY-1\n" + String.join("\n", data);
        Path tmp = Files.createTempFile(file.getParent(), "admin-state-", ".tmp");
        try {
            QuestionFileProtection.restrictToOwner(tmp);
            Files.writeString(tmp, QuestionFileProtection.authenticate(file, body) + "\n" + body);
            FileReplacement.replace(tmp, file);
            QuestionFileProtection.commitAuthentication(file);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
