package view;

import static model.PlayerColor.*;
import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The short film of a capture: Knight, Wizard, Archer and Lancer attack, and the caught hero flies to its castle. */
class CaptureDrawingTest {
    private static final int TILE = 40;
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void theAttackMovesFromItsFirstToItsLastMoment(int hero) {
        var film = film(hero, CaptureScenario.Direction.East);
        Set<Integer> pictures = new HashSet<>();
        for (int moment = 0; moment <= 20; moment++) pictures.add(picture(film, moment / 20.0));
        assertEquals(21, pictures.size(), "no two moments look alike");
    }

    @Test
    void everyHeroHasItsOwnAttack() {
        Set<Integer> strikes = new HashSet<>();
        for (int hero = 0; hero < 4; hero++) strikes.add(picture(film(hero, CaptureScenario.Direction.East), .5));
        assertEquals(4, strikes.size());
    }

    @ParameterizedTest
    @EnumSource(CaptureScenario.Direction.class)
    void theAttackerEndsOnTheSquareAndTheDefenderInItsCastle(CaptureScenario.Direction direction) {
        var scene = scene(0, direction);
        var film = new CaptureAnimation(scene.capture(engine), scene.session().board());
        var square = Board.Position.parse(scene.attacker().squareId(scene.session().board()));
        assertEquals(new CaptureAnimation.Point(square.column() - .5, square.row() - .5), film.attackerAt(1));
        assertEquals(Piece.State.CASTLE, scene.defender().state());
        double[] yard = BoardPanel.castleArea(scene.session().board(), scene.defender().color(), 0, 0, 1);
        double[] slot = BoardPanel.yardSpot(yard, scene.defender().number());
        assertEquals(slot[0], film.defenderAt(0, 1).x(), 1e-8);
        assertEquals(slot[1], film.defenderAt(0, 1).y(), 1e-8);
    }

    private CaptureScenario scene(int hero, CaptureScenario.Direction direction) {
        return CaptureScenario.create(engine, Difficulty.EASY, RED, hero, GREEN, 0, direction);
    }

    private CaptureAnimation film(int hero, CaptureScenario.Direction direction) {
        var scene = scene(hero, direction);
        return new CaptureAnimation(scene.capture(engine), scene.session().board());
    }

    private static int picture(CaptureAnimation film, double moment) {
        var image = new BufferedImage(15 * TILE, 15 * TILE, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        film.paint(graphics, 0, 0, TILE, moment);
        graphics.dispose();
        return Arrays.hashCode(((DataBufferInt) image.getRaster().getDataBuffer()).getData());
    }
}
