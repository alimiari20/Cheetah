package model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/**
 * Recognizes the question banks that older versions of the game saved on the first start.
 * Only a bank that is exactly the same as an old one matches. One edit by the administrator
 * changes the fingerprint, so edited questions are never replaced.
 * When the bundled questions change again, add the fingerprint of the bank they replace.
 */
final class BundledQuestionVersions {
    private static final Set<String> OLDER = Set.of(
            // 36 questions, before the Hebrew translations
            "63052a61590a8279e8491f783a8fd0dfeec427fc7cfc333e03a7eb88463117e5",
            // 36 questions, Iteration 2 (6.12.2026)
            "640ae0f7d1101fe44d11e5dfcd171282d13712d95d5fc9f0305e70f99b4ea49b",
            // 40 questions, 8.12.2026
            "d86f69a37e3f442cd47d4201e7eae0599d9d91a89ac41fc03a0e2650422da297",
            // 40 questions, 11.12.2026
            "557ee5ed4f9cdfc72f6a2b9e29c6749d96406530a531a106001e4b15dad1edd2",
            // 40 questions, before Phase 1 and the Q040 shuffle-safe explanation
            "c02ef7e36f3cdcc1e7db2c4b2cf437dcd52a8f3052c0e82ec6dd0a495293593b",
            // 40 questions, before the Phase 2 corrections
            "f8f6bb8141384899d52e2fa6bb07e3c37f7d3ea84ab8ad2e15d512cac0571d46",
            // 40 questions, after Phase 2
            "4bf2ca65833e60d5bb4af50264965b9f48f203e551a87be6939ade899e81f52a",
            // main (336b83a), with the Q040 explanation fix
            "57b919443f089dd20cb7c8c93d6e188e984537b768309c991d1401574f3d76a9",
            // test-2 (799cae5), before removing the Hebrew Q004 answer hint
            "c8508c6ae1a8b1491b330bb3385013bd70c7a3460dcb1f972e2681a868491d76");

    private BundledQuestionVersions() {}

    static boolean isOlderVersion(List<Question> questions) {
        return OLDER.contains(fingerprint(questions));
    }

    static String fingerprint(List<Question> questions) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (Question question : questions) {
                add(digest, question.id(), question.difficulty().name(), question.category(), question.text(),
                        Integer.toString(question.correctIndex()));
                add(digest, question.choices().toArray(String[]::new));
                add(digest, question.explanation());
                QuestionTranslation hebrew = question.hebrew();
                if (hebrew == null) continue;
                add(digest, hebrew.prompt());
                add(digest, hebrew.choices().toArray(String[]::new));
                add(digest, hebrew.explanation());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void add(MessageDigest digest, String... fields) {
        for (String field : fields) {
            digest.update((field.length() + ":").getBytes(StandardCharsets.UTF_8));
            digest.update(field.getBytes(StandardCharsets.UTF_8));
        }
    }
}
