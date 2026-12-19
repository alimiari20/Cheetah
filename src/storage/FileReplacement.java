package storage;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Replaces a saved file in one step. Windows refuses this while another task has the old file open,
 * for example the database copy or a virus scanner, so a refused replacement is tried again for a short time.
 */
public final class FileReplacement {
    private static final int ATTEMPTS = 20;
    private static final long PAUSE_MILLIS = 50;

    private FileReplacement() {}

    public static void replace(Path temporary, Path file) throws IOException {
        for (int attempt = 1; ; attempt++) {
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (AtomicMoveNotSupportedException unsupported) {
                throw unsupported;
            } catch (FileSystemException busy) {
                if (attempt == ATTEMPTS) throw busy;
                pause(busy);
            }
        }
    }

    private static void pause(FileSystemException busy) throws FileSystemException {
        try {
            Thread.sleep(PAUSE_MILLIS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw busy;
        }
    }
}
