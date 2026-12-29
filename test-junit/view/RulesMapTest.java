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

    // RM-08: the block of the map is a block of the real game, for two colors of one team, and not for its own team
    @Test void theBlockOfTheMapStopsTheOtherTeam() {
        var humans = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
        for (var color : PlayerColor.values()) humans.put(color, AiLevel.HUMAN);
        var topic = RulesMap.jackaroo().stream().filter(each -> each.mark() == RulesMap.Mark.BLOCK).findFirst().orElseThrow();
        var before = new HashMap<String, Integer>();
        for (var hero : topic.scene()) if (hero.color() != PlayerColor.RED)
            before.put(hero.color().name().toLowerCase(Locale.ROOT) + "-" + hero.number(), own(hero, hero.places().get(0)));
        before.put("red-0", 10);
        for (var face : List.of(D13Game.Face.TWO, D13Game.Face.THREE, D13Game.Face.K, D13Game.Face.J, D13Game.Face.FIVE))
            assertTrue(TeamMatchScreenTest.position(humans, PlayerColor.RED, face, before).game.legal().stream()
                    .noneMatch(action -> action.legs().stream().anyMatch(leg -> leg.from() >= 0)), "red is stopped with " + face);
        before.remove("red-0");
        before.put("red-1", 11);
        before.put("yellow-0", BOARD.path(PlayerColor.YELLOW).indexOf(BOARD.path(PlayerColor.RED).get(11)));
        before.put("red-0", 10);
        before.replaceAll((id, at) -> id.startsWith("green") || id.startsWith("blue") ? -1 : at);
        assertTrue(TeamMatchScreenTest.position(humans, PlayerColor.RED, D13Game.Face.THREE, before).game.legal().stream()
                .anyMatch(action -> action.involves("red-0")), "red passes its own team");
        assertTrue(TeamMatchScreenTest.position(humans, PlayerColor.RED, D13Game.Face.K, before).game.legal().stream()
                .noneMatch(action -> action.legs().stream().anyMatch(leg -> leg.piece().equals("red-0") && leg.from() >= 0)), "but not with a King");
    }

    // RM-09: past HOME or into a block there is no shorter move, and the teammate's heroes play when your own are HOME
    @Test void aMoveIsWholeAndTheTeammateIsHelped() {
        var humans = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
        for (var color : PlayerColor.values()) humans.put(color, AiLevel.HUMAN);
        assertTrue(TeamMatchScreenTest.position(humans, PlayerColor.RED, D13Game.Face.FIVE, Map.of("red-0", 54)).game.legal().isEmpty());
        assertTrue(TeamMatchScreenTest.position(humans, PlayerColor.RED, D13Game.Face.FIVE, Map.of("red-0", 54, "red-1", 2)).game.legal().stream()
                .allMatch(action -> action.involves("red-1")));
        var home = Map.of("red-0", 56, "red-1", 56, "red-2", 56, "red-3", 56, "yellow-0", 4);
        assertTrue(TeamMatchScreenTest.position(humans, PlayerColor.RED, D13Game.Face.TWO, home).game.legal().stream()
                .anyMatch(action -> action.involves("yellow-0")));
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
            assertFalse(topic.usual().isBlank(), "what regular Ludo does: " + topic.title());
            assertTrue(topic.hebrewUsual().matches("(?s).*[א-ת].*"), topic.title());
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

    // RM-03: every stop of the map and every kind of square on the small board leads to its rule, in both modes
    @Test void stopsAndSquaresShowTheRules() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Accessibility.set(Accessibility.Option.REDUCE_MOTION, true);
            for (boolean cheetah : new boolean[]{false, true}) {
                var page = new RulesMapPage(cheetah);
                page.setSize(1200, 620);
                layOut(page);
                var topics = cheetah ? RulesMap.cheetah() : RulesMap.jackaroo();
                var stops = page.trail().stops();
                assertEquals(topics.size(), stops.size(), "a stop for every rule");
                for (int i = 0; i < topics.size(); i++) {
                    stops.get(i).doClick(0);
                    assertEquals(topics.get(i).title(), page.topic().title());
                    assertEquals(topics.get(i).heading(), stops.get(i).getAccessibleContext().getAccessibleName());
                    paint(page);
                }
                var board = page.scene().getComponent(0);
                for (var kind : List.of(RulesMap.Kind.STAR, RulesMap.Kind.HOME, RulesMap.Kind.CASTLE)) {
                    Point at = find(page.scene(), kind);
                    board.dispatchEvent(new MouseEvent(board, MouseEvent.MOUSE_PRESSED, 0, 0, at.x, at.y, 1, false, MouseEvent.BUTTON1));
                    assertEquals(kind, page.topic().kind());
                }
                page.select(0);
                var first = page.topic();
                page.select(-1);
                assertNotEquals(first, page.topic());
                page.select(topics.size());
                assertEquals(first, page.topic(), "after the last rule comes the first");
                stops.get(2).getModel().setRollover(true);
                Messages.apply(true);
                paint(page);
                Messages.apply(false);
            }
        });
    }

    // RM-05: no stop lies on another one or outside the paper, on a small and on a large screen
    @Test void theStopsDoNotCoverEachOther() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (int text : new int[]{100, 175}) for (boolean cheetah : new boolean[]{false, true}) for (int[] size : new int[][]{{700, 430}, {830, 460}, {1400, 800}}) {
                Accessibility.set(Accessibility.Size.TEXT_SIZE, text);
                var trail = new RulesTrail(cheetah ? RulesMap.cheetah() : RulesMap.jackaroo(), cheetah, index -> { });
                trail.setSize(size[0], size[1]);
                trail.doLayout();
                double unit = Math.min(size[0] / 760.0, size[1] / 480.0);
                for (var one : trail.stops()) {
                    var plate = plate(one, unit);
                    assertTrue(new java.awt.Rectangle(size[0], size[1]).contains(one.getBounds()), one.topic().title() + " is on the paper");
                    for (var other : trail.stops())
                        assertTrue(one == other || !one.getBounds().intersects(plate(other, unit)), one.topic().title() + " covers " + other.topic().title());
                }
            }
        });
    }

    private static java.awt.Rectangle plate(RulesTrail.Stop stop, double unit) {
        int half = (int) (18 * unit), down = (int) (stop.topic().sign().isEmpty() ? 34 * unit : 28 * unit);
        return new java.awt.Rectangle(stop.getX() + stop.getWidth() / 2 - half, stop.getY() + down - half, 2 * half, 2 * half);
    }

    // RM-06: the question mark unrolls the small map, READ MORE opens the large one, and it is gone afterwards
    @Test void theQuestionMarkShowsTheSmallMap() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a Swing window");
        JFrame[] window = new JFrame[1];
        int[] opened = {0};
        try {
            SwingUtilities.invokeAndWait(() -> {
                window[0] = new JFrame();
                window[0].setLayout(new java.awt.FlowLayout());
                for (boolean cheetah : new boolean[]{false, true}) window[0].add(new RulesHint(cheetah, () -> opened[0]++));
                window[0].setSize(900, 640);
                window[0].setVisible(true);
            });
            for (var hint : all(window[0].getContentPane(), RulesHint.class)) for (boolean hebrew : new boolean[]{false, true}) {
                SwingUtilities.invokeAndWait(() -> {
                    Messages.apply(hebrew);
                    int before = opened[0];
                    hint.dispatchEvent(new MouseEvent(hint, MouseEvent.MOUSE_ENTERED, 0, 0, 5, 5, 0, false));
                    assertTrue(hint.isNoteShown());
                    hint.showNote();
                    paint(window[0].getRootPane());
                    assertEquals(Messages.get("READ MORE"), hint.more().getText());
                    hint.more().doClick(0);
                    assertFalse(hint.isNoteShown());
                    assertEquals(before + 1, opened[0]);
                    hint.doClick(0);
                    assertEquals(before + 2, opened[0], "a press on the question mark opens it too");
                    assertEquals(0, window[0].getLayeredPane().getComponentsInLayer(JLayeredPane.POPUP_LAYER).length);
                });
            }
        } finally {
            SwingUtilities.invokeAndWait(() -> { if (window[0] != null) window[0].dispose(); });
        }
    }

    // RM-07: against the cheetah the question mark comes with ON
    @Test void theQuestionMarkComesWithTheCheetah() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var choice = new CheetahCard.Choice(() -> { });
            assertFalse(choice.hint.isVisible());
            choice.toggle.doClick(0);
            assertTrue(choice.hint.isVisible());
            choice.toggle.doClick(0);
            assertFalse(choice.hint.isVisible());
        });
    }

    private static Point find(RulesScene map, RulesMap.Kind kind) {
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
            press(frame[0], "OPEN MAP");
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
