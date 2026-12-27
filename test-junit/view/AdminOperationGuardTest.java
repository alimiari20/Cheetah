package view;

import controller.GameController;
import model.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class AdminOperationGuardTest {
    enum Operation { VIEW, ADD, EDIT, DELETE, ACCOUNT, REQUIREMENTS }

    @ParameterizedTest
    @EnumSource(Operation.class)
    void loggedOutUserIsDeniedAtEachControllerEntryPoint(Operation operation, @TempDir Path home) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        Theme.preferences(); // Java keeps the folder of the first use, which must not be the temporary home
        String previous = System.setProperty("user.home", home.toString());
        try {
            var bank = new QuestionRepository();
            var before = bank.list();
            byte[] workbook = Files.readAllBytes(bank.workbookPath());
            byte[] backup = Files.readAllBytes(bank.backupPath());
            var q = before.get(0);
            SwingUtilities.invokeAndWait(() -> {
                var frame = new GameFrame();
                var controller = new GameController(frame, new GameEngine(new BoardRepository()),
                        new HistoryRepository(), new Random(1));
                var error = new AtomicReference<String>();
                Timer dismiss = new Timer(15, event -> {
                    for (Window window : frame.getOwnedWindows()) {
                        if (window instanceof JDialog dialog && dialog.isShowing()) {
                            error.set(findMessage(dialog));
                            dialog.dispose();
                        }
                    }
                });
                try {
                    dismiss.start();
                    switch (operation) {
                        case ACCOUNT -> controller.editAdminAccount();
                        case VIEW -> controller.questionAdmin();
                        case REQUIREMENTS -> controller.requirementsMap();
                        case DELETE -> controller.deleteQuestion(q.id());
                        case ADD, EDIT -> controller.saveQuestion(new Question(
                                operation == Operation.ADD ? "new-test-id" : q.id(), q.difficulty(),
                                q.category(), "Test edit?", List.of("A", "B", "C", "D"), 0, "Explanation"));
                    }
                    assertEquals(Messages.get("Administrator authentication is required."), error.get());
                    assertFalse(frame.isQuestionAdminVisible());
                } finally {
                    dismiss.stop();
                    frame.dispose();
                }
            });
            assertArrayEquals(workbook, Files.readAllBytes(bank.workbookPath()));
            assertArrayEquals(backup, Files.readAllBytes(bank.backupPath()));
            assertEquals(before, bank.list());
        } finally {
            System.setProperty("user.home", previous);
        }
    }

    private static String findMessage(Container root) {
        for (var child : root.getComponents()) {
            if (child instanceof JTextArea area) return area.getText();
            if (child instanceof Container container) {
                String found = findMessage(container);
                if (found != null) return found;
            }
        }
        return null;
    }
}
