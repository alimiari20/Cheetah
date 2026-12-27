package model;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/** Every requirement of the SRS, the tests that check it, and what these tests said in the last real run. */
public record RequirementsMap(List<Requirement> requirements, TestRun run, boolean codeChanged) {
    private static final String LINKS = "/data/quality/requirements.tsv";

    /** From the most urgent to the best. */
    public enum State { FAILED, NO_TEST, NOT_RUN, REVIEW, PASSED }

    /** A test of a requirement; the result is null when the last run did not include it. */
    public record Check(String name, TestRun.Result result) {
        public State state() {
            if (result == null) return State.NOT_RUN;
            if (result.failed() > 0) return State.FAILED;
            return result.passed() == result.runs() ? State.PASSED : State.NOT_RUN;     // a skipped test proves nothing
        }
    }

    /**
     * @param note          why there is no test, or what has to be reviewed; may be empty
     * @param textChanged   the SRS text is not the text for which the tests were chosen
     */
    public record Requirement(String id, String text, List<Check> checks, String note, boolean textChanged) {
        public State state() {
            if (checks.isEmpty()) return State.NO_TEST;
            for (State state : List.of(State.FAILED, State.NOT_RUN))
                if (checks.stream().anyMatch(check -> check.state() == state)) return state;
            return textChanged || !note.isEmpty() ? State.REVIEW : State.PASSED;
        }

        /** The chapter, for example 3.2.4 of 3.2.4.3.16 and 3.3 of 3.3.2. */
        public String chapter() { return id.startsWith("3.2.") ? id.substring(0, 5) : id.substring(0, 3); }
        public String number() { return id.substring(id.lastIndexOf('.') + 1); }
    }

    /**
     * Inside the project folder the newest run counts: the reports of Maven or the saved run. A game that was
     * installed somewhere else has only the saved run.
     */
    public static RequirementsMap load(Path project) throws IOException {
        TestRun run = TestRun.saved();
        boolean changed = false;
        if (Files.isRegularFile(project.resolve("pom.xml")) && Files.isDirectory(project.resolve("test-junit"))) {
            TestRun local = TestRun.fromReports(project.resolve("target/surefire-reports"), "");
            if (local != null && local.finished().isAfter(run.finished())) {
                run = local;
                changed = TestRun.changedAfter(project, run.finished());
            } else {
                changed = !TestRun.fingerprint(project).equals(run.code());
            }
        }
        return of(links(), run, changed);
    }

    static List<String> links() throws IOException {
        try (InputStream in = RequirementsMap.class.getResourceAsStream(LINKS)) {
            if (in == null) throw new IOException("The list of requirements is missing.");
            return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)).lines().toList();
        }
    }

    /** Each line: number, fingerprint of the text when the tests were chosen, tests, note, text. */
    static RequirementsMap of(List<String> links, TestRun run, boolean codeChanged) throws IOException {
        List<Requirement> requirements = new ArrayList<>();
        for (String line : links) {
            if (line.isBlank()) continue;
            String[] part = line.split("\t", -1);
            if (part.length != 5) throw new IOException("The list of requirements is damaged.");
            List<Check> checks = new ArrayList<>();
            for (String test : part[2].split(" ")) if (!test.isEmpty()) checks.add(new Check(test, run.results().get(test)));
            requirements.add(new Requirement(part[0], part[4], List.copyOf(checks), part[3], !part[1].equals(fingerprint(part[4]))));
        }
        return new RequirementsMap(List.copyOf(requirements), run, codeChanged);
    }

    static String fingerprint(String text) {
        return HexFormat.of().formatHex(TestRun.sha256().digest(text.getBytes(StandardCharsets.UTF_8))).substring(0, 8);
    }

    public List<Requirement> in(State state) {
        return requirements.stream().filter(requirement -> requirement.state() == state).toList();
    }

    /** Everything that is not simply passed, the most urgent first. */
    public List<Requirement> attention() {
        return requirements.stream().filter(requirement -> requirement.state() != State.PASSED)
                .sorted(java.util.Comparator.comparing(Requirement::state)).toList();
    }

    public int tested() { return (int) requirements.stream().filter(r -> !r.checks().isEmpty()).count(); }

    /** The other direction: the requirements that one test checks. */
    public List<String> checkedBy(String test) {
        return requirements.stream().filter(r -> r.checks().stream().anyMatch(check -> check.name().equals(test)))
                .map(Requirement::id).toList();
    }

    public List<Requirement> search(String words) {
        String wanted = words.strip().toLowerCase(Locale.ROOT);
        return requirements.stream().filter(r -> r.id().startsWith(wanted) || r.text().toLowerCase(Locale.ROOT).contains(wanted)
                || r.checks().stream().anyMatch(check -> check.name().toLowerCase(Locale.ROOT).contains(wanted))).toList();
    }
}
