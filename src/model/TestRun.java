package model;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

/**
 * The results of one real run of the JUnit tests, by "Class.method". They are read from the reports that Maven
 * writes, or from the copy of such a run that travels with the game. Nothing here decides that a test passed.
 */
public record TestRun(Instant finished, String system, String code, Map<String, Result> results) {
    private static final String SAVED = "/data/quality/test-results.tsv";
    /** Maven leaves the reports of older runs beside the new ones; a whole run is far shorter than this. */
    private static final Duration ONE_RUN = Duration.ofHours(2);

    /** One test method; it has several runs when it is repeated with different values. */
    public record Result(int runs, int passed, int failed, double seconds) {
        Result plus(Result other) {
            return new Result(runs + other.runs, passed + other.passed, failed + other.failed, seconds + other.seconds);
        }
    }

    public int runs() { return results.values().stream().mapToInt(Result::runs).sum(); }
    public int failed() { return results.values().stream().mapToInt(Result::failed).sum(); }

    /** The run that was saved with the game. */
    static TestRun saved() throws IOException {
        try (InputStream in = TestRun.class.getResourceAsStream(SAVED)) {
            if (in == null) throw new IOException("The saved test results are missing.");
            return parse(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)).lines().toList());
        }
    }

    static TestRun parse(List<String> lines) throws IOException {
        try {
            String[] head = lines.get(0).split("\t", -1);
            Map<String, Result> results = new TreeMap<>();
            for (String line : lines.subList(1, lines.size())) {
                if (line.isBlank()) continue;
                String[] part = line.split("\t", -1);
                results.put(part[0], new Result(Integer.parseInt(part[1]), Integer.parseInt(part[2]),
                        Integer.parseInt(part[3]), Double.parseDouble(part[4])));
            }
            return new TestRun(Instant.parse(head[0]), head[1], head[2], results);
        } catch (RuntimeException damaged) {
            throw new IOException("The saved test results are damaged.", damaged);
        }
    }

    public List<String> lines() {
        List<String> lines = new ArrayList<>();
        lines.add(finished + "\t" + system + "\t" + code);
        results.forEach((name, r) -> lines.add(name + "\t" + r.runs + "\t" + r.passed + "\t" + r.failed + "\t"
                + String.format(java.util.Locale.ROOT, "%.3f", r.seconds)));
        return lines;
    }

    /** The last run in a folder of Maven reports, or null when there is none. */
    public static TestRun fromReports(Path folder, String code) throws IOException {
        if (!Files.isDirectory(folder)) return null;
        Map<Path, Instant> reports = new TreeMap<>();
        try (var files = Files.newDirectoryStream(folder, "TEST-*.xml")) {
            for (Path file : files) reports.put(file, Files.getLastModifiedTime(file).toInstant());
        }
        if (reports.isEmpty()) return null;
        Instant finished = reports.values().stream().max(Instant::compareTo).orElseThrow();
        Map<String, Result> results = new TreeMap<>();
        for (var report : reports.entrySet())
            if (report.getValue().isAfter(finished.minus(ONE_RUN))) read(report.getKey(), results);
        return new TestRun(finished, System.getProperty("os.name") + ", Java " + Runtime.version().feature(), code, results);
    }

    private static void read(Path report, Map<String, Result> results) throws IOException {
        try (InputStream in = Files.newInputStream(report)) {
            var cases = parser().parse(in).getElementsByTagName("testcase");
            for (int i = 0; i < cases.getLength(); i++) {
                Element test = (Element) cases.item(i);
                String type = test.getAttribute("classname");
                String name = type.substring(type.lastIndexOf('.') + 1) + "." + test.getAttribute("name").split("[({\\[]", 2)[0];
                boolean failed = has(test, "failure") || has(test, "error"), skipped = has(test, "skipped");
                String time = test.getAttribute("time").replace(",", "");
                results.merge(name, new Result(1, failed || skipped ? 0 : 1, failed ? 1 : 0,
                        time.isEmpty() ? 0 : Double.parseDouble(time)), Result::plus);
            }
        } catch (SAXException | NumberFormatException unfinished) {
            // A report that Maven is still writing: its tests count as not run.
        }
    }

    private static boolean has(Element test, String child) { return test.getElementsByTagName(child).getLength() > 0; }

    private static DocumentBuilder parser() throws IOException {
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            var parser = factory.newDocumentBuilder();
            parser.setErrorHandler(null);
            return parser;
        } catch (ParserConfigurationException missing) {
            throw new IOException(missing);
        }
    }

    /** A fingerprint of all the Java files of the game and of its tests, the same on Windows and on a Mac. */
    public static String fingerprint(Path project) throws IOException {
        Map<String, Path> files = new TreeMap<>();
        for (Path file : javaFiles(project)) files.put(project.relativize(file).toString().replace('\\', '/'), file);
        MessageDigest digest = sha256();
        for (var file : files.entrySet()) {
            digest.update(file.getKey().getBytes(StandardCharsets.UTF_8));
            digest.update(new String(Files.readAllBytes(file.getValue()), StandardCharsets.UTF_8).replace("\r", "")
                    .getBytes(StandardCharsets.UTF_8));
        }
        return HexFormat.of().formatHex(digest.digest()).substring(0, 12);
    }

    static boolean changedAfter(Path project, Instant moment) throws IOException {
        for (Path file : javaFiles(project))
            if (Files.getLastModifiedTime(file).toInstant().isAfter(moment)) return true;
        return false;
    }

    private static List<Path> javaFiles(Path project) throws IOException {
        List<Path> found = new ArrayList<>();
        for (String folder : List.of("src", "test", "test-junit")) {
            if (!Files.isDirectory(project.resolve(folder))) continue;
            try (var files = Files.walk(project.resolve(folder))) {
                files.filter(file -> file.toString().endsWith(".java")).forEach(found::add);
            }
        }
        return found;
    }

    static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
