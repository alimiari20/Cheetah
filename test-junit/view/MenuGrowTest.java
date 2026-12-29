package view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

/** The buttons of the main menu keep their height, and with it their text, at every size of the window. */
class MenuGrowTest {
    // MG-02
    @Test
    void onASmallScreenNoButtonCutsItsText() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        GameFrame[] frame = new GameFrame[1];
        try {
            for (int text : new int[]{100, 175}) for (boolean hebrew : new boolean[]{false, true}) {
                SwingUtilities.invokeAndWait(() -> {
                    Accessibility.reset();
                    Accessibility.set(Accessibility.Size.TEXT_SIZE, text);
                    Theme.install();
                    Messages.apply(hebrew);
                    frame[0] = new GameFrame();
                    frame[0].showMainMenu();
                    frame[0].setVisible(true);
                });
                for (int[] size : new int[][]{{1280, 640}, {1280, 672}, {1900, 1000}, {1229, 640}, {1024, 640}})
                    SwingUtilities.invokeAndWait(() -> {
                        frame[0].getRootPane().setSize(size[0], size[1]);
                        frame[0].getRootPane().validate();
                        List<MenuStyle.MenuButton> buttons = new ArrayList<>();
                        collect(SwingUtilities.getAncestorOfClass(PlayerMenuPage.MenuCard.class, shop(frame[0])), buttons);
                        assertEquals(4, buttons.size(), "the buttons of the menu");
                        for (MenuStyle.MenuButton button : buttons)
                            assertTrue(button.getHeight() >= button.leastHeight(), button.getText() + " at " + size[0] + "x"
                                    + size[1] + ", text " + text + ": " + button.getHeight() + " of " + button.leastHeight());
                    });
                SwingUtilities.invokeAndWait(frame[0]::dispose);
            }
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                if (frame[0] != null) frame[0].dispose();
                Accessibility.reset();
                Messages.apply(false);
            });
        }
    }

    private static ShopButton shop(GameFrame frame) {
        List<MenuStyle.MenuButton> buttons = new ArrayList<>();
        collect(frame.getRootPane(), buttons);
        return buttons.stream().filter(ShopButton.class::isInstance).map(ShopButton.class::cast).findFirst().orElseThrow();
    }

    // MG-01
    @Test
    void theButtonsAreNotSquashedWhenTheWindowIsMaximised() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        GameFrame[] frame = new GameFrame[1];
        try {
            SwingUtilities.invokeAndWait(() -> {
                Theme.install();
                Messages.apply(false);
                frame[0] = new GameFrame();
                frame[0].showMainMenu();
                frame[0].setSize(1390, 910);
                frame[0].setVisible(true);
                frame[0].validate();
            });
            SwingUtilities.invokeAndWait(() -> {
                frame[0].getRootPane().setSize(1900, 1000);           // whatever size the desktop allows the window
                frame[0].getRootPane().validate();
                List<MenuStyle.MenuButton> buttons = new ArrayList<>();
                collect(frame[0].getRootPane(), buttons);
                assertTrue(buttons.size() >= 4, "the buttons of the menu");
                for (MenuStyle.MenuButton button : buttons)
                    assertTrue(button.getHeight() >= button.getPreferredSize().height,
                            button.getText() + ": " + button.getHeight() + " of " + button.getPreferredSize().height);
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> { if (frame[0] != null) frame[0].dispose(); });
        }
    }

    private static void collect(Container part, List<MenuStyle.MenuButton> found) {
        for (Component child : part.getComponents()) {
            if (child instanceof MenuStyle.MenuButton button && button.isShowing()) found.add(button);
            if (child instanceof Container inside) collect(inside, found);
        }
    }
}
