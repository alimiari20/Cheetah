package model;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Run after "mvn test", from the project folder: keeps the results of that run inside the game for the requirements map. */
public final class SaveTestRun {
    private SaveTestRun() {}

    public static void main(String[] arguments) throws IOException {
        Path project = Path.of("");
        TestRun run = TestRun.fromReports(project.resolve("target/surefire-reports"), TestRun.fingerprint(project));
        if (run == null) throw new IOException("There are no test reports. Run mvn test first.");
        Files.write(project.resolve("src/data/quality/test-results.tsv"), run.lines());
        System.out.println(run.runs() + " checks, " + run.failed() + " failed, " + run.finished());
    }
}
