package view;

import controller.GameController;
import model.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import security.AdminSession;

import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Raghad Tarabeh / Iteration 3: the buttons of the Game History screen (US13) and the DELETE button of the
 * question screen (US14), pressed on the real windows. All files are in a temporary user folder.
 */
class HistoryAndDeleteScreenTest {
    private static final String GAMES = HistoryRepository.HEADER + "\n"
            + "1,easy,14/12/2026; 10:00:00,Noa,Ari,,,00:12:30\n"
            + "2,hard,15/12/2026; 11:00:00,\"Dana, B\",Noa,Ari,Tal,01:02:03\n";
    @TempDir Path home;
    private String previousHome;
    private Path csv;
    private GameFrame frame;
    private GameController controller;

    @BeforeEach
    void useATemporaryUserFolder() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        Theme.preferences(); // Java keeps the folder of the first use, which must not be the temporary home
        previousHome = System.setProperty("user.home", home.toString());
        csv = home.resolve("games.csv");
    }

    @AfterEach
    void closeTheWindow() throws Exception {
        if (previousHome == null) return;
        try {
            if (frame != null) SwingUtilities.invokeAndWait(frame::dispose);
        } finally {
            System.setProperty("user.home", previousHome);
        }
    }

    // UT-RT-91
    @Test
    void theScreenShowsEveryGameAndItsRanking() throws Exception {
        Files.writeString(csv, GAMES);
        onScreen(() -> {
            controller.history();
            assertTrue(frame.isHistoryVisible());
            JTable table = (JTable) field(page("historyPage"), "table");
            assertEquals(2, table.getRowCount());
            assertEquals(List.of("15/12/2026; 11:00:00", "HARD", 4, "Dana, B", "01:02:03"), row(table, 0));
            assertEquals(List.of("14/12/2026; 10:00:00", "EASY", 2, "Noa", "00:12:30"), row(table, 1));
            JTextArea ranking = (JTextArea) field(page("historyPage"), "details");
            assertEquals(4, ranking.getText().lines().count());
            table.setRowSelectionInterval(1, 1);
            assertTrue(ranking.getText().contains("Noa"), ranking.getText());
            assertTrue(ranking.getText().contains("#2  Ari"), ranking.getText());
            assertEquals(2, ranking.getText().lines().count());
        });
    }

    // UT-RT-92
    @Test
    void anEmptyHistoryShowsAMessageInsteadOfAnError() throws Exception {
        onScreen(() -> {
            controller.history();
            assertEquals(0, ((JTable) field(page("historyPage"), "table")).getRowCount());
            assertEquals("No completed matches yet. Play a full game to create a history record.",
                    ((JTextArea) field(page("historyPage"), "details")).getText());
        });
        assertFalse(Files.exists(csv));
    }

    // UT-RT-93
    @Test
    void exportWritesTheSameGamesAndLeavesTheHistoryAsItWas() throws Exception {
        Files.writeString(csv, GAMES);
        Path copy = home.resolve("my games");
        List<String> messages = new ArrayList<>();
        onScreen(() -> {
            controller.history();
            answerDialogs(messages, chooser -> {
                chooser.setSelectedFile(copy.toFile());
                chooser.approveSelection();
            }, () -> button(page("historyPage"), "EXPORT CSV ↗").doClick(0));
        });
        Path exported = home.resolve("my games.csv");
        assertEquals(GAMES.lines().toList(), Files.readAllLines(exported), "the .csv ending is added");
        assertEquals(GAMES, Files.readString(csv));
        assertTrue(messages.get(0).startsWith("Saved to:"), messages.toString());
    }

    // UT-RT-94
    @Test
    void cancellingTheExportWritesNothing() throws Exception {
        Files.writeString(csv, GAMES);
        onScreen(() -> {
            controller.history();
            answerDialogs(new ArrayList<>(), JFileChooser::cancelSelection,
                    () -> button(page("historyPage"), "EXPORT CSV ↗").doClick(0));
        });
        try (var files = Files.list(home)) {
            assertEquals(List.of(csv), files.filter(f -> f.toString().endsWith(".csv")).toList());
        }
        assertEquals(GAMES, Files.readString(csv));
    }

    // UT-RT-95
    @Test
    void deleteWorksAtThirtyOneAndIsRefusedAtThirty() throws Exception {
        var repository = new QuestionRepository();
        var full = repository.list();
        var thirtyOne = new ArrayList<Question>();
        for (Difficulty level : Difficulty.values())
            full.stream().filter(q -> q.difficulty() == level).limit(level == Difficulty.EASY ? 11 : 10).forEach(thirtyOne::add);
        assertEquals(31, thirtyOne.size());
        assertTrue(repository.saveIfUnchanged(full, thirtyOne));
        String first = thirtyOne.get(0).id(), second = thirtyOne.get(1).id();

        List<String> messages = new ArrayList<>();
        onScreen(() -> {
            AdminSession session = (AdminSession) field(controller, "adminSession");
            assertTrue(session.signIn(true, () -> true));
            frame.setAdminMode(true);
            controller.questionAdmin();
            choose(first);
            answerDialogs(messages, null, () -> ((JButton) field(page("adminPage"), "delete")).doClick(0));
            choose(second);
            answerDialogs(messages, null, () -> ((JButton) field(page("adminPage"), "delete")).doClick(0));
        });
        var left = new QuestionRepository().list().stream().map(Question::id).toList();
        assertEquals(30, left.size());
        assertFalse(left.contains(first));
        assertTrue(left.contains(second));
        assertEquals("Cannot delete: the bank must contain at least 30 questions.", messages.get(messages.size() - 1));
    }

    private void choose(String id) throws ReflectiveOperationException {
        JList<?> list = (JList<?>) field(page("adminPage"), "list");
        for (int i = 0; i < list.getModel().getSize(); i++)
            if (((Question) list.getModel().getElementAt(i)).id().equals(id)) { list.setSelectedIndex(i); return; }
        fail("Question " + id + " is not in the list");
    }

    private interface Step { void run() throws Exception; }
    private interface ChooserAnswer { void answer(JFileChooser chooser); }

    private void onScreen(Step step) throws Exception {
        try {
            SwingUtilities.invokeAndWait(() -> {
                Theme.install();
                Messages.apply(false);
                frame = new GameFrame();
                controller = new GameController(frame, new GameEngine(new BoardRepository()),
                        new HistoryRepository(csv), new Random(1));
                frame.setVisible(true);
                try {
                    step.run();
                } catch (Exception failure) {
                    throw new AssertionError(failure);
                }
            });
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof Error error) throw error;
            throw failure;
        }
    }

    /** Runs the action and answers the windows it opens: the file window as given, all others with YES or OK. */
    private void answerDialogs(List<String> messages, ChooserAnswer answer, Step action) throws Exception {
        Timer timer = new Timer(30, event -> {
            for (Window window : Window.getWindows()) {
                if (!(window instanceof JDialog dialog) || !dialog.isShowing()) continue;
                JFileChooser chooser = find(dialog, JFileChooser.class);
                if (chooser != null) { answer.answer(chooser); return; }
                JTextArea text = find(dialog, JTextArea.class);
                if (text != null) messages.add(text.getText());
                for (String yes : List.of("YES", "Yes", "OK", "DELETE")) {
                    JButton button = button(dialog, yes);
                    if (button != null) { button.doClick(0); return; }
                }
                dialog.dispose();
                return;
            }
        });
        timer.start();
        try { action.run(); } finally { timer.stop(); }
    }

    private static JButton button(Container root, String text) {
        for (Component child : root.getComponents()) {
            if (child instanceof JButton button && text.equals(button.getText())) return button;
            if (child instanceof Container container) {
                JButton found = button(container, text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static <T> T find(Container root, Class<T> type) {
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) return type.cast(child);
            if (child instanceof Container container) {
                T found = find(container, type);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static List<Object> row(JTable table, int row) {
        List<Object> values = new ArrayList<>();
        for (int column = 0; column < table.getColumnCount(); column++) values.add(table.getValueAt(row, column));
        return values;
    }

    private Container page(String name) throws ReflectiveOperationException { return (Container) field(frame, name); }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
}
