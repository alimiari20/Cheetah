package view;

import controller.GameController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.NoSuchFileException;

import static org.junit.jupiter.api.Assertions.*;

/** When the match history cannot be saved, the player reads why in plain words, never the file paths. */
class HistorySaveMessageTest {
    private static final String BUSY = "C:\\Users\\Player\\.cheetah-ludo\\history-6898984122094254123.tmp";
    private static final String FILE = "C:\\Users\\Player\\.cheetah-ludo\\history.csv";

    @AfterEach
    void backToEnglish() {
        Messages.apply(false);
    }

    // UT-RT-177
    @Test
    void aHistoryFileOpenInAnotherProgramIsExplainedWithoutPaths() {
        String text = GameController.historySaveFailure(new AccessDeniedException(BUSY, FILE, null));
        assertEquals("Could not save local history: The history file is open in another program. "
                + "Close it and try again.", text);
    }

    // UT-RT-178
    @Test
    void anyOtherSaveFailureIsExplainedWithoutPaths() {
        for (Exception failure : new Exception[] {
                new NoSuchFileException(FILE), new IOException("Disk full: " + FILE), new SecurityException(FILE)}) {
            String text = GameController.historySaveFailure(failure);
            assertEquals("Could not save local history: The history file could not be written. Try again later.", text);
            assertFalse(text.contains(":\\"), "no path: " + text);
        }
    }

    // UT-RT-179
    @Test
    void bothReasonsHaveAHebrewTranslation() {
        Messages.apply(true);
        for (Exception failure : new Exception[] {new AccessDeniedException(FILE), new IOException(FILE)}) {
            String text = Messages.get(GameController.historySaveFailure(failure));
            assertTrue(text.startsWith("שמירת היסטוריית המשחקים נכשלה: "), text);
            assertFalse(text.matches(".*[A-Za-z].*"), "every word is translated: " + text);
        }
    }
}
