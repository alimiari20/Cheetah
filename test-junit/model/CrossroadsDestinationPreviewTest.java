package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static model.GameEngine.LandingEffect.*;
import static org.junit.jupiter.api.Assertions.*;

class CrossroadsDestinationPreviewTest {
    private static final String CROSSROAD = "R3-C1";
    private static final String SHORTCUT_TRAP = "R2-C2";
    private static final String REJOIN = "R1-C3";
    private final GameEngine engine = new GameEngine(new BoardRepository());

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void shortcutOnlyTriggersTrapWhenItLandsOnIt(int steps) {
        GameSession game = game(REJOIN, "-");
        Piece token = select(game, steps);
        var previews = engine.routePreviews(game, token.id());
        assertEquals(engine.routeOptions(game, token.id()),
                previews.stream().map(GameEngine.RoutePreview::branches).toList());
        var shortcut = previews.get(1);
        assertEquals(steps == 1 ? SHORTCUT_TRAP : REJOIN, shortcut.destination());
        assertEquals(steps == 1 ? TRAP : NORMAL, shortcut.effect());
        engine.move(game, token.id(), 1);
        assertEquals(shortcut.destination(), token.squareId(game.board()));
        assertNull(ThunderEffects.land(engine, game, token.id(), new NoDrawRandom()));
        assertEquals(steps == 1 ? -1 : 0, token.frozenTurn());
    }

    @Test
    void previewReportsCaptureAndShieldLandingTogether() {
        GameSession game = game(SHORTCUT_TRAP, "shield");
        Piece token = select(game, 1);
        Piece opponent = placeOpponent(game);
        var preview = engine.routePreviews(game, token.id()).get(1);
        assertEquals(SHIELD, preview.effect());
        assertEquals(1, preview.captures());
        assertEquals(Piece.State.TRACK, opponent.state());
        var move = engine.move(game, token.id(), 1);
        assertEquals(preview.captures(), move.captures().size());
        assertEquals(preview.destination(), token.squareId(game.board()));
        assertNull(ThunderEffects.land(engine, game, token.id(), new NoDrawRandom()));
        assertTrue(token.shielded());
        assertEquals(Piece.State.CASTLE, opponent.state());
    }

    @Test
    void shieldPreviewLeavesBothTokensAndEventsUntouchedUntilMove() {
        GameSession game = game(SHORTCUT_TRAP, "trap");
        Piece token = select(game, 1);
        Piece opponent = placeOpponent(game);
        opponent.shielded(true);
        var events = List.copyOf(game.events());
        var legal = List.copyOf(game.legalPieceIds());
        var previews = engine.routePreviews(game, token.id());
        assertEquals(previews, engine.routePreviews(game, token.id()));
        var preview = previews.get(1);
        assertEquals(SHIELD_BLOCKED, preview.effect());
        assertEquals(CROSSROAD, preview.destination());
        assertEquals(0, preview.captures());
        assertTrue(opponent.shielded());
        assertEquals(CROSSROAD, token.squareId(game.board()));
        assertEquals(SHORTCUT_TRAP, opponent.squareId(game.board()));
        assertNull(token.selectedRoute());
        assertEquals(events, game.events());
        assertEquals(legal, List.copyOf(game.legalPieceIds()));
        var move = engine.move(game, token.id(), 1);
        assertEquals(0, move.steps());
        assertNull(move.squareId());
        assertEquals(preview.destination(), token.squareId(game.board()));
        assertFalse(opponent.shielded());
    }

    @Test
    void portalPreviewStopsAtThePortalBeforeRandomResolution() {
        GameSession game = game(SHORTCUT_TRAP, "portal");
        Piece token = select(game, 1);
        var preview = engine.routePreviews(game, token.id()).get(1);
        assertEquals(PORTAL, preview.effect());
        assertEquals(SHORTCUT_TRAP, preview.destination());
        engine.move(game, token.id(), 1);
        assertEquals(preview.destination(), token.squareId(game.board()));
        var jump = ThunderEffects.land(engine, game, token.id(), new Random(3));
        assertEquals(preview.destination(), jump.source());
        assertNotEquals(jump.source(), jump.target());
        assertEquals(jump.target(), token.squareId(game.board()));
    }

    @Test
    void questionRewardUsesTheActualEffectPlans() {
        GameSession game = game(REJOIN, "-");
        Piece token = select(game, 1);
        var question = new Question("preview", Difficulty.EASY, "test", "Example?",
                List.of("A", "B", "C", "D"), 0, "Explanation");
        var chosen = new AtomicReference<GameEngine.RoutePreview>();
        engine.resolveQuestion(game, token.id(), question, true, new GameEngine.RouteSelector() {
            @Override public int choose(List<List<GameEngine.RouteChoice>> options) {
                fail("Expected preview-aware route selection");
                return 0;
            }

            @Override public int choose(List<List<GameEngine.RouteChoice>> options,
                                        Supplier<List<GameEngine.RoutePreview>> previews) {
                assertEquals(options, previews.get().stream().map(GameEngine.RoutePreview::branches).toList());
                chosen.set(previews.get().get(1));
                return 1;
            }
        });
        assertNotNull(chosen.get());
        assertEquals(chosen.get().destination(), token.squareId(game.board()));
    }

    private GameSession game(String square, String symbol) {
        var original = engine.startNewGame(Difficulty.THUNDER, List.of("Red", "Green"), 0,
                List.of(PlayerColor.RED, PlayerColor.GREEN), new Random(42));
        var board = original.board();
        var cells = new HashMap<String, Board.Cell>();
        for (var cell : board.cells()) {
            cells.put(cell.id(), cell.id().equals(square)
                    ? new Board.Cell(cell.row(), cell.column(), cell.type(), cell.color(),
                            symbol, cell.arrow(), cell.specialColor())
                    : cell);
        }
        return new GameSession(board.withCells(cells), original.players());
    }

    private Piece select(GameSession game, int steps) {
        Piece token = game.current().pieces().get(0);
        token.place(game.board(), token.route(game.board()).indexOf(CROSSROAD));
        game.dice(new DiceRoll(steps, 2, 1, steps, true));
        game.phase(GameSession.Phase.SELECT_PIECE);
        game.mutableLegalMoves().addAll(engine.calculateLegalMoves(game));
        return token;
    }

    private Piece placeOpponent(GameSession game) {
        Piece token = game.players().get(1).pieces().get(0);
        token.place(game.board(), token.route(game.board()).indexOf(SHORTCUT_TRAP));
        return token;
    }

    private static final class NoDrawRandom extends Random {
        @Override protected int next(int bits) {
            throw new AssertionError("Unexpected random draw");
        }
    }
}
