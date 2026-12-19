package com.cheetahludo;

import java.util.Locale;
import java.util.ResourceBundle;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class QuestionBankNoticeTest {
    @Test void healthyStartupStaysQuietAndRecoveryKeepsItsMessage() {
        assertNull(Main.questionBankNotice(true, false));
        assertEquals("The question workbook was recovered from its authenticated backup.",
                Main.questionBankNotice(true, true));
    }

    @Test void fallbackAndRecoveryShareOneLocalizedNotice() {
        var hebrew = ResourceBundle.getBundle("view.HebrewMessages", Locale.forLanguageTag("he"));
        String offline = Main.questionBankNotice(false, false);
        String recovered = Main.questionBankNotice(true, true);
        String both = Main.questionBankNotice(false, true);
        assertTrue(offline.contains("SQLite is unavailable"));
        assertTrue(offline.contains("only in Excel"));
        assertTrue(hebrew.getString(offline).contains("אינו זמין"));
        assertTrue(hebrew.getString(offline).contains("Excel בלבד"));
        assertEquals(recovered + "\n\n" + offline, both);
        assertEquals(hebrew.getString(recovered) + "\n\n" + hebrew.getString(offline),
                hebrew.getString(both));
    }
}
