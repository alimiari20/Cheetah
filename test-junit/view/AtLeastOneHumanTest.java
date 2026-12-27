package view;

import model.AiLevel;
import model.Difficulty;
import model.PlayerColor;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** Every match needs at least one human player. Computer players only fill the other seats. */
class AtLeastOneHumanTest {
    private static final List<PlayerColor> TWO = List.of(PlayerColor.RED, PlayerColor.BLUE);

    @Test
    void aSetupWithOnlyComputerPlayersIsRejected() {
        var rejected = assertThrows(IllegalArgumentException.class, () -> new SetupDialog.Config(Difficulty.EASY,
                List.of("A", "B"), TWO, List.of(AiLevel.EASY, AiLevel.HARD)));
        assertEquals("Choose Player for at least one seat.", rejected.getMessage());
        assertThrows(IllegalArgumentException.class, () -> new SetupDialog.Config(Difficulty.HARD,
                List.of("A", "B", "C", "D"), List.of(PlayerColor.values()),
                List.of(AiLevel.MEDIUM, AiLevel.MEDIUM, AiLevel.HARD, AiLevel.EASY)));
    }

    @Test
    void oneHumanWithComputerPlayersAndAllHumansAreStillAllowed() {
        for (AiLevel level : List.of(AiLevel.EASY, AiLevel.MEDIUM, AiLevel.HARD)) {
            assertDoesNotThrow(() -> new SetupDialog.Config(Difficulty.MEDIUM, List.of("A", "B", "C", "D"),
                    List.of(PlayerColor.values()), List.of(level, level, AiLevel.HUMAN, level)));
        }
        var humans = new SetupDialog.Config(Difficulty.EASY, List.of("A", "B"), TWO);
        assertEquals(List.of(AiLevel.HUMAN, AiLevel.HUMAN), humans.controls());
    }

    @Test
    void theSetupScreenExplainsTheRuleAndDoesNotStartTheMatch() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        for (boolean hebrew : List.of(false, true)) {
            var started = new ArrayList<SetupDialog.Config>();
            var shown = new ArrayList<String>();
            SwingUtilities.invokeAndWait(() -> {
                Messages.apply(hebrew);
                var frame = new JFrame();
                var page = new SetupPage(() -> {}, started::add);
                frame.add(page);
                frame.pack();
                frame.setVisible(true);
                try {
                    var controls = (List<JComboBox<AiLevel>>) field(page, "controls");
                    controls.forEach(box -> box.setSelectedItem(AiLevel.MEDIUM));
                    var timer = new Timer(15, event -> {
                        for (Window window : Window.getWindows()) {
                            if (window instanceof JDialog dialog && dialog.isShowing()) {
                                shown.add(text(dialog));
                                dialog.setVisible(false);
                            }
                        }
                    });
                    timer.start();
                    try {
                        invoke(page, "submit");
                    } finally {
                        timer.stop();
                    }
                    assertTrue(started.isEmpty(), "an all-computer match must not start");
                    assertEquals(List.of(Messages.get("Choose Player for at least one seat.")), shown);
                    if (hebrew) assertNotEquals("Choose Player for at least one seat.", shown.get(0));

                    controls.get(2).setSelectedItem(AiLevel.HUMAN);
                    invoke(page, "submit");
                    assertEquals(1, started.size(), "one human is enough to start");
                    assertEquals(AiLevel.HUMAN, started.get(0).controls().get(2));
                } catch (ReflectiveOperationException ex) {
                    throw new AssertionError(ex);
                } finally {
                    frame.dispose();
                    Messages.apply(false);
                }
            });
        }
    }

    private static String text(Container root) {
        var out = new StringBuilder();
        for (Component c : root.getComponents()) {
            if (c instanceof JTextArea area) out.append(area.getText());
            if (c instanceof Container inner) out.append(text(inner));
        }
        return out.toString();
    }

    private static Object field(Object target, String name) throws ReflectiveOperationException {
        var f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }

    private static void invoke(Object target, String name) throws ReflectiveOperationException {
        var m = target.getClass().getDeclaredMethod(name);
        m.setAccessible(true);
        m.invoke(target);
    }
}
