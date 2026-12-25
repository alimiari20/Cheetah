package security;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Finds the salted verifiers of the evaluation account. */
public final class EvaluationBundle {
    /** Copy of the evaluation verifiers packaged inside the JAR (salted PBKDF2 verifiers only, never the secrets). */
    private static final String PACKAGED_BUNDLE = "/security/admin-evaluation.verifiers";

    private EvaluationBundle() {}

    public static Path path() throws IOException {
        Path beside;
        try {
            Path application = Path.of(EvaluationBundle.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path directory = Files.isDirectory(application) ? application : application.getParent();
            beside = directory.resolve("admin-evaluation.verifiers");
        } catch (URISyntaxException | IllegalArgumentException ex) {
            throw new IOException("Unable to locate the evaluation credential bundle.", ex);
        }
        if (Files.isRegularFile(beside)) return beside;   // a bundle next to the JAR still comes first
        try (var input = EvaluationBundle.class.getResourceAsStream(PACKAGED_BUNDLE)) {
            if (input == null) return beside;             // nothing packaged: the usual "missing" message
            Path copy = Files.createTempFile("cheetah-evaluation-", ".verifiers");
            copy.toFile().deleteOnExit();
            Files.write(copy, input.readNBytes(1025));
            return copy;
        }
    }
}
