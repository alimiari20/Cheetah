package view;

import model.PlayerColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Raghad Tarabeh / Iteration 3 (bonus): in colour-blind mode every team wears its own sign on its heroes' heads
 * (red horns, yellow crown, green feather, blue heart), so the teams can be told apart without their colours.
 */
class TeamMarksTest {
    private static final String LETTERS = ".OLTGR";
    private static final double[] DIAMETERS = {18, 23, 28, 34.5, 60, 88, 120};
    private Preferences settings;

    @BeforeEach
    void modeOff() {
        settings = Preferences.userRoot().node("/com/cheetahludo/test/" + UUID.randomUUID());
        ColorBlindMode.button(settings);                 // empty settings: the mode starts off
    }

    @AfterEach
    void removeTemporarySettings() throws Exception {
        if (ColorBlindMode.isOn()) ColorBlindMode.button(settings).doClick();
        settings.removeNode();
    }

    // TM-01
    @Test
    void everyTeamHasItsOwnSign() {
        Set<String> names = new HashSet<>(), big = new HashSet<>(), small = new HashSet<>(), icons = new HashSet<>();
        for (PlayerColor team : PlayerColor.values()) {
            names.add(TeamMarks.name(team));
            big.add(String.join("/", TeamMarks.mark(team, false)));
            small.add(String.join("/", TeamMarks.mark(team, true)));
            icons.add(String.join("/", TeamMarks.icon(team)));
        }
        assertEquals(Set.of("horns", "crown", "feather", "heart"), names);
        assertEquals(4, big.size());
        assertEquals(4, small.size());
        assertEquals(4, icons.size());
    }

    // TM-02
    @Test
    void theSignsAreTidyPixelArt() {
        for (PlayerColor team : PlayerColor.values()) {
            for (boolean isSmall : new boolean[]{false, true}) {
                String[] mark = TeamMarks.mark(team, isSmall);
                for (String row : mark) {
                    assertEquals(mark[0].length(), row.length(), team.name());
                    for (char letter : row.toCharArray()) assertTrue(LETTERS.indexOf(letter) >= 0, team + " uses " + letter);
                }
            }
            assertTrue(TeamMarks.mark(team, true).length < TeamMarks.mark(team, false).length, team.name());
            String[] icon = TeamMarks.icon(team);
            assertTrue(icon.length <= 8, team.name());
            for (String row : icon) assertTrue(row.matches("[#.]{9}"), team.name());
        }
    }

    // TM-03
    @Test
    void theSignsAreShownOnlyWhileTheModeIsOn() {
        BufferedImage plain = draw(PlayerColor.BLUE, 0, 88);
        ColorBlindMode.button(settings).doClick();
        assertTrue(differs(plain, draw(PlayerColor.BLUE, 0, 88)), "no sign was drawn");
        ColorBlindMode.button(settings).doClick();
        assertFalse(differs(plain, draw(PlayerColor.BLUE, 0, 88)), "the sign stayed after the mode was turned off");
    }

    // TM-04
    @Test
    void theSignSitsOnTheHeadAndTheHeroKeepsItsPlace() {
        for (PlayerColor team : PlayerColor.values()) for (int hero = 0; hero < 4; hero++) for (double diameter : DIAMETERS) {
            Rectangle plain = ink(draw(team, hero, diameter));
            ColorBlindMode.button(settings).doClick();
            Rectangle signed = ink(draw(team, hero, diameter));
            ColorBlindMode.button(settings).doClick();
            String where = team + " hero " + hero + " at " + diameter;
            assertEquals(plain.getMaxY(), signed.getMaxY(), where + ": the feet moved");
            assertTrue(signed.y <= plain.y, where);
            assertTrue(signed.height <= plain.height * 1.35, where + ": the sign is too big");
        }
    }

    // TM-05
    @Test
    void theWizardWearsTheSignOnHisHatAndOnlyTheHeartOnTheTip() {
        for (PlayerColor team : PlayerColor.values()) for (boolean isSmall : new boolean[]{false, true}) {
            String[] hat = isSmall ? BoardPanel.COMPACT_HEROES[1] : HEROES_WIZARD();
            int centre = isSmall ? BoardPanel.COMPACT_CENTRE[1] : 16;
            String[] signed = TeamMarks.withMark(hat, 1, centre, isSmall, team);
            if (team == PlayerColor.BLUE) assertTrue(signed.length > hat.length, "the heart stands on the tip");
            else assertEquals(hat.length, signed.length, team + ": the sign must sit on the hat, not above it");
        }
    }

    // TM-06
    @Test
    void signedHeroesInACastleStayInsideTheWhiteCastleWithoutTouchingEachOther() {
        ColorBlindMode.button(settings).doClick();
        for (double s : new double[]{36, 38.6, 45, 52.8, 60}) {
            for (double scale : new double[]{1, 1.25, 1.5}) {
                double[] yard = {0, 0, 6 * s, 6 * s};
                double margin = .25 * s * scale, size = 6 * s * scale;   // the coloured frame around the white castle
                for (PlayerColor team : PlayerColor.values()) {
                    Rectangle[] ink = new Rectangle[4];
                    for (int number = 0; number < 4; number++) {
                        double[][] spot = new double[1][];
                        int hero = number;
                        ColorBlindMode.onGameScreen(() -> spot[0] = BoardPanel.castleSpot(yard, hero, s, scale));
                        BufferedImage image = new BufferedImage((int) Math.ceil(size), (int) Math.ceil(size), BufferedImage.TYPE_INT_ARGB);
                        Graphics2D g = image.createGraphics();
                        g.scale(scale, scale);
                        ColorBlindMode.onGameScreen(() -> BoardPanel.paintHero(g, hero, Theme.player(team), spot[0][0], spot[0][1], spot[0][2], false));
                        g.dispose();
                        ink[number] = ink(image);
                        String where = team + " s=" + s + " scale=" + scale + " #" + number + " " + ink[number];
                        assertTrue(ink[number].x >= margin - 1 && ink[number].getMaxX() <= size - margin + 1, where);
                        assertTrue(ink[number].y >= margin - 1 && ink[number].getMaxY() <= size - margin + 1, where);
                    }
                    for (int a = 0; a < 4; a++) for (int b = a + 1; b < 4; b++)
                        assertFalse(ink[a].intersects(ink[b]), team + " s=" + s + " scale=" + scale + " " + a + "/" + b);
                }
            }
        }
    }

    // TM-07
    @Test
    void lastMovesShowTheSignInTheTeamColourInsideTheMarker() {
        for (PlayerColor team : PlayerColor.values()) {
            BufferedImage image = new BufferedImage(10, 16, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = image.createGraphics();
            ColorBlindMode.paintMark(g, team, 0, 4, 1);
            g.dispose();
            String[] icon = TeamMarks.icon(team);
            for (int row = 0; row < 12; row++) for (int col = 0; col < 10; col++) {
                boolean wanted = row >= 4 && row - 4 < icon.length && col < 9 && icon[row - 4].charAt(col) == '#';
                int pixel = image.getRGB(col, row);
                if (wanted) assertEquals(Theme.player(team).getRGB(), pixel, team + " " + row + "," + col);
                else assertEquals(0, pixel >>> 24, team + " " + row + "," + col);
            }
        }
    }

    // TM-08
    @Test
    void aColourThatIsNotATeamGetsNoSign() {
        for (PlayerColor team : PlayerColor.values()) assertEquals(team, ColorBlindMode.teamOf(Theme.player(team)));
        assertNull(ColorBlindMode.teamOf(Color.GRAY));
        BufferedImage grey = draw(Color.GRAY, 88);
        ColorBlindMode.button(settings).doClick();
        assertFalse(differs(grey, draw(Color.GRAY, 88)), "the grey castle ghost must not wear a sign");
    }

    // TM-09
    @Test
    void otherScreensShowThePlainHeroesEvenWhileTheEyeIsOn() {
        ColorBlindMode.button(settings).doClick();
        assertTrue(ColorBlindMode.isOn());
        for (PlayerColor team : PlayerColor.values()) {
            BufferedImage firstPlayerScreen = new BufferedImage(240, 240, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = firstPlayerScreen.createGraphics();
            BoardPanel.paintHero(g, 0, Theme.player(team), 120, 120, 88, false);   // painted outside the game screen
            g.dispose();
            ColorBlindMode.button(settings).doClick();
            BufferedImage plain = new BufferedImage(240, 240, BufferedImage.TYPE_INT_ARGB);
            g = plain.createGraphics();
            BoardPanel.paintHero(g, 0, Theme.player(team), 120, 120, 88, false);
            g.dispose();
            ColorBlindMode.button(settings).doClick();
            assertFalse(differs(plain, firstPlayerScreen), team + " wears a sign outside the game screen");
            assertTrue(differs(plain, draw(team, 0, 88)), team + " has no sign on the game screen");
        }
    }

    // TM-10
    @Test
    void castleHeroesHaveTheSameSizeAndPlaceWithTheEyeOnOrOff() {
        for (double s = 30; s <= 64; s += 1.5) for (double scale : new double[]{1, 1.25, 1.5}) for (int number = 0; number < 4; number++) {
            double[] yard = {0, 0, 6 * s, 6 * s};
            double[][] spot = new double[2][];
            int hero = number;
            double square = s, zoom = scale;
            ColorBlindMode.onGameScreen(() -> spot[0] = BoardPanel.castleSpot(yard, hero, square, zoom));
            ColorBlindMode.button(settings).doClick();
            ColorBlindMode.onGameScreen(() -> spot[1] = BoardPanel.castleSpot(yard, hero, square, zoom));
            ColorBlindMode.button(settings).doClick();
            assertArrayEquals(spot[0], spot[1], 1e-9, "s=" + s + " scale=" + scale + " hero " + number);
        }
    }

    private static String[] HEROES_WIZARD() {
        try {
            java.lang.reflect.Field heroes = BoardPanel.class.getDeclaredField("HEROES");
            heroes.setAccessible(true);
            return ((String[][]) heroes.get(null))[1];
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static BufferedImage draw(PlayerColor team, int hero, double diameter) {
        return draw(Theme.player(team), hero, diameter);
    }

    private static BufferedImage draw(Color outfit, double diameter) {
        return draw(outfit, 0, diameter);
    }

    private static BufferedImage draw(Color outfit, int hero, double diameter) {
        int side = (int) Math.ceil(diameter * 2.6);
        BufferedImage image = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        ColorBlindMode.onGameScreen(() -> BoardPanel.paintHero(g, hero, outfit, side / 2.0, side / 2.0, diameter, false));
        g.dispose();
        return image;
    }

    /** Bounds of the solid pixels (the faint ground shadow is left out). */
    private static Rectangle ink(BufferedImage image) {
        int left = image.getWidth(), top = image.getHeight(), right = -1, bottom = -1;
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            if ((image.getRGB(x, y) >>> 24) < 100) continue;
            left = Math.min(left, x); right = Math.max(right, x); top = Math.min(top, y); bottom = Math.max(bottom, y);
        }
        return new Rectangle(left, top, right - left + 1, bottom - top + 1);
    }

    private static boolean differs(BufferedImage a, BufferedImage b) {
        return !Arrays.equals(a.getRGB(0, 0, a.getWidth(), a.getHeight(), null, 0, a.getWidth()),
                b.getRGB(0, 0, b.getWidth(), b.getHeight(), null, 0, b.getWidth()));
    }
}
