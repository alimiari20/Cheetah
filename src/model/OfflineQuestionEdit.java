package model;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Signed intent for an Excel-only transaction. Base stays fixed across offline
 * restarts. Previous and next straddle the existing backup-rename commit point.
 * Bind exact sealed bytes, not timestamps, question counts or mutable SQL rows.
 */
record OfflineQuestionEdit(String base, String previous, String next) {
    private static final String VERSION = "CHEETAH-OFFLINE-1";

    static String digest(byte[] image) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(image));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    byte[] signed(Path primary) throws IOException {
        String body = String.join("\n", VERSION, base, previous, next);
        return (body + "\n" + QuestionFileProtection.authenticate(primary, body))
                .getBytes(StandardCharsets.US_ASCII);
    }

    static OfflineQuestionEdit read(Path primary, Path journal) throws IOException {
        byte[] bytes = QuestionWorkbookStore.readFile(journal);
        if (bytes.length != VERSION.length() + 4 * 65)
            throw new IOException("Invalid offline question journal.");
        String text = new String(bytes, StandardCharsets.US_ASCII);
        String[] parts = text.split("\n", -1);
        if (parts.length != 5 || !VERSION.equals(parts[0]))
            throw new IOException("Invalid offline question journal.");
        QuestionFileProtection.verify(primary, text.substring(0, text.lastIndexOf('\n')), parts[4]);
        return new OfflineQuestionEdit(parts[1], parts[2], parts[3]);
    }
}
