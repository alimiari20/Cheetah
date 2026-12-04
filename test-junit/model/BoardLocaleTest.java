package model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * US7: every board must open whatever language the computer uses.
 * In Turkish, "MEDIUM".toLowerCase() gives "medıum" (dotless i), so the Medium board file was not found.
 */
class BoardLocaleTest {

    private final Locale original = Locale.getDefault();

    @AfterEach
    void restoreLanguage() {
        Locale.setDefault(original);
    }

    @Test
    void everyBoardOpensOnATurkishComputer() {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        BoardRepository repository = new BoardRepository();
        for (Difficulty difficulty : Difficulty.values()) {
            Board board = repository.load(difficulty);
            assertEquals(difficulty, board.difficulty());
        }
    }

    @Test
    void pieceIdsDoNotDependOnTheComputerLanguage() {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        for (PlayerColor color : PlayerColor.values()) {
            String id = new Piece(color, 0).id();
            assertTrue(id.matches("[a-z]+-0"), id);
        }
    }
}
