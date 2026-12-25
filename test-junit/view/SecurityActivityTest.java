package view;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Component;
import java.awt.ComponentOrientation;
import java.awt.Container;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import security.AdminAudit.Event;
import security.AdminAudit.Method;
import security.AdminAudit.Snapshot;
import security.AdminAudit.Type;

/** The list and the chart of the administrator sign-ins. */
class SecurityActivityTest {
    private static final Instant NOW = Instant.now();

    @Test
    void theBarsCountTheAttemptsOfEveryDay() throws Exception {
        onScreen(page -> {
            var chart = chart(page);
            page.setSnapshot(new Snapshot(List.of(), false));
            assertEquals(0, count(chart, Theme.Tone.SUCCESS) + count(chart, Theme.Tone.DANGER), "no attempts, no bars");
            page.setSnapshot(new Snapshot(List.of(login(0, true), login(0, true), login(0, true), login(0, false),
                    login(30, false), new Event(NOW, Type.SIGN_IN, Method.BOTH, false)), false));
            int good = count(chart, Theme.Tone.SUCCESS), bad = count(chart, Theme.Tone.DANGER);
            assertTrue(bad > 0);
            assertEquals(3, (double) good / bad, .4, "three times as many: a bar three times as high");
            int today = leftmost(chart, Theme.Tone.SUCCESS);
            assertTrue(today > chart.getWidth() / 2, "today is at the right");
            chart.setComponentOrientation(ComponentOrientation.RIGHT_TO_LEFT);
            assertTrue(leftmost(chart, Theme.Tone.SUCCESS) < chart.getWidth() / 2, "and at the left in Hebrew");
        });
    }

    @Test
    void theListIsFilteredByResultAndByDate() throws Exception {
        onScreen(page -> {
            page.setSnapshot(new Snapshot(List.of(login(9, false), login(5, true), login(0, false)), false));
            var table = all(page, JTable.class).get(0);
            var dates = all(page, JTextField.class);
            var result = all(page, JComboBox.class).get(0);
            assertEquals(3, table.getRowCount());
            result.setSelectedIndex(1);
            assertEquals(1, table.getRowCount(), "only the successful one");
            result.setSelectedIndex(2);
            assertEquals(2, table.getRowCount(), "only the failed ones");
            result.setSelectedIndex(0);
            dates.get(0).setText(LocalDate.now().minusDays(6).toString());
            press(page, "Apply dates");
            assertEquals(2, table.getRowCount());
            dates.get(1).setText(LocalDate.now().minusDays(3).toString());
            press(page, "Apply dates");
            assertEquals(1, table.getRowCount());
            press(page, "Clear filters");
            assertEquals(3, table.getRowCount());
        });
    }

    @Test
    void impossibleDatesAreExplainedAndKeepTheList() throws Exception {
        onScreen(page -> {
            page.setSnapshot(new Snapshot(List.of(login(0, true)), false));
            var table = all(page, JTable.class).get(0);
            var dates = all(page, JTextField.class);
            for (String[] attempt : new String[][] {{"yesterday", "", "Enter dates in YYYY-MM-DD format."},
                    {"2026-05-02", "2026-05-01", "The start date must be on or before the end date."}}) {
                dates.get(0).setText(attempt[0]);
                dates.get(1).setText(attempt[1]);
                press(page, "Apply dates");
                assertTrue(all(page, JLabel.class).stream().anyMatch(label -> attempt[2].equals(label.getText())), attempt[2]);
                assertEquals(1, table.getRowCount());
            }
        });
    }

    @Test
    void everyKindOfEventHasItsOwnWords() throws Exception {
        onScreen(page -> {
            var events = new ArrayList<Event>();
            for (Type type : Type.values()) events.add(new Event(NOW, type, Method.PASSWORD, false));
            page.setSnapshot(new Snapshot(events, true));
            var table = all(page, JTable.class).get(0);
            var kinds = new HashSet<Object>();
            for (int row = 0; row < table.getRowCount(); row++) {
                kinds.add(table.getValueAt(row, 1));
                for (int column = 0; column < table.getColumnCount(); column++)
                    assertFalse(table.getValueAt(row, column).toString().isBlank());
            }
            assertEquals(Type.values().length, kinds.size());
            assertTrue(all(page, JLabel.class).stream()
                    .anyMatch(label -> "Some security records could not be saved or read.".equals(label.getText())));
        });
    }

    private static Event login(int daysAgo, boolean success) {
        return new Event(NOW.minus(Duration.ofDays(daysAgo)), Type.LOGIN_CHECK, Method.PASSWORD, success);
    }

    private interface Check { void on(SecurityDashboardPage page) throws Exception; }

    private static void onScreen(Check check) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            boolean hebrew = Messages.isHebrew();
            try {
                Messages.apply(false);
                check.on(new SecurityDashboardPage(() -> {}));
            } catch (Exception failure) {
                throw new AssertionError(failure);
            } finally {
                Messages.apply(hebrew);
            }
        });
    }

    private static Component chart(Container page) {
        var chart = all(page, Component.class).stream()
                .filter(part -> part.getClass().getSimpleName().contains("Chart")).findFirst().orElseThrow();
        chart.setSize(700, 160);
        return chart;
    }

    private static int count(Component chart, Theme.Tone tone) {
        var image = paint(chart);
        int found = 0;
        for (int x = 0; x < image.getWidth(); x++) for (int y = 0; y < image.getHeight(); y++)
            if (image.getRGB(x, y) == tone.color().getRGB()) found++;
        return found;
    }

    private static int leftmost(Component chart, Theme.Tone tone) {
        var image = paint(chart);
        for (int x = 0; x < image.getWidth(); x++) for (int y = 0; y < image.getHeight(); y++)
            if (image.getRGB(x, y) == tone.color().getRGB()) return x;
        throw new AssertionError("no such bar");
    }

    private static BufferedImage paint(Component chart) {
        var image = new BufferedImage(chart.getWidth(), chart.getHeight(), BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        chart.paint(graphics);
        graphics.dispose();
        return image;
    }

    private static void press(Container page, String text) {
        all(page, AbstractButton.class).stream().filter(b -> text.equals(b.getText())).findFirst().orElseThrow().doClick(0);
    }

    private static <T> List<T> all(Container root, Class<T> type) { return ScreenPlayer.all(root, type); }
}
