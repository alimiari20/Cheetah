package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import model.HistoryRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The counters above the history: they count the matches on the list and follow the reduced motion setting. */
class HistoryCountersTest {
    private boolean wasReduced;

    @BeforeEach
    void standStill() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires Swing");
        wasReduced = FamilySettings.reduced;
        FamilySettings.reduced = true;
    }

    @AfterEach
    void restore() { FamilySettings.reduced = wasReduced; }

    @Test
    void theyCountTheSavedMatchesByDifficulty() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var counters = new HistoryCounters();
            counters.show(List.of(match("EASY"), match("Easy"), match("MEDIUM"), match("THUNDER")), 3, true);
            assertEquals(List.of("7", "2", "1", "0"), numbers(counters), "all, easy, medium, hard");
        });
    }

    @Test
    void ludo13AloneShowsOnlyTheTotalBecauseItHasNoDifficulty() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var counters = new HistoryCounters();
            counters.show(List.of(), 3, false);
            assertEquals(List.of("3"), numbers(counters));
        });
    }

    @Test
    void thePageCountsTheMatchesItWasGiven() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var page = new HistoryPage(() -> {}, () -> {}, entry -> {});
            assertEquals(List.of(), numbers(page).stream().filter(n -> !n.equals("0")).toList());
            page.setEntries(List.of(match("HARD"), match("EASY")), Set.of());
            assertEquals(List.of("2", "1", "0", "1"), numbers(page));
            page.setEntries(List.of(), Set.of());
            assertEquals(List.of("0", "0", "0", "0"), numbers(page));
        });
    }

    @Test
    void withReducedMotionThePicturesDoNotMove() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            assertTrue(samePicture(0, 2.3), "nothing fills or hops");
            FamilySettings.reduced = false;
            assertFalse(samePicture(0, 2.3), "the rings fill");
        });
    }

    private static boolean samePicture(double first, double second) {
        var counters = new HistoryCounters();
        counters.show(List.of(match("EASY"), match("HARD")), 0, true);
        counters.setSize(900, 90);
        layout(counters);
        int[] before = picture(counters, first), after = picture(counters, second);
        return java.util.Arrays.equals(before, after);
    }

    private static int[] picture(HistoryCounters counters, double seconds) {
        counters.advance(seconds);
        layout(counters);
        var image = new BufferedImage(900, 90, BufferedImage.TYPE_INT_RGB);
        counters.paint(image.getGraphics());
        return image.getRGB(0, 0, 900, 90, null, 0, 900);
    }

    private static void layout(Container root) {
        root.doLayout();
        for (Component child : root.getComponents()) if (child instanceof Container container) layout(container);
    }

    private static HistoryRepository.Entry match(String difficulty) {
        return new HistoryRepository.Entry("03/01/2026; 10:00:00", difficulty, 2, "Maya", "Maya > Noa", 60);
    }

    private static List<String> numbers(Component root) {
        List<String> found = new ArrayList<>();
        if (!root.isVisible()) return found;
        if (root instanceof JLabel label && label.getText().matches("\\d+")) found.add(label.getText());
        if (root instanceof Container container) for (Component child : container.getComponents()) found.addAll(numbers(child));
        return found;
    }
}
