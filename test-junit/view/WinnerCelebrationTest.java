package view;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import javax.swing.*;
import model.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

/** The celebration at the end of a regular match: the winner's heroes jump in a short rain of confetti. */
class WinnerCelebrationTest {
    private static final int WIDTH = 500, HEIGHT = WinnerCelebration.HEIGHT;
    private final boolean reduced = FamilySettings.reduced;
    @TempDir Path home;

    @BeforeEach
    void usualSettings() throws Exception {
        ScreenPlayer.get(() -> { Accessibility.reset(); FamilySettings.reduced = false; return null; });
    }

    @AfterEach
    void settingsBack() throws Exception {
        ScreenPlayer.get(() -> { Accessibility.reset(); FamilySettings.reduced = reduced; return null; });
    }

    // WC-01
    @Test
    void theHeroesWearTheColourOfTheWinnerOnly() throws Exception {
        ScreenPlayer.get(() -> {
            for (PlayerColor winner : PlayerColor.values()) {
                int[] picture = paint(winner, WinnerCelebration.DURATION);
                for (PlayerColor team : PlayerColor.values()) {
                    long found = count(picture, Theme.player(team));
                    if (team == winner) assertTrue(found > 100, winner + " heroes, found " + found);
                    else assertEquals(0, found, team + " in the celebration of " + winner);
                }
            }
            return null;
        });
    }

    // WC-02
    @Test
    void theColourFollowsTheColourBlindProfile() throws Exception {
        ScreenPlayer.get(() -> {
            Color usual = Theme.player(PlayerColor.RED);
            Accessibility.setProfile(Accessibility.Profile.DEUTERANOPIA);
            int[] picture = paint(PlayerColor.RED, WinnerCelebration.DURATION);
            assertTrue(count(picture, Accessibility.Profile.DEUTERANOPIA.color(PlayerColor.RED)) > 100);
            assertEquals(0, count(picture, usual));
            return null;
        });
    }

    // WC-03
    @Test
    void theHeroesJumpOneAfterTheOtherAndAllLandBeforeTheEnd() {
        assertEquals(1, WinnerCelebration.hop(0, 280), .01);
        assertEquals(0, WinnerCelebration.hop(3, 280), "the last hero still waits");
        assertTrue(WinnerCelebration.hop(3, 700) > .9);
        for (int hero = 0; hero < 4; hero++) {
            for (long age = 0; age < WinnerCelebration.DURATION; age += 10) {
                double height = WinnerCelebration.hop(hero, age);
                assertTrue(height >= 0 && height <= 1, "hero " + hero + " at " + age);
            }
            assertEquals(0, WinnerCelebration.hop(hero, WinnerCelebration.DURATION - 1));
        }
    }

    // WC-04
    @Test
    void itMovesAtFirstAndIsStillAfterItsTime() throws Exception {
        ScreenPlayer.get(() -> {
            int[] end = paint(PlayerColor.BLUE, WinnerCelebration.DURATION);
            assertFalse(Arrays.equals(end, paint(PlayerColor.BLUE, 1500)));
            assertFalse(Arrays.equals(paint(PlayerColor.BLUE, 1500), paint(PlayerColor.BLUE, 1700)));
            assertArrayEquals(end, paint(PlayerColor.BLUE, WinnerCelebration.DURATION + 5000));
            return null;
        });
    }

    // WC-05
    @Test
    void withReducedMotionTheHeroesStandStillWithoutConfetti() throws Exception {
        ScreenPlayer.get(() -> {
            int[] end = paint(PlayerColor.GREEN, WinnerCelebration.DURATION);
            Accessibility.set(Accessibility.Option.REDUCE_MOTION, true);
            assertArrayEquals(end, paint(PlayerColor.GREEN, 1500), "the accessibility panel");
            Accessibility.set(Accessibility.Option.REDUCE_MOTION, false);
            FamilySettings.reduced = true;
            assertArrayEquals(end, paint(PlayerColor.GREEN, 1500), "the family settings");
            return null;
        });
    }

    // WC-06
    @Test
    void aLowWindowGetsASmallerCelebrationOrNone() {
        assertEquals(HEIGHT, WinnerCelebration.heightIn(400));
        assertEquals(80, WinnerCelebration.heightIn(80));
        assertEquals(0, WinnerCelebration.heightIn(WinnerCelebration.SMALLEST - 1));
        assertEquals(0, WinnerCelebration.heightIn(-50));
    }

    // WC-07
    @Test
    @Timeout(60)
    void theFinalRankingsCelebrateAndTheButtonsWorkAtOnce() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        try (var player = new ScreenPlayer(home)) {
            FamilySettings.reduced = false;
            var match = RegularFixtures.finished(List.of("Maya", "Noa")).session();
            ScreenPlayer.begin(() -> player.frame.showMatchEnd(match, "Game saved in your local match history."));
            player.awaitText("GAME COMPLETED");
            var party = player.shown(WinnerCelebration.class);
            assertEquals(1, party.size());
            assertTrue(ScreenPlayer.get(party.get(0)::moving));
            assertTrue(player.offers("↺  PLAY AGAIN"));
            player.press("⌂  MAIN MENU");
            player.await("the dialog to close", () -> GameDialog.top(player.frame) == null);
            assertFalse(ScreenPlayer.get(party.get(0)::moving), "nothing keeps running behind the game");
        }
    }

    // WC-08
    @Test
    @Timeout(60)
    void theAnimationStopsByItself() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        try (var player = new ScreenPlayer(home)) {
            FamilySettings.reduced = false;
            var match = RegularFixtures.finished(List.of("Maya", "Noa")).session();
            ScreenPlayer.begin(() -> player.frame.showMatchEnd(match, "Game saved in your local match history."));
            player.awaitText("GAME COMPLETED");
            var party = player.shown(WinnerCelebration.class).get(0);
            player.await("the end of the celebration", () -> !party.moving());
            assertTrue(player.offers("↺  PLAY AGAIN"), "the ranking stays open");
        }
    }

    // WC-09
    @Test
    @Timeout(60)
    void theWholeRankingIsShownWithEveryTextSize() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless());
        try (var player = new ScreenPlayer(home)) {
            var match = RegularFixtures.finished(List.of("Maya", "Noa")).session();
            for (int size : Accessibility.Size.TEXT_SIZE.steps) {
                ScreenPlayer.get(() -> { Accessibility.set(Accessibility.Size.TEXT_SIZE, size); return null; });
                ScreenPlayer.begin(() -> player.frame.showMatchEnd(match, "Game saved in your local match history."));
                player.awaitText("GAME COMPLETED");
                var lines = player.shown(JLabel.class).stream().filter(line -> line.getText().startsWith("#")).toList();
                assertEquals(2, lines.size());
                for (JLabel line : lines)
                    assertTrue(line.getHeight() >= line.getPreferredSize().height,
                            size + "%: " + line.getText() + " needs " + line.getPreferredSize().height + ", has " + line.getHeight());
                player.press("⌂  MAIN MENU");
                player.await("the dialog to close", () -> GameDialog.top(player.frame) == null);
            }
        }
    }

    private static int[] paint(PlayerColor winner, long age) {
        var party = new WinnerCelebration(winner, HEIGHT);
        party.setSize(WIDTH, HEIGHT);
        var image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        party.paintAt(g, age);
        g.dispose();
        return image.getRGB(0, 0, WIDTH, HEIGHT, null, 0, WIDTH);
    }

    private static long count(int[] picture, Color wanted) {
        return Arrays.stream(picture).filter(pixel -> pixel == wanted.getRGB()).count();
    }
}
