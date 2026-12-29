package view;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.*;
import javax.swing.*;
import model.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The rules map: what it shows is what the game does, and it can be used with the mouse and with the buttons. */
class RulesMapTest {
    @AfterEach void reset() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Accessibility.reset();
            Messages.apply(false);
        });
    }

    private static final Board BOARD = new GameEngine(new BoardRepository())
            .start(Difficulty.EASY, List.of("1", "2", "3", "4"), 0, List.of(PlayerColor.values())).board();

    /** A place of the map, counted on red's path, as a place on the hero's own path. */
    private static int own(RulesMap.Actor hero, int at) {
        return at < 0 ? -1 : BOARD.path(hero.color()).indexOf(BOARD.path(PlayerColor.RED).get(at));
    }

    // RM-01: the scene of every side of the die is a legal move of the real game with the same captures
    @ParameterizedTest
    @EnumSource(D13Game.Face.class)
    void theGameAllowsWhatTheMapShows(D13Game.Face face) {
        var scene = RulesMap.jackaroo().stream().filter(topic -> topic.sign().equals(face.symbol())).findFirst().orElseThrow().scene();
        var before = new HashMap<String, Integer>();
        var after = new HashMap<String, Integer>();
        for (var hero : scene) {
            String id = hero.color().name().toLowerCase(Locale.ROOT) + "-" + hero.number();
            before.put(id, own(hero, hero.places().get(0)));
            after.put(id, own(hero, hero.places().get(hero.places().size() - 1)));
        }
        var humans = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
        for (var color : PlayerColor.values()) humans.put(color, AiLevel.HUMAN);
        var game = TeamMatchScreenTest.position(humans, PlayerColor.RED, face, before).game;
        assertTrue(game.legal().stream().anyMatch(action -> {
            var end = new HashMap<>(before);
            action.legs().forEach(leg -> end.put(leg.piece(), leg.to()));
            action.captures().forEach(id -> end.put(id, -1));
            return end.equals(after);
        }), before + " to " + after + " is none of " + game.legal());
    }

    // RM-02: the cheetah of the map runs no farther than the real one and catches only heroes without protection
    @Test void theCheetahOfTheMapKeepsItsRules() {
        for (var topic : RulesMap.cheetah()) for (var hero : topic.scene()) {
            if (hero.color() == null) continue;
            for (int i = 1; i < hero.places().size(); i++) {
                int from = hero.places().get(i - 1);
                if (from >= 0 && hero.places().get(i) < 0)
                    assertFalse(BOARD.isSafe(BOARD.path(PlayerColor.RED).get(from)), topic.title());
            }
        }
        for (var topic : RulesMap.cheetah()) for (var actor : topic.scene())
            if (actor.color() == null && !topic.title().equals("Push it back"))
                assertTrue(Math.abs(actor.places().get(0) - actor.places().get(actor.places().size() - 1)) <= 2, topic.title());
    }

    @Test void everyRuleIsWrittenInBothLanguages() {
        for (var topics : List.of(RulesMap.jackaroo(), RulesMap.cheetah())) for (var topic : topics) {
            assertFalse(topic.title().isBlank() || topic.text().isBlank());
            assertTrue(topic.hebrewTitle().matches("(?s).*[א-ת].*") && topic.hebrewText().matches("(?s).*[א-ת].*"), topic.title());
            assertEquals(1, topic.scene().stream().map(actor -> actor.places().size()).distinct().count(), topic.title());
        }
    }

    private static <T> List<T> all(Container root, Class<T> type) {
        var found = new ArrayList<T>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) found.add(type.cast(child));
            if (child instanceof Container inside) found.addAll(all(inside, type));
        }
        return found;
    }

    // RM-03: a press on a square and the buttons lead to the rules, in both modes and with Reduce motion
    @Test void mouseAndButtonsShowTheRules() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Accessibility.set(Accessibility.Option.REDUCE_MOTION, true);
            for (boolean cheetah : new boolean[]{false, true}) {
                var page = new RulesMapPage(cheetah);
                page.setSize(1200, 700);
                layOut(page);
                var map = page.map();
                var picture = map.getComponent(0);
                for (var kind : List.of(RulesMap.Kind.STAR, RulesMap.Kind.HOME, RulesMap.Kind.CASTLE)) {
                    Point at = find(map, kind);
                    for (int event : new int[]{MouseEvent.MOUSE_MOVED, MouseEvent.MOUSE_PRESSED})
                        picture.dispatchEvent(new MouseEvent(picture, event, 0, 0, at.x, at.y, 1, false, MouseEvent.BUTTON1));
                    assertEquals(kind, page.topic().kind());
                    paint(page);
                }
                int buttons = 0;
                for (var button : all(page, JButton.class)) if (button.isEnabled()) buttons++;
                assertTrue(buttons >= (cheetah ? RulesMap.cheetah() : RulesMap.jackaroo()).size() + 4, "a button for every rule");
                page.select(0);
                var first = page.topic();
                page.select(-1);
                assertNotEquals(first, page.topic());
                page.select((cheetah ? RulesMap.cheetah() : RulesMap.jackaroo()).size());
                assertEquals(first, page.topic(), "after the last rule comes the first");
                Messages.apply(true);
                paint(page);
                Messages.apply(false);
            }
        });
    }

    private static Point find(RulesMapPage.Map map, RulesMap.Kind kind) {
        for (int y = 0; y < map.getHeight(); y += 4) for (int x = 0; x < map.getWidth(); x += 4) {
            var at = new Point(x, y);
            if (map.kind(map.squareAt(at)) == kind) return at;
        }
        throw new AssertionError("no " + kind);
    }

    private static void layOut(Container root) {
        root.doLayout();
        for (Component child : root.getComponents()) if (child instanceof Container inside) layOut(inside);
    }

    private static void paint(JComponent page) {
        layOut(page);
        var g = new BufferedImage(page.getWidth(), page.getHeight(), BufferedImage.TYPE_INT_RGB).createGraphics();
        page.printAll(g);
        g.dispose();
    }

    // RM-04: it opens from the rules, moves while it is open and Back leads to the rules again
    @Test void itOpensInTheGameWindowAndCloses() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        GameFrame[] frame = new GameFrame[1];
        try {
            SwingUtilities.invokeAndWait(() -> {
                Theme.install();
                Messages.apply(false);
                frame[0] = new GameFrame();
                frame[0].showMainMenu();
                frame[0].setVisible(true);
            });
            SwingUtilities.invokeLater(frame[0]::showRules);
            press(frame[0], "RULES MAP");
            waitFor(() -> !all(frame[0].getLayeredPane(), RulesMapPage.class).isEmpty(), "the map");
            Thread.sleep(200);
            SwingUtilities.invokeAndWait(() -> GameDialog.top(frame[0]).goBack());
            waitFor(() -> all(frame[0].getLayeredPane(), RulesMapPage.class).isEmpty(), "the rules again");
            SwingUtilities.invokeAndWait(() -> GameDialog.top(frame[0]).goBack());
            waitFor(() -> GameDialog.top(frame[0]) == null, "the menu again");
        } finally {
            SwingUtilities.invokeAndWait(() -> { if (frame[0] != null) frame[0].dispose(); });
        }
    }

    private static void press(GameFrame frame, String text) throws Exception {
        JButton[] found = new JButton[1];
        waitFor(() -> {
            found[0] = all(frame.getLayeredPane(), JButton.class).stream().filter(button -> text.equals(button.getText()) && button.isShowing()).findFirst().orElse(null);
            return found[0] != null;
        }, text);
        SwingUtilities.invokeLater(found[0]::doClick);
    }

    private static void waitFor(java.util.function.BooleanSupplier happened, String what) throws Exception {
        long end = System.nanoTime() + 30_000_000_000L;
        boolean[] yes = {false};
        while (System.nanoTime() < end) {
            SwingUtilities.invokeAndWait(() -> yes[0] = happened.getAsBoolean());
            if (yes[0]) return;
            Thread.sleep(40);
        }
        fail("Waited in vain for " + what);
    }
}
