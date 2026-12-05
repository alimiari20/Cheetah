package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;

class UnfinishedOpponentExitDefectReproTest {
    @Test
    void leavingDuringOpponentSelectionStillAllowsNewGame(@TempDir Path directory) throws Exception {
        UnfinishedMatchExitTest.exerciseExit(directory, true);
    }
}
