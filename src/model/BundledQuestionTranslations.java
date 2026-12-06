package model;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Offline Hebrew sidecar for the two immutable bundled question sources. */
final class BundledQuestionTranslations {
    private static final String RESOURCE = "/com/cheetahludo/model/data/questions-he.tsv";
    private static final System.Logger LOG = System.getLogger(BundledQuestionTranslations.class.getName());

    private record Entry(String fingerprint, QuestionTranslation translation) {}

    private static final class Catalog {
        static final Map<String, Entry> ENTRIES = load();
    }

    private BundledQuestionTranslations() {}

    static Optional<QuestionTranslation> find(Question question) {
        Entry entry = Catalog.ENTRIES.get(question.id());
        if (entry == null || !entry.fingerprint().equals(fingerprint(question))) {
            return Optional.empty();
        }
        return Optional.of(entry.translation());
    }

    private static Map<String, Entry> load() {
        var stream = BundledQuestionTranslations.class.getResourceAsStream(RESOURCE);
        if (stream == null) {
            LOG.log(System.Logger.Level.WARNING, "Bundled Hebrew question translations are unavailable.");
            return Map.of();
        }
        try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8.newDecoder()))) {
            var entries = new HashMap<String, Entry>();
            String row;
            while ((row = reader.readLine()) != null) {
                if (row.isBlank() || row.startsWith("#")) continue;
                String[] fields = row.split("\\t", -1);
                if (fields.length != 8 || !fields[1].matches("[0-9a-f]{64}") || fields[0].isBlank()) {
                    throw new IOException("Invalid translation record.");
                }
                var translation = new QuestionTranslation(fields[2],
                        List.of(fields[3], fields[4], fields[5], fields[6]), fields[7]);
                if (entries.putIfAbsent(fields[0], new Entry(fields[1], translation)) != null) {
                    throw new IOException("Duplicate translation identifier.");
                }
            }
            return Map.copyOf(entries);
        } catch (IOException | IllegalArgumentException invalid) {
            LOG.log(System.Logger.Level.WARNING, "Bundled Hebrew question translations failed validation.");
            return Map.of();
        }
    }

    private static String fingerprint(Question question) {
        var fields = new ArrayList<>(List.of(question.id(), question.difficulty().name(),
                question.category(), question.text(), Integer.toString(question.correctIndex())));
        fields.addAll(question.choices());
        fields.add(question.explanation());
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (String field : fields) {
                digest.update((field.length() + ":").getBytes(StandardCharsets.UTF_8));
                digest.update(field.getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
