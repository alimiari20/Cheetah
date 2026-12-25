package storage;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.condition.OS;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * A file that the system refuses to replace, although it can still be read, until it is closed here.
 * On Windows that is any file which another program has open. A Mac and Linux do replace an open file.
 * They refuse only a locked one: "Locked" in the Get Info window of a Mac, the immutable attribute on Linux.
 */
public final class HeldFile implements AutoCloseable {
    private final Path file;
    private final FileChannel reader;

    private HeldFile(Path file, FileChannel reader) {
        this.file = file;
        this.reader = reader;
    }

    /** The options are for the open file on Windows. Without a way to lock the file, the test is skipped and says why. */
    public static HeldFile hold(Path file, OpenOption... windows) throws Exception {
        if (OS.WINDOWS.isCurrentOs()) {
            Set<OpenOption> options = new HashSet<>(List.of(windows));
            options.add(StandardOpenOption.READ);
            return new HeldFile(file, FileChannel.open(file, options));
        }
        boolean locked = run(lock(true, file));
        if (OS.MAC.isCurrentOs()) assertTrue(locked, "a Mac can always lock its own file");
        assumeTrue(locked, "Only an administrator can lock a file on Linux");
        return new HeldFile(file, null);
    }

    @Override public void close() throws Exception {
        if (reader != null) reader.close();
        else assertTrue(run(lock(false, file)), "the file is unlocked again");
    }

    private static List<String> lock(boolean on, Path file) {
        if (OS.MAC.isCurrentOs()) return List.of("chflags", on ? "uchg" : "nouchg", file.toString());
        return asAdministrator("chattr", on ? "+i" : "-i", file.toString());
    }

    /** Gives the file to a user of the system; false when only an administrator may do that. */
    public static boolean giveToAnotherUser(Path file) throws Exception {
        if (!OS.WINDOWS.isCurrentOs()) return run(asAdministrator("chown", "daemon", file.toString()));
        try {
            Files.setOwner(file, file.getFileSystem().getUserPrincipalLookupService().lookupPrincipalByName("SYSTEM"));
            return true;
        } catch (IOException refused) {
            return false;
        }
    }

    private static List<String> asAdministrator(String... words) {
        var command = new ArrayList<String>();
        // GitHub's computers allow this without a password; nobody else is asked for one
        if (System.getenv("CI") != null && !"root".equals(System.getProperty("user.name"))) command.addAll(List.of("sudo", "-n"));
        command.addAll(List.of(words));
        return command;
    }

    private static boolean run(List<String> command) throws InterruptedException {
        try {
            var process = new ProcessBuilder(command).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            return process.waitFor(10, TimeUnit.SECONDS) && process.exitValue() == 0;
        } catch (IOException missing) {
            return false;
        }
    }
}
