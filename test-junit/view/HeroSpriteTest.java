package view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Raghad Tarabeh / Iteration 3: the pixel heroes stay clear on small squares.
 * Every art pixel is drawn as whole screen pixels, small squares use the small art,
 * and both eyes of every hero are the same size.
 */
class HeroSpriteTest {
    private static final String LETTERS = ".OEXHDSTsKkMGBWNnLPR";
    private java.util.prefs.Preferences settings;

    /** These tests are about the heroes: use the original colours without symbols, whatever ran before. */
    @BeforeEach
    void originalColours() {
        settings = java.util.prefs.Preferences.userRoot().node("/com/cheetahludo/test/" + java.util.UUID.randomUUID());
        Accessibility.load(settings);
    }

    @AfterEach
    void removeTemporarySettings() throws Exception {
        settings.removeNode();
    }

    @Test
    void smallArtRowsHaveOneWidthAndOnlyKnownLetters() {
        assertEquals(4, BoardPanel.COMPACT_HEROES.length);
        for (String[] art : BoardPanel.COMPACT_HEROES) {
            for (String row : art) {
                assertEquals(art[0].length(), row.length());
                for (char c : row.toCharArray()) assertTrue(LETTERS.indexOf(c) >= 0, "Unknown letter " + c);
            }
        }
    }

    @Test
    void everySmallHeroHasTwoOnePixelEyesAtTheSameDistanceFromItsCentre() {
        for (int who = 0; who < 4; who++) {
            List<int[]> eyes = new ArrayList<>();
            String[] art = BoardPanel.COMPACT_HEROES[who];
            for (int row = 0; row < art.length; row++)
                for (int col = 0; col < art[row].length(); col++)
                    if (art[row].charAt(col) == 'E') eyes.add(new int[]{row, col});
            assertEquals(2, eyes.size(), "hero " + who);
            assertEquals(eyes.get(0)[0], eyes.get(1)[0], "eyes on one row, hero " + who);
            int centre = BoardPanel.COMPACT_CENTRE[who];
            assertEquals(centre - eyes.get(0)[1], eyes.get(1)[1] - centre, "symmetric eyes, hero " + who);
        }
    }

    @Test
    void smallSquaresUseTheSmallArtAndNormalSquaresTheBigArt() {
        assertTrue(BoardPanel.heroScale(18.4 * 1.3 / 38).compact());   // shared square, 19 x 19 board
        assertTrue(BoardPanel.heroScale(23 * 1.3 / 38).compact());     // shared square, 15 x 15 board
        assertFalse(BoardPanel.heroScale(27.6 * 1.3 / 38).compact());  // normal square, 19 x 19 board
        assertFalse(BoardPanel.heroScale(34.5 * 1.3 / 38).compact());  // normal square, 15 x 15 board
        assertEquals(new BoardPanel.HeroScale(false, 3), BoardPanel.heroScale(88 * 1.3 / 38)); // capture animation
    }

    @Test
    void aHeroIsNeverDrawnMoreThanTwentyPercentTallerThanWanted() {
        for (double unit = 0.5; unit <= 6; unit += 0.01) {
            var size = BoardPanel.heroScale(unit);
            assertTrue(size.pixel() >= 1);
            double drawn = size.pixel() * (size.compact() ? 24 : 40), wanted = 40 * unit;
            assertTrue(drawn <= wanted * 1.2 + 1e-9, "unit " + unit);
        }
    }

    @Test
    void bothEyesAreDrawnTheSameSizeWhereverTheHeroStands() {
        // A white outfit and skin-free background: count the two dark eye blocks inside the face row.
        for (double diameter : new double[]{18.4, 20.6, 23, 27.6, 30.8, 34.5}) {
            for (double shift : new double[]{0, .25, .5, .75}) {
                int[] sizes = eyeSizes(diameter, 40 + shift);
                assertEquals(2, sizes.length, "d=" + diameter + " shift=" + shift);
                assertEquals(sizes[0], sizes[1], "d=" + diameter + " shift=" + shift);
            }
        }
    }

    @Test
    void twoHeroesOnOneSquareStandSideBySideInTheMiddleWithoutOverlappingClickAreas() {
        for (double s : new double[]{36, 45, 52.8}) {
            for (double scale : new double[]{1, 1.25, 1.5}) {
                double[] left = BoardPanel.sharedSpot(0, 2, s, scale), right = BoardPanel.sharedSpot(1, 2, s, scale);
                assertEquals(-left[0], right[0], 1e-9);
                assertEquals(left[1], right[1], 1e-9);
                assertTrue(Math.abs(left[1]) < .05 * s, "vertically in the middle");
                assertTrue(left[3] + right[3] <= right[0] - left[0] + 1e-9, "click areas apart");
                assertTrue(BoardPanel.heroScale(left[2] * 1.3 / 38 * scale).compact(), "small art, no overlap");
            }
        }
    }

    @Test
    void theDoubleBlockWallLeavesMostOfTheSquareFree() {
        for (double s : new double[]{36, 45, 52.8, 70}) assertTrue(BoardPanel.blockWallWidth(s) <= .1 * s);
    }

    @Test
    void aDiameterChosenForAWholePixelSizeGetsExactlyThatSize() {
        for (double scale : new double[]{1, 1.25, 1.5, 2}) {
            for (int pixel = 1; pixel <= 5; pixel++) {
                var size = BoardPanel.heroScale(BoardPanel.diameterForPixel(pixel, scale) * 1.3 / 38 * scale);
                assertEquals(new BoardPanel.HeroScale(false, pixel), size, "scale " + scale + " pixel " + pixel);
            }
        }
    }

    @Test
    void castleHeroesFitInsideTheWhiteCastleWithoutTouchingEachOther() {
        for (double s : new double[]{36, 38.6, 45, 49.2, 52.8, 60}) {
            for (double scale : new double[]{1, 1.25, 1.5}) {
                double[] yard = {0, 0, 6 * s, 6 * s};
                double margin = .25 * s * scale, size = 6 * s * scale;   // the coloured frame around the white castle
                java.awt.Rectangle[] ink = new java.awt.Rectangle[4];
                for (int number = 0; number < 4; number++) {
                    double[] spot = BoardPanel.castleSpot(yard, number, s, scale);
                    assertFalse(BoardPanel.heroScale(spot[2] * 1.3 / 38 * scale).compact());
                    BufferedImage image = new BufferedImage((int) Math.ceil(size), (int) Math.ceil(size), BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g = image.createGraphics();
                    g.scale(scale, scale);
                    BoardPanel.paintHero(g, number, Color.RED, spot[0], spot[1], spot[2], false);
                    g.dispose();
                    ink[number] = inkBounds(image);
                    String where = "s=" + s + " scale=" + scale + " hero " + number;
                    assertTrue(ink[number].x >= margin - 1, where + " crosses the left edge");
                    assertTrue(ink[number].getMaxX() <= size - margin + 1, where + " crosses the right edge");
                    assertTrue(ink[number].y >= margin - 1, where + " crosses the top edge");
                    assertTrue(ink[number].getMaxY() <= size - margin + 1, where + " crosses the bottom edge");
                }
                for (int a = 0; a < 4; a++) for (int b = a + 1; b < 4; b++)
                    assertFalse(ink[a].intersects(ink[b]), "s=" + s + " scale=" + scale + " heroes " + a + " and " + b);
            }
        }
    }

    private static java.awt.Rectangle inkBounds(BufferedImage image) {
        int left = image.getWidth(), top = image.getHeight(), right = -1, bottom = -1;
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            if ((image.getRGB(x, y) >>> 24) < 100) continue;      // the faint ground shadow may touch
            left = Math.min(left, x); right = Math.max(right, x); top = Math.min(top, y); bottom = Math.max(bottom, y);
        }
        return new java.awt.Rectangle(left, top, right - left + 1, bottom - top + 1);
    }

    /** Widths of the dark runs between skin pixels on the first face row that has dark pixels inside the skin. */
    private static int[] eyeSizes(double diameter, double cx) {
        var image = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        BoardPanel.paintHero(g, 0, Color.WHITE, cx, 50, diameter, false);
        g.dispose();
        int skin = new Color(246, 200, 156).getRGB(), ink = new Color(14, 18, 40).getRGB();
        for (int y = 0; y < 100; y++) {
            List<Integer> runs = new ArrayList<>();
            int run = 0;
            boolean afterSkin = false;
            for (int x = 0; x < 100; x++) {
                int p = image.getRGB(x, y);
                if (p == ink && afterSkin) run++;
                else {
                    if (p == skin) { if (run > 0) runs.add(run); afterSkin = true; }
                    else afterSkin = false;
                    run = 0;
                }
            }
            if (runs.size() == 2) return runs.stream().mapToInt(Integer::intValue).toArray();
        }
        return new int[0];
    }
}
