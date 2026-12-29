package view;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.*;
import org.junit.jupiter.api.*;

/** The way from the main menu into the 2 vs 2 mode: it moves, and with reduced motion nothing does. */
class SunsetEntryTest {
    private GameFrame frame;

    @BeforeEach void setUp() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            Messages.apply(false);
            FamilySettings.reduced = false;
            Accessibility.reset();
            frame = new GameFrame();
            frame.setSize(1280, 760);
            frame.showMainMenu();
            frame.setVisible(true);
        });
    }

    @AfterEach void tearDown() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            GameDialog open = GameDialog.top(frame);
            if (open != null) open.dispose();
            Accessibility.reset();
            frame.dispose();
        });
    }

    private static <T> List<T> all(Container root, Class<T> type) {
        List<T> found = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) found.add(type.cast(child));
            if (child instanceof Container inside) found.addAll(all(inside, type));
        }
        return found;
    }

    private interface Question { boolean ask(); }

    private static void await(String what, Question question) throws Exception {
        long end = System.nanoTime() + 15_000_000_000L;
        boolean[] yes = {false};
        while (System.nanoTime() < end) {
            SwingUtilities.invokeAndWait(() -> yes[0] = question.ask());
            if (yes[0]) return;
            Thread.sleep(40);
        }
        fail(what);
    }

    private SunsetEntry entry() {
        List<SunsetEntry> pages = all(frame.getLayeredPane(), SunsetEntry.class);
        return pages.isEmpty() ? null : pages.get(0);
    }

    private void open() throws Exception {
        SwingUtilities.invokeLater(() -> DeluxePage.enter(frame));
        await("the first page of the mode", () -> entry() != null);
    }

    @Test void eveningComesAndBackLeadsToTheMenu() throws Exception {
        open();
        await("evening", () -> entry().evening() == 1);
        await("the picture of the menu is gone", () -> all(frame.getLayeredPane(), Passage.class).isEmpty());
        SwingUtilities.invokeAndWait(() -> GameDialog.top(frame).goBack());
        await("the main menu", () -> GameDialog.top(frame) == null && !Theme.isDeluxe());
        await("nothing lies over the menu", () -> all(frame.getLayeredPane(), Passage.class).isEmpty());
    }

    @Test void withReducedMotionNothingMoves() throws Exception {
        SwingUtilities.invokeAndWait(() -> Accessibility.set(Accessibility.Option.REDUCE_MOTION, true));
        open();
        AtomicReference<Double> evening = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            evening.set(entry().evening());
            assertTrue(all(frame.getLayeredPane(), Passage.class).isEmpty(), "no fading picture");
        });
        assertEquals(1, evening.get(), "the last picture at once");
        SwingUtilities.invokeAndWait(() -> GameDialog.top(frame).goBack());
        SwingUtilities.invokeAndWait(() -> {});
        await("the main menu at once", () -> GameDialog.top(frame) == null);
    }

    @Test void theOldScreenNeverTakesClicks() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Passage.hold(frame);
            List<Passage> pictures = all(frame.getLayeredPane(), Passage.class);
            assertEquals(1, pictures.size());
            assertFalse(pictures.get(0).contains(10, 10));
        });
        await("it goes away by itself when no screen follows", () -> all(frame.getLayeredPane(), Passage.class).isEmpty());
    }
}
