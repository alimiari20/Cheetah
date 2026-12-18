package model;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/** Produces the pre-migration wire format without adding a TSV writer to production. */
final class LegacyQuestionFixture {
    private LegacyQuestionFixture() {}

    static List<Question> read() throws IOException {
        try (var reader = Files.newBufferedReader(Path.of("test-junit", "model", "questions-original.tsv"))) {
            return QuestionRepository.readTsv(reader).stream()
                    .map(q -> BundledQuestionTranslations.find(q).map(q::withHebrew).orElse(q))
                    .toList();
        }
    }

    static List<String> rows(List<Question> questions) {
        return questions.stream().map(question -> {
            var fields = new ArrayList<>(List.of("QUESTION", question.id(),
                    question.difficulty().name().toLowerCase(Locale.ROOT), Integer.toString(question.correctIndex()),
                    encode(question.category()), encode(question.text()), encode(question.explanation())));
            question.choices().stream().map(LegacyQuestionFixture::encode).forEach(fields::add);
            if (question.hebrew() != null) {
                fields.add(encode(question.hebrew().prompt()));
                question.hebrew().choices().stream().map(LegacyQuestionFixture::encode).forEach(fields::add);
                fields.add(encode(question.hebrew().explanation()));
            }
            return String.join("\t", fields);
        }).toList();
    }

    static void signed(Path file, List<Question> questions) throws IOException {
        String body = String.join("\n", rows(questions)) + "\n";
        String tag = QuestionFileProtection.authenticate(file, body);
        Files.writeString(file, "# SHA-256: " + checksum(body) + " HMAC=" + tag + "\n" + body);
        QuestionFileProtection.commitAuthentication(file);
    }

    static String checksum(String body) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(body.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static String encode(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
