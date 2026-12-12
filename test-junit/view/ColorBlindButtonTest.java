package view;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.swing.Icon;
import javax.swing.JButton;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.UUID;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Raghad Tarabeh / Iteration 3: the colour-blind button in the game's top row
 * (an eye that turns the team shapes on and off, with a hover text in English and Hebrew).
 */
class ColorBlindButtonTest {
    private Preferences settings;

    @BeforeEach
    void useTemporarySettings() {
        settings = Preferences.userRoot().node("/com/cheetahludo/test/" + UUID.randomUUID());
        Messages.apply(false);
    }

    @AfterEach
    void removeTemporarySettings() throws Exception {
        if (ColorBlindMode.isOn()) ColorBlindMode.button(settings).doClick();   // later tests expect the heroes
        settings.removeNode();
        Messages.apply(false);
    }

    // CB-01
    @Test
    void theModeIsOffUntilThePlayerTurnsItOn() {
        assertFalse(ColorBlindMode.load(settings));
        assertFalse(ColorBlindMode.button(settings).isSelected());
        assertFalse(ColorBlindMode.isOn());
    }

    // CB-02
    @Test
    void clickingTheEyeTurnsTheModeOnAndClickingAgainTurnsItOff() {
        JButton eye = ColorBlindMode.button(settings);
        eye.doClick();
        assertTrue(ColorBlindMode.isOn());
        assertTrue(eye.isSelected());
        eye.doClick();
        assertFalse(ColorBlindMode.isOn());
        assertFalse(eye.isSelected());
    }

    // CB-03
    @Test
    void theChoiceIsSavedAndComesBackInTheNextGame() {
        ColorBlindMode.button(settings).doClick();
        assertTrue(ColorBlindMode.load(settings));
        JButton nextGame = ColorBlindMode.button(settings);
        assertTrue(nextGame.isSelected());
        assertTrue(ColorBlindMode.isOn());
    }

    // CB-04
    @Test
    void theHoverTextSaysWhatTheButtonDoesAndWhetherItIsOn() {
        JButton eye = ColorBlindMode.button(settings);
        String off = eye.getToolTipText();
        assertTrue(off.contains("Colour-blind mode"), off);
        assertTrue(off.contains("OFF"), off);
        eye.doClick();
        String on = eye.getToolTipText();
        assertTrue(on.contains("ON"), on);
        assertNotEquals(off, on);
        assertEquals(on, eye.getAccessibleContext().getAccessibleName());   // screen readers read the same text
    }

    // CB-05
    @Test
    void theHoverTextIsTranslatedToHebrew() {
        JButton eye = ColorBlindMode.button(settings);
        Messages.apply(true);
        Messages.refresh(eye);
        String off = eye.getToolTipText();
        assertFalse(off.contains("Colour-blind"), off);
        assertTrue(off.chars().anyMatch(c -> c >= 0x05D0 && c <= 0x05EA), off);   // Hebrew letters
        eye.doClick();
        String on = eye.getToolTipText();
        assertNotEquals(off, on);
        assertTrue(on.chars().anyMatch(c -> c >= 0x05D0 && c <= 0x05EA), on);
    }

    // CB-06
    @Test
    void theEyeIconIsCrispAndLooksDifferentWhenTheModeIsOn() {
        JButton eye = ColorBlindMode.button(settings);
        Icon icon = eye.getIcon();
        assertTrue(icon.getIconWidth() >= 16 && icon.getIconHeight() >= 12);
        BufferedImage off = draw(eye, icon);
        for (int y = 0; y < off.getHeight(); y++) for (int x = 0; x < off.getWidth(); x++) {
            int alpha = off.getRGB(x, y) >>> 24;
            assertTrue(alpha == 0 || alpha == 255, "soft pixel at " + x + "," + y);       // pixel art: no blurred edges
        }
        eye.doClick();
        BufferedImage on = draw(eye, icon);
        boolean different = false;
        for (int y = 0; y < on.getHeight() && !different; y++)
            for (int x = 0; x < on.getWidth(); x++) if (on.getRGB(x, y) != off.getRGB(x, y)) { different = true; break; }
        assertTrue(different);
    }

    private static BufferedImage draw(JButton owner, Icon icon) {
        BufferedImage image = new BufferedImage(icon.getIconWidth(), icon.getIconHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        icon.paintIcon(owner, g, 0, 0);
        g.dispose();
        return image;
    }
}
