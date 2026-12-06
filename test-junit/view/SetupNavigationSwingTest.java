package view;

import model.AiLevel;
import model.Difficulty;
import model.PlayerColor;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class SetupNavigationSwingTest {
    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    @Timeout(30)
    void repeatedSetupPreservesNamesControlLevelsAndDistinctColors(boolean hebrew, boolean dark) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        SwingUtilities.invokeAndWait(() -> {
            boolean originalLanguage = Messages.isHebrew();
            boolean originalTheme = Theme.isDarkMode();
            var frame = new JFrame("Setup fixture");
            try {
                Messages.apply(hebrew);
                Theme.applyAppearance(dark);
                var starts = new ArrayList<SetupDialog.Config>();
                var returns = new AtomicInteger();
                var page = new SetupPage(returns::incrementAndGet, starts::add);
                frame.setContentPane(page);
                frame.setSize(1090, 760);
                Messages.refresh(frame);
                frame.setVisible(true);
                assertEquals(!hebrew, page.getComponentOrientation().isLeftToRight());
                var names = components(page, JTextField.class);
                var controls = components(page, JComboBox.class);
                var labels = List.of("נועה, A!", "مرحبا", "English 🎲", "עדי / م");
                for (int i = 0; i < labels.size(); i++) {
                    names.get(i).setText(labels.get(i));
                    controls.get(i).setSelectedItem(AiLevel.values()[i]);
                }
                var colorButtons = components(page, JButton.class).stream()
                        .filter(b -> b.getClass().getSimpleName().equals("ColorDotButton")).toList();
                colorButtons.get(1).doClick(0);
                colorButtons.get(7).doClick(0);
                colorButtons.get(7).doClick(0);

                JButton proceed = button(page, "PROCEED TO FIRST PLAYER ROLL   →");
                for (int count : List.of(2, 3, 4, 2)) {
                    if (names.get(count - 1).isEnabled() && (count == 4 || !names.get(count).isEnabled())) {
                        // An active count already represents this path.
                    } else {
                        button(page, count + " PLAYERS").doClick(0);
                    }
                    for (Difficulty difficulty : Difficulty.questionLevels()) {
                        var difficultyButton = components(page, JButton.class).stream()
                                .filter(b -> List.of(Messages.get(difficulty.name()),
                                        Messages.get(difficulty.name() + "  ✓")).contains(b.getText()))
                                .findFirst().orElseThrow();
                        difficultyButton.doClick(0);
                        proceed.doClick(0);
                        var config = starts.get(starts.size() - 1);
                        assertEquals(difficulty, config.difficulty());
                        assertEquals(labels.subList(0, count), config.players());
                        assertEquals(List.of(AiLevel.values()).subList(0, count), config.controls());
                        assertEquals(count, config.colors().stream().distinct().count());
                        assertNotEquals(PlayerColor.values()[0], config.colors().get(0));
                    }
                }
                assertEquals(12, starts.size());
                for (String invalid : List.of("", "   ", "n".repeat(25), labels.get(1))) {
                    names.get(0).setText(invalid);
                    Timer close = new Timer(10, e -> {
                        for (var window : frame.getOwnedWindows()) {
                            if (window instanceof JDialog dialog && dialog.isShowing()) dialog.dispose();
                        }
                    });
                    close.start();
                    try {
                        proceed.doClick(0);
                    } finally {
                        close.stop();
                    }
                    assertEquals(12, starts.size());
                }
                button(page, "← BACK TO MENU").doClick(0);
                assertEquals(1, returns.get());
            } finally {
                frame.dispose();
                Messages.apply(originalLanguage);
                Theme.applyAppearance(originalTheme);
            }
        });
    }

    private static JButton button(Container root, String source) {
        return components(root, JButton.class).stream()
                .filter(button -> Messages.get(source).equals(button.getText())).findFirst().orElseThrow();
    }

    private static <T extends Component> List<T> components(Container root, Class<T> type) {
        var found = new ArrayList<T>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) found.add(type.cast(child));
            if (child instanceof Container container) found.addAll(components(container, type));
        }
        return found;
    }
}
