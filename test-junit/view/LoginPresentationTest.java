package view;

import org.junit.jupiter.api.Test;

import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

class LoginPresentationTest {
    @Test
    void clearingRevealedPasswordRestoresMaskAndAccessibleAction() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var field = new LoginSecretField(Locale.ENGLISH);
            var toggle = (JToggleButton) ((BorderLayout) field.getLayout()).getLayoutComponent(BorderLayout.LINE_END);
            field.input().setText("test input");
            toggle.doClick(0);
            assertFalse(field.input().echoCharIsSet());
            assertEquals("Hide entered text", toggle.getAccessibleContext().getAccessibleName());
            field.clear();
            assertTrue(field.input().echoCharIsSet());
            assertEquals(0, field.input().getPassword().length);
            assertEquals("Show entered text", toggle.getAccessibleContext().getAccessibleName());
        });
    }

    @Test
    void fallbackNoticeExplainsExactOnlyChecksInBothLanguages() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            boolean previous = Messages.isHebrew();
            String key = "Question saved. The similar-meaning check is not available on this computer, so only exact duplicates were checked.";
            try {
                Messages.apply(false);
                assertEquals(key, Messages.get(key));
                Messages.apply(true);
                assertEquals("השאלה נשמרה. בדיקת הדמיון במשמעות אינה זמינה במחשב זה, ולכן נבדקו רק כפילויות מדויקות.", Messages.get(key));
            } finally {
                Messages.apply(previous);
            }
        });
    }
}
