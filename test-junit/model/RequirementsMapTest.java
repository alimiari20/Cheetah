package model;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import model.RequirementsMap.State;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The links between the SRS and the tests, and the reading of a real test run. */
class RequirementsMapTest {
    private static final Instant NOW = Instant.parse("2026-12-27T10:00:00Z");
    @TempDir Path project;

    @Test
    void everyRequirementAppearsOnceAndEveryLinkedTestExists() throws Exception {
        var map = RequirementsMap.of(RequirementsMap.links(), run(Map.of()), false);
        assertEquals(93, map.requirements().size());
        var numbers = new HashSet<String>();
        var sources = new TreeMap<String, String>();
        try (var files = Files.walk(Path.of("test-junit"))) {
            for (Path file : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator)
                sources.put(file.getFileName().toString().replace(".java", ""), Files.readString(file));
        }
        for (var requirement : map.requirements()) {
            assertTrue(numbers.add(requirement.id()), requirement.id() + " appears twice");
            assertFalse(requirement.textChanged(), requirement.id() + ": review its tests, then update its fingerprint to "
                    + RequirementsMap.fingerprint(requirement.text()));
            for (var check : requirement.checks()) {
                String[] name = check.name().split("\\.");
                assertTrue(sources.containsKey(name[0]), requirement.id() + ": no class " + name[0]);
                assertTrue(Pattern.compile("@(Test|ParameterizedTest|RepeatedTest)[^;{}]*(\\{[^{}]*}[^;{}]*)*void\\s+" + name[1] + "\\s*\\(")
                        .matcher(sources.get(name[0])).find(), requirement.id() + ": no test " + check.name());
            }
        }
    }

    @Test
    void theStateComesOnlyFromTheResults() throws Exception {
        var run = run(Map.of("A.good", new TestRun.Result(3, 3, 0, .1), "A.bad", new TestRun.Result(3, 2, 1, .1),
                "A.skipped", new TestRun.Result(1, 0, 0, 0)));
        assertEquals(State.PASSED, state("A.good", "", "text", run));
        assertEquals(State.FAILED, state("A.good A.bad A.unknown", "", "text", run));
        assertEquals(State.NOT_RUN, state("A.good A.unknown", "", "text", run));
        assertEquals(State.NOT_RUN, state("A.skipped", "", "text", run), "a skipped test proves nothing");
        assertEquals(State.NO_TEST, state("", "why", "text", run));
        assertEquals(State.REVIEW, state("A.good", "check this", "text", run));
        assertEquals(State.REVIEW, state("A.good", "", "another text", run), "the text changed after the tests were chosen");
    }

    @Test
    void theMostUrgentComesFirstAndATestLeadsBackToItsRequirements() throws Exception {
        var run = run(Map.of("A.good", new TestRun.Result(1, 1, 0, 0), "A.bad", new TestRun.Result(1, 0, 1, 0)));
        var map = RequirementsMap.of(List.of(link("1", "A.good", "", "t"), link("2", "", "why", "t"), link("3", "A.good A.bad", "", "t")), run, false);
        assertEquals(List.of("3", "2"), map.attention().stream().map(r -> r.id()).toList());
        assertEquals(List.of("1", "3"), map.checkedBy("A.good"));
        assertEquals(2, map.tested());
        assertEquals(List.of("3"), map.search("BAD").stream().map(r -> r.id()).toList());
    }

    @Test
    void theReportsOfMavenAreReadAndOldOrUnfinishedOnesAreNot() throws Exception {
        assertNull(TestRun.fromReports(project.resolve("nothing"), ""));
        report("One", NOW, "<testsuite><testcase classname=\"model.One\" name=\"a(int)[1]\" time=\"1,000.5\"/>"
                + "<testcase classname=\"model.One\" name=\"a(int)[2]\" time=\"0.5\"><failure/></testcase>"
                + "<testcase classname=\"model.One\" name=\"b\" time=\"0\"><skipped/></testcase></testsuite>");
        report("Old", NOW.minus(Duration.ofDays(1)), "<testsuite><testcase classname=\"model.Old\" name=\"a\" time=\"0\"/></testsuite>");
        report("Half", NOW, "<testsuite><testcase classname=\"model.Half\" name=\"a\"");
        var run = TestRun.fromReports(project.resolve("target/surefire-reports"), "code");
        assertEquals(Map.of("One.a", new TestRun.Result(2, 1, 1, 1001), "One.b", new TestRun.Result(1, 0, 0, 0)), run.results());
        assertEquals(NOW, run.finished());
        assertEquals(3, run.runs());
        assertEquals(run, TestRun.parse(run.lines()), "saved and read again");
    }

    @Test
    void insideTheProjectTheNewerRunCountsAndALaterChangeIsReported() throws Exception {
        var saved = RequirementsMap.load(project);
        assertFalse(saved.codeChanged(), "outside the project there is no code to compare");
        Files.createDirectories(project.resolve("test-junit"));
        Path code = Files.writeString(Files.createDirectories(project.resolve("src")).resolve("Game.java"), "class Game {}\n");
        Files.writeString(project.resolve("pom.xml"), "<project/>");
        assertTrue(RequirementsMap.load(project).codeChanged(), "other code than that of the saved run");
        assertEquals(saved.run(), RequirementsMap.load(project).run());

        // whole seconds: Windows keeps the time of a file less exactly than a Mac
        Instant later = saved.run().finished().plus(Duration.ofDays(1)).truncatedTo(ChronoUnit.SECONDS);
        report("One", later, "<testsuite><testcase classname=\"model.One\" name=\"a\" time=\"0\"/></testsuite>");
        Files.setLastModifiedTime(code, FileTime.from(later.minusSeconds(60)));
        var map = RequirementsMap.load(project);
        assertEquals(later, map.run().finished());
        assertFalse(map.codeChanged());
        assertEquals(91, map.in(State.NOT_RUN).size(), "the tests of the saved run are not mixed into the new one");
        Files.setLastModifiedTime(code, FileTime.from(later.plusSeconds(60)));
        assertTrue(RequirementsMap.load(project).codeChanged());
    }

    @Test
    void theFingerprintOfTheCodeIsTheSameOnEveryComputer() throws Exception {
        Path code = Files.createDirectories(project.resolve("src")).resolve("Game.java");
        Files.writeString(code, "a\nb\n");
        String mac = TestRun.fingerprint(project);
        Files.writeString(code, "a\r\nb\r\n");
        assertEquals(mac, TestRun.fingerprint(project));
        Files.writeString(code, "a\nc\n");
        assertNotEquals(mac, TestRun.fingerprint(project));
    }

    @Test
    void damagedFilesAreReported() {
        assertThrows(IOException.class, () -> TestRun.parse(List.of()));
        assertThrows(IOException.class, () -> TestRun.parse(List.of("yesterday\tx\ty")));
        assertThrows(IOException.class, () -> TestRun.parse(List.of(NOW + "\tx\ty", "A.b\tone")));
        assertThrows(IOException.class, () -> RequirementsMap.of(List.of("3.2.1.3.1\tonly two"), run(Map.of()), false));
    }

    private static State state(String tests, String note, String text, TestRun run) throws IOException {
        String line = String.join("\t", "3.2.1.3.1", RequirementsMap.fingerprint("text"), tests, note, text);
        return RequirementsMap.of(List.of(line), run, false).requirements().get(0).state();
    }

    private static String link(String id, String tests, String note, String text) {
        return String.join("\t", id, RequirementsMap.fingerprint(text), tests, note, text);
    }

    private static TestRun run(Map<String, TestRun.Result> results) { return new TestRun(NOW, "system", "code", results); }

    private void report(String name, Instant when, String xml) throws IOException {
        Path file = Files.createDirectories(project.resolve("target/surefire-reports")).resolve("TEST-model." + name + ".xml");
        Files.writeString(file, xml);
        Files.setLastModifiedTime(file, FileTime.from(when));
    }
}
