package model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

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

    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void everyBoardOpensOnATurkishComputer(Difficulty difficulty) {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        Board board = new BoardRepository().load(difficulty);
        assertEquals(difficulty, board.difficulty());
    }

    @ParameterizedTest
    @CsvSource({"RED, red-0", "GREEN, green-0", "YELLOW, yellow-0", "BLUE, blue-0"})
    void pieceIdsDoNotDependOnTheComputerLanguage(PlayerColor color, String id) {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        assertEquals(id, new Piece(color, 0).id());
    }
}
