package view;

import model.BoardRepository;
import model.Difficulty;
import model.GameEngine;
import model.GameSession;
import model.PlayerColor;
import model.ThunderEffects;
import model.TutorialScript;

import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

public final class ThunderWindowTests {
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(ThunderWindowTests::verify);
        System.out.println("Thunder desktop tests passed: setup, resize, RTL, themes, route dialog, timers and tutorial isolation.");
    }

    private static void verify() {
        Theme.install();
        boolean dark = Theme.isDarkMode(), hebrew = Messages.isHebrew();
        var engine = new GameEngine(new BoardRepository());
        GameSession game = engine.startNewGame(Difficulty.THUNDER, List.of("One","Two"), 0,
                List.of(PlayerColor.RED, PlayerColor.GREEN), new Random(42));
        var frame = new GameFrame();
        try {
            Messages.apply(false);
            var config = new AtomicReference<SetupDialog.Config>();
            var setup = new SetupPage(() -> {}, config::set);
            setup.setPreviewProvider((difficulty, colors) -> engine.start(difficulty,
                    List.of("A","B","C","D").subList(0, colors.size()), 0, colors));
            button(setup, "THUNDER").doClick(0);
            check(button(setup, "THUNDER  ✓") != null, "Thunder option selected");
            buttonPrefix(setup, "PROCEED TO FIRST PLAYER ROLL").doClick(0);
            check(config.get().difficulty() == Difficulty.THUNDER && config.get().players().size() == 4, "Setup config");

            frame.setVisible(true);
            frame.showGame();
            frame.render(game, false);
            var board = field(frame, "boardPanel", BoardPanel.class);
            var timer = field(board, "thunderTimer", Timer.class);
            check(board.isThunder() && timer.isRunning(), "Live board animation timer");
            check(field(frame, "turnTimer", Timer.class).isRunning(), "Human turn timer active in Thunder");
            for (boolean mode : new boolean[]{false,true}) {
                Theme.applyAppearance(mode);
                for (boolean rtl : new boolean[]{false,true}) {
                    Messages.apply(rtl);
                    Messages.refresh(frame);
                    check(board.getComponentOrientation().isLeftToRight(), "Board geometry stays LTR");
                    check(Messages.get("Energy shield").equals(rtl ? "מגן אנרגיה" : "Energy shield"), "Thunder translation");
                    render(board, 280, 320);
                    render(board, 750, 570);
                }
            }
            Messages.apply(false);
            var longBranch = new GameEngine.RouteChoice("R3-C1", List.of("R2-C1","R1-C1","R1-C2","R1-C3"), false);
            var shortBranch = new GameEngine.RouteChoice("R3-C1", List.of("R2-C2","R1-C3"), true);
            var failure = new AtomicReference<Throwable>();
            SwingUtilities.invokeLater(() -> {
                JDialog dialog = visibleDialog(frame);
                try {
                    if (dialog == null) throw new AssertionError("Crossroads dialog opens");
                    render(board, 460, 460);
                    button(dialog, "Riskier shortcut (2 steps)").doClick(0);
                } catch (Throwable error) {
                    failure.set(error);
                    if (dialog != null) dialog.dispose();
                }
            });
            int selected = frame.chooseThunderRoute(List.of(List.of(longBranch), List.of(shortBranch)));
            check(failure.get() == null && selected == 1, "Human route selection");
            var previews = List.of(
                    new GameEngine.RoutePreview(List.of(longBranch), "R3-C1",
                            GameEngine.LandingEffect.SHIELD_BLOCKED, 0),
                    new GameEngine.RoutePreview(List.of(shortBranch), "R1-C3", GameEngine.LandingEffect.PORTAL, 0));
            for (boolean rtl : new boolean[]{false, true}) {
                Messages.apply(rtl);
                SwingUtilities.invokeLater(() -> {
                    JDialog dialog = visibleDialog(frame);
                    try {
                        check(dialog != null, "Preview dialog opens");
                        String blocked = rtl ? "מגן היריב חוסם את המהלך" : "Opponent shield blocks the move";
                        check(button(dialog, "<html>1. " + Messages.get("Safer route (4 steps)") + "<br>"
                                + (rtl ? "יעד: " : "Destination: ") + "R3-C1<br>" + blocked + "</html>") != null,
                                "Shield-blocked destination is shown");
                        String portal = rtl ? "שער מעבר: יעד המעבר אקראי" : "Portal: random teleport destination";
                        var shortcut = button(dialog, "<html>2. " + Messages.get("Riskier shortcut (2 steps)") + "<br>"
                                + (rtl ? "יעד: " : "Destination: ") + "R1-C3<br>" + portal + "</html>");
                        check(shortcut != null, "Portal destination and random jump are shown");
                        shortcut.doClick(0);
                    } catch (Throwable error) {
                        failure.set(error);
                        if (dialog != null) dialog.dispose();
                    }
                });
                selected = frame.chooseThunderRoute(previews.stream().map(GameEngine.RoutePreview::branches).toList(),
                        previews);
                if (failure.get() != null) throw new AssertionError("Localized preview", failure.get());
                check(selected == 1, "Preview preserves the selected route index");
            }
            Messages.apply(false);
            var before = List.copyOf(game.events());
            SwingUtilities.invokeLater(() -> {
                JDialog rules = visibleDialog(frame);
                if (rules == null) return;
                SwingUtilities.invokeLater(() -> {
                    try {
                        var demo = visibleDialog(rules);
                        if (demo == null) throw new AssertionError("Optional tutorial opens");
                        try {
                            check(field(demo, "script", TutorialScript.class).shots().get(0).board().difficulty()
                                    == Difficulty.THUNDER, "Thunder storyboard");
                        } finally { demo.dispose(); }
                    } catch (Throwable error) {
                        failure.set(error);
                    }
                });
                try { button(rules, "Watch Thunder Tutorial").doClick(0); }
                catch (Throwable error) { failure.set(error); }
                finally { rules.dispose(); }
            });
            frame.showRules();
            check(failure.get() == null && game.events().equals(before), "Tutorial does not mutate live game");
            board.playTeleport(game.current().pieces().get(0), new ThunderEffects.Teleport("R2-C7","R1-C15"), 1);
            render(board, 460, 460);
            frame.showMainMenu();
            check(!timer.isRunning() && field(board, "teleport", ThunderEffects.Teleport.class) == null,
                    "Hidden board stops and clears Thunder animations");
        } finally {
            frame.dispose();
            Messages.apply(hebrew);
            Theme.applyAppearance(dark);
        }
    }

    private static JDialog visibleDialog(Window owner) {
        return Arrays.stream(owner.getOwnedWindows()).filter(Window::isShowing)
                .filter(JDialog.class::isInstance).map(JDialog.class::cast).findFirst().orElse(null);
    }

    private static void render(BoardPanel board, int width, int height) {
        board.setSize(width,height);
        var image = new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try { board.paint(graphics); } finally { graphics.dispose(); }
        check(image.getRGB(width/2,height/2) != 0, "Board paints after resize");
    }

    private static JButton button(Container root, String text) {
        return findButton(root, text, false);
    }

    private static JButton buttonPrefix(Container root, String text) {
        return findButton(root, text, true);
    }

    private static JButton findButton(Container root, String text, boolean prefix) {
        for (Component component : root.getComponents()) {
            if (component instanceof JButton button && button.getText() != null
                    && (prefix ? button.getText().startsWith(text) : button.getText().equals(text))) return button;
            if (component instanceof Container child) {
                JButton result = findButton(child, text, prefix);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static <T> T field(Object owner, String name, Class<T> type) {
        try {
            var field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return type.cast(field.get(owner));
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
