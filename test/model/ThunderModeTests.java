package model;

import java.nio.file.Files;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.EnumSet;

public final class ThunderModeTests {
    private static final BoardRepository BOARDS = new BoardRepository();
    private static final GameEngine ENGINE = new GameEngine(BOARDS);
    private static final String CROSSROAD = "R3-C1";
    private static final String TRAP = "R2-C2";
    private static final String SHIELD = "R1-C6";
    private static final String PORTAL = "R2-C7";

    public static void main(String[] args) throws Exception {
        geometry();
        directions();
        crossroads();
        portals();
        traps();
        shields();
        inheritedEffects();
        playWithDifferentControls();
        finishWithEveryPlayerCount();
        persistence();
        tutorial();
        System.out.println("Thunder model tests passed: geometry, crossroads, portals, traps, shields, Hard effects, AI, history, replay and tutorial.");
    }

    private static void geometry() {
        Board thunder = game(2).board();
        Board hard = BOARDS.createGameBoard(Difficulty.HARD, new Random(42));
        check(thunder.size() == 23, "Board size");
        for (var cell : hard.cells()) {
            var other = thunder.cell(cell.row()+2, cell.column()+2);
            check(other.type().equals(cell.type()) && other.color().equals(cell.color())
                    && other.symbol().equals(cell.symbol()) && other.arrow().equals(cell.arrow())
                    && other.specialColor().equals(cell.specialColor()), "Exact Hard cell: " + cell.id());
        }
        for (PlayerColor color : PlayerColor.values()) {
            var route = thunder.path(color);
            check(route.size() == 356 && new HashSet<>(route).size() == route.size(), "Balanced route");
            check(route.get(0).equals(shift(hard.start(color))), "Original start");
            for (int i = 0; i < 4; i++) check(thunder.castleSlot(color, i).equals(shift(hard.castleSlot(color, i))), "Castle");
            check(thunder.home(color).equals(hard.home(color).stream().map(ThunderModeTests::shift).toList()), "Home");
            check(route.stream().filter(id -> edge(thunder.cell(id)) >= 2).toList()
                    .equals(hard.path(color).stream().map(ThunderModeTests::shift).toList()), "Original path is intact");
            for (int i = 1; i < route.size(); i++) {
                var a = thunder.cell(route.get(i-1));
                var b = thunder.cell(route.get(i));
                int distance = Math.abs(a.row()-b.row()) + Math.abs(a.column()-b.column());
                check(distance <= (i <= 169 ? 1 : 2), "Connected route " + color + " at " + i);
            }
            check(route.stream().filter(id -> edge(thunder.cell(id)) == 0).count() == 88, "Outer route access");
            check(route.stream().filter(id -> edge(thunder.cell(id)) == 1).count() == 80, "Inner route access");
        }
        var counts = thunder.symbolCounts();
        for (var expected : Map.of("question",27,"surprise",5,"portal",5,"trap",4,"shield",4,"crossroad",4).entrySet()) {
            check(counts.get(expected.getKey()).intValue() == expected.getValue(), "Count: " + expected.getKey());
        }
        for (int ring = 0; ring < 2; ring++) {
            int perimeter = ring;
            for (String color : List.of("green", "yellow", "red")) {
                check(thunder.cells().stream().filter(c -> edge(c) == perimeter && c.symbol().equals("question")
                        && c.specialColor().equals(color)).count() == 3, "Question distribution");
            }
            check(thunder.cells().stream().filter(c -> edge(c) == perimeter && c.symbol().equals("surprise")).count() == 1,
                    "Surprise distribution");
        }
    }

    private static int edge(Board.Cell c) {
        return Math.min(Math.min(c.row()-1, c.column()-1), Math.min(23-c.row(), 23-c.column()));
    }

    private static String shift(String id) {
        var p = Board.Position.parse(id);
        return "R" + (p.row()+2) + "-C" + (p.column()+2);
    }

    private record DirectedEdge(Board.Position from, Board.Position to) {}

    private static void directions() {
        var game = game(4);
        var board = game.board();
        var expected = new HashMap<DirectedEdge, EnumSet<PlayerColor>>();
        var branches = new HashMap<DirectedEdge, Boolean>();
        for (PlayerColor color : PlayerColor.values()) {
            var path = board.path(color);
            for (int i = 1; i < path.size(); i++) {
                String from = path.get(i - 1), to = path.get(i);
                if (Math.min(edge(board.cell(from)), edge(board.cell(to))) < 2) {
                    addDirection(expected, color, from, to);
                }
            }
            var player = game.findPlayer(color);
            game.currentPlayer(game.players().indexOf(player));
            var piece = player.pieces().get(0);
            for (var cell : board.cells()) {
                if (!cell.symbol().equals("crossroad")) continue;
                place(game, piece, cell.id());
                roll(game, 5);
                var options = ENGINE.routeOptions(game, piece.id());
                check(options.size() == 2, "Two playable branches for " + color + " at " + cell.id());
                for (var option : options) for (var branch : option) {
                    String from = branch.crossroad();
                    for (String to : branch.squares()) {
                        branches.put(addDirection(expected, color, from, to), branch.risky());
                        from = to;
                    }
                }
            }
        }
        var arrows = ThunderDirections.arrows(board);
        check(arrows.equals(ThunderDirections.arrows(BOARDS.load(Difficulty.THUNDER))),
                "Setup preview uses the same directions as live Thunder");
        for (var arrow : arrows) {
            var key = new DirectedEdge(arrow.from(), arrow.to());
            var colors = expected.remove(key);
            check(colors != null, "Arrow is a legal forward edge: " + key);
            check(arrow.color() == (colors.size() == 1 ? colors.iterator().next() : null), "Arrow color");
            check(arrow.branch() == branches.containsKey(key)
                    && arrow.shortcut() == Boolean.TRUE.equals(branches.get(key)), "Branch direction style");
        }
        check(expected.isEmpty(), "All Thunder detour and branch edges represented");
        for (PlayerColor color : PlayerColor.values()) {
            check(arrows.stream().filter(a -> a.transition() && a.color() == color).count() == 4,
                    "Entry, both ring transfers and reconnection for " + color);
        }
        for (var difficulty : Difficulty.questionLevels()) {
            check(ThunderDirections.arrows(BOARDS.load(difficulty)).isEmpty(), "Thunder-only overlay");
        }
    }

    private static DirectedEdge addDirection(Map<DirectedEdge, EnumSet<PlayerColor>> edges,
                                              PlayerColor color, String from, String to) {
        var edge = new DirectedEdge(Board.Position.parse(from), Board.Position.parse(to));
        edges.computeIfAbsent(edge, ignored -> EnumSet.noneOf(PlayerColor.class)).add(color);
        return edge;
    }

    private static void crossroads() {
        for (PlayerColor color : PlayerColor.values()) {
            var game = game(4);
            var piece = game.findPlayer(color).pieces().get(0);
            game.currentPlayer(game.players().indexOf(game.findPlayer(color)));
            for (var square : game.board().cells()) {
                if (!square.symbol().equals("crossroad")) continue;
                piece.returnCastle();
                place(game, piece, square.id());
                roll(game, 5);
                var options = ENGINE.routeOptions(game, piece.id());
                check(options.size() == 2, "Both routes for " + color + " at " + square.id());
                var shorter = options.get(1).get(0);
                var longer = options.get(0).get(0);
                check(shorter.risky() && shorter.squares().size() == 2 && longer.squares().size() == 4,
                        "Route lengths and risk");
                check(shorter.squares().get(1).equals(longer.squares().get(3)), "Reconnect");
                int origin = piece.pathIndex();
                var result = ENGINE.move(game, piece.id(), 1);
                check(result.steps() == 5 && piece.pathIndex() == origin + 5, "Remaining steps preserved");
                ENGINE.moveBackward(game, piece, 4);
                check(piece.squareId(game.board()).equals(shorter.squares().get(0)), "Backward follows the shortcut");
            }
        }
        var game = game(2);
        var piece = game.current().pieces().get(0);
        place(game, piece, CROSSROAD);
        var foes = game.players().get(1).pieces();
        place(game, foes.get(0), TRAP);
        place(game, foes.get(1), TRAP);
        roll(game, 3);
        var options = ENGINE.routeOptions(game, piece.id());
        check(options.size() == 1 && !options.get(0).get(0).risky(), "Blocked shortcut excluded");
        place(game, foes.get(2), "R2-C1");
        place(game, foes.get(3), "R2-C1");
        roll(game, 3);
        check(!game.legalPieceIds().contains(piece.id()), "Both routes blocked");
        place(game, piece, game.board().home(piece.color()).get(4));
        roll(game, 2);
        check(!game.legalPieceIds().contains(piece.id()), "Exact HOME entry");
        roll(game, 1);
        check(ENGINE.move(game, piece.id()).finished(), "Exact finishing roll");
    }

    private static void portals() {
        var game = game(3);
        var piece = game.current().pieces().get(0);
        var portals = piece.route(game.board()).stream().filter(id -> game.board().cell(id).symbol().equals("portal")).toList();
        place(game, piece, portals.get(0));
        var first = ThunderEffects.land(ENGINE, game, piece.id(), choose(0));
        check(first.target().equals(portals.get(1)) && piece.squareId(game.board()).equals(first.target()),
                "Forward teleport reaches one destination");
        var later = ThunderEffects.land(ENGINE, game, piece.id(), choose(0));
        check(later.target().equals(portals.get(0)), "Later independent landing teleports backward");
        for (int i = 1; i < portals.size(); i++) {
            var foe = game.players().get(i < 3 ? 1 : 2).pieces();
            int at = (i-1)%2*2;
            place(game, foe.get(at), portals.get(i));
            place(game, foe.get(at+1), portals.get(i));
        }
        check(ThunderEffects.land(ENGINE, game, piece.id(), choose(0)) == null
                && piece.squareId(game.board()).equals(portals.get(0)), "All destinations blocked");
        var victim = game.players().get(1).pieces().get(0);
        game.players().get(1).pieces().get(1).returnCastle();
        victim.shielded(true);
        check(ThunderEffects.land(ENGINE, game, piece.id(), choose(0)) == null && !victim.shielded(),
                "Portal can trigger a shield");
        check(ThunderEffects.land(ENGINE, game, piece.id(), choose(0)).target().equals(portals.get(1))
                && victim.state() == Piece.State.CASTLE, "Unprotected portal capture");
        place(game, piece, game.board().home(piece.color()).get(0));
        check(ThunderEffects.land(ENGINE, game, piece.id(), choose(0)) == null, "HOME cannot activate teleport");

        var board = game.board();
        var cells = new HashMap<String, Board.Cell>();
        for (var cell : board.cells()) {
            String symbol = cell.symbol().equals("portal") && !cell.id().equals(PORTAL) ? "-" : cell.symbol();
            if (board.home(piece.color()).contains(cell.id())) symbol = "portal";
            cells.put(cell.id(), new Board.Cell(cell.row(), cell.column(), cell.type(),
                    cell.color(), symbol, cell.arrow(), cell.specialColor()));
        }
        var testGame = new GameSession(board.withCells(cells),
                List.of(new Player("Red", PlayerColor.RED), new Player("Green", PlayerColor.GREEN)));
        var actor = testGame.current().pieces().get(0);
        place(testGame, actor, PORTAL);
        check(ThunderEffects.land(ENGINE, testGame, actor.id(), choose(0)) == null
                && actor.squareId(board).equals(PORTAL), "Invalid HOME portal destinations excluded");
    }

    private static void traps() {
        var game = game(2);
        var piece = game.current().pieces().get(0);
        var other = game.current().pieces().get(1);
        place(game, piece, TRAP);
        place(game, other, "R2-C5");
        ThunderEffects.land(ENGINE, game, piece.id(), choose(0));
        check(piece.frozenTurn() == -1 && other.frozenTurn() == 0, "Only landing piece is marked");
        roll(game, 1);
        check(game.legalPieceIds().contains(piece.id()), "Landing turn still allows movement");
        ENGINE.timeOut(game);
        ENGINE.timeOut(game);
        roll(game, 1);
        check(!game.legalPieceIds().contains(piece.id()) && game.legalPieceIds().contains(other.id()), "Freeze activates");
        game.pendingExtraRolls(1);
        ENGINE.completeMove(game);
        roll(game, 1);
        check(!game.legalPieceIds().contains(piece.id()), "Freeze survives extra roll");
        other.returnCastle();
        roll(game, 1);
        check(game.legalPieceIds().isEmpty(), "No legal move with remaining pieces in castle");
        ENGINE.pass(game);
        check(piece.frozenTurn() == 0, "Freeze expires at turn end");
        piece.frozenTurn(-1);
        piece.returnCastle();
        check(piece.frozenTurn() == 0, "Castle clears freeze");
        piece.frozenTurn(-1);
        ENGINE.finishPieceDirectly(game, piece);
        check(piece.frozenTurn() == 0, "Finish clears freeze");
    }

    private static void shields() {
        var game = game(2);
        var attacker = game.current().pieces().get(0);
        var foes = game.players().get(1).pieces();
        var target = foes.get(0);
        place(game, target, SHIELD);
        ThunderEffects.land(ENGINE, game, target.id(), choose(0));
        ThunderEffects.land(ENGINE, game, target.id(), choose(0));
        check(target.shielded(), "Shield acquired");
        place(game, attacker, "R1-C5");
        roll(game, 1);
        check(ENGINE.move(game, attacker.id()).steps() == 0 && attacker.squareId(game.board()).equals("R1-C5")
                && target.squareId(game.board()).equals(SHIELD) && !target.shielded(), "Attacker remains in place");
        roll(game, 1);
        ENGINE.move(game, attacker.id());
        check(target.state() == Piece.State.CASTLE, "Second capture proves no stacking");
        place(game, target, SHIELD);
        target.shielded(true);
        place(game, attacker, "R1-C7");
        check(ENGINE.moveBackward(game, attacker, 1).steps() == 0 && !target.shielded(),
                "Forced backward capture consumes shield");
        target.shielded(true);
        place(game, foes.get(1), SHIELD);
        ENGINE.moveBackward(game, attacker, 1);
        check(target.shielded(), "Double Block protects shield");
        String protectedSquare = game.board().start(PlayerColor.GREEN);
        place(game, target, protectedSquare);
        var redPath = attacker.route(game.board());
        attacker.place(game.board(), redPath.indexOf(protectedSquare)-1);
        ENGINE.shiftPiece(game, attacker, 1);
        check(target.shielded() && target.state() == Piece.State.TRACK, "Safe square protects shield");
        target.returnCastle();
        check(!target.shielded(), "Castle clears shield");
        target.shielded(true);
        ENGINE.finishPieceDirectly(game, target);
        check(!target.shielded(), "Finish clears shield");
    }

    private static void inheritedEffects() {
        for (SurpriseOutcome outcome : SurpriseOutcome.values()) {
            var game = game(2);
            var piece = game.current().pieces().get(0);
            place(game, piece, "R1-C6");
            int old = piece.pathIndex();
            if (outcome == SurpriseOutcome.OPPONENT_BACKWARD) {
                var foe = game.players().get(1).pieces().get(0);
                place(game, foe, "R1-C10");
                int previous = foe.pathIndex();
                var command = new OpponentBackwardCommand(ENGINE, game, foe, 6);
                command.execute();
                check(foe.pathIndex() == previous - 3, "Opponent backward command");
                continue;
            }
            ENGINE.applySurprise(game, piece.id(), outcome, choose(0));
            switch (outcome) {
                case RETURN_TO_CASTLE -> check(piece.state() == Piece.State.CASTLE, "Return to castle");
                case DIRECT_FINISH -> check(piece.state() == Piece.State.FINISHED, "Direct finish");
                case BACKWARD_THREE -> check(piece.pathIndex() == old - 3, "Backward three");
                case ULTRABOOST -> check(game.isUltraNextRoll(), "Immediate UltraBoost");
                case LOSE_NEXT_TURN -> check(game.mutableSkips().contains(piece.color()), "Skip next turn");
                case OPPONENT_BACKWARD -> throw new AssertionError("Opponent action uses its command");
            }
        }
        var game = game(2);
        var piece = game.current().pieces().get(0);
        place(game, piece, CROSSROAD);
        var question = new Question("test", Difficulty.HARD, "Test", "How many?", List.of("One","Two"), 1, "");
        ENGINE.resolveQuestion(game, piece.id(), question, true, routes -> 1);
        check(piece.selectedRoute() != null && piece.route(game.board()).size() == 354,
                "Correct answer can take a chosen branch with all three steps");
        ENGINE.resolveQuestion(game, piece.id(), question, false);
        check(piece.squareId(game.board()).equals(CROSSROAD), "Question penalty follows actual branch");
    }

    private static void playWithDifferentControls() {
        var levels = List.of(AiLevel.HUMAN, AiLevel.EASY, AiLevel.MEDIUM, AiLevel.HARD);
        for (int count = 2; count <= 4; count++) for (int mix = 0; mix < 3; mix++) {
            var game = game(count);
            var random = new Random(48);
            for (int i = 0; i < 150 && game.phase() != GameSession.Phase.FINISHED; i++) {
                int offset = game.currentIndex();
                AiLevel level = mix == 0 ? AiLevel.HUMAN : mix == 1 ? levels.get(offset) : levels.get(offset % 3 + 1);
                ENGINE.roll(game, random);
                if (game.phase() != GameSession.Phase.SELECT_PIECE) continue;
                if (game.legalPieceIds().isEmpty()) {
                    ENGINE.pass(game);
                    continue;
                }
                String id = level.automated() ? AiMoveStrategy.forLevel(level).choose(ENGINE, game, random)
                        : game.legalPieceIds().iterator().next();
                check(game.legalPieceIds().contains(id), "Legal selection");
                var options = ENGINE.routeOptions(game, id);
                int route = options.size() > 1 && level.automated()
                        ? AiMoveStrategy.chooseThunderRoute(level, ENGINE, game, id, random) : 0;
                if (ENGINE.move(game, id, route).squareId() != null) ThunderEffects.land(ENGINE, game, id, random);
                ENGINE.completeMove(game);
            }
            check(game.turn() > 40, "Turns continue with " + count + " players, mix " + mix);
        }
    }

    private static void finishWithEveryPlayerCount() {
        for (int count = 2; count <= 4; count++) {
            var game = game(count);
            var order = game.players().stream().map(Player::color).toList();
            for (int i = 0; i < count - 1; i++) {
                var player = game.current();
                for (int hero = 0; hero < 3; hero++) ENGINE.finishPieceDirectly(game, player.pieces().get(hero));
                var finalPiece = player.pieces().get(3);
                finalPiece.place(game.board(), finalPiece.route(game.board()).size() - 2);
                roll(game, 1);
                check(ENGINE.move(game, finalPiece.id()).finished(), "Finishing move for " + count + " players");
                ENGINE.completeMove(game);
            }
            check(game.phase() == GameSession.Phase.FINISHED && game.ranking().equals(order), "Complete ranking for " + count);
        }
    }

    private static void persistence() throws Exception {
        var game = game(2);
        var player = game.current();
        var piece = player.pieces().get(0);
        place(game, piece, CROSSROAD);
        place(game, player.pieces().get(1), SHIELD);
        place(game, player.pieces().get(2), PORTAL);
        var recorder = new ReplayRecorder(game, Map.of(PlayerColor.GREEN, AiLevel.HARD));
        roll(game, 1);
        ENGINE.move(game, piece.id(), 1);
        recorder.record(Replay.Kind.MOVE);
        ThunderEffects.land(ENGINE, game, piece.id(), choose(0));
        ThunderEffects.land(ENGINE, game, player.pieces().get(1).id(), choose(0));
        recorder.record(Replay.Kind.THUNDER_LANDING);
        ThunderEffects.land(ENGINE, game, player.pieces().get(2).id(), choose(0));
        recorder.record(Replay.Kind.TELEPORT);
        for (var hero : player.pieces()) {
            ENGINE.finishPieceDirectly(game, hero);
            recorder.record(Replay.Kind.SURPRISE, null, null, SurpriseOutcome.DIRECT_FINISH, 0);
        }
        var replay = recorder.complete();
        var directory = Files.createTempDirectory("thunder-replay-");
        try {
            var history = new HistoryRepository(directory.resolve("history.csv"));
            var repo = new ReplayRepository(history);
            var entry = history.save(game);
            repo.save(entry, replay);
            check(history.readEntries().get(0).difficulty().equals("THUNDER")
                    && Files.readString(directory.resolve("history.csv")).contains(",thunder,"), "Thunder history entry");
            var copy = repo.load(entry).orElseThrow();
            check(copy.frames().equals(replay.frames()), "Thunder persistence round trip");
            check(copy.project(1).current().pieces().get(0).squareId(copy.board()).equals(TRAP), "Branch projection");
            check(copy.project(2).current().pieces().get(0).frozenTurn() == -1, "Trap projection");
            check(copy.project(2).current().pieces().get(1).shielded(), "Shield projection");
            check(copy.frames().get(3).motions().get(0).route().size() == 2, "Teleport endpoints recorded");
            check(game.phase() == GameSession.Phase.FINISHED && game.ranking().size() == 2, "Replay cannot alter rankings");
        } finally {
            try (var files = Files.walk(directory)) {
                for (var file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private static void tutorial() {
        var original = new TutorialScript();
        var thunder = new TutorialScript(true);
        check(original.duration() == 120_000 && thunder.shots().size() == 5, "Optional tutorial");
        var portal = thunder.shots().get(1);
        check(portal.route().size() == 2 && portal.project(false) != portal.project(true)
                && !portal.caption().in(false).equals(portal.caption().in(true)), "Isolated bilingual demo");
    }

    private static GameSession game(int count) {
        var names = List.of("Red", "Green", "Yellow", "Blue").subList(0, count);
        var colors = List.of(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE);
        return ENGINE.startNewGame(Difficulty.THUNDER, names, 0, colors.subList(0, count), new Random(42));
    }

    private static void place(GameSession game, Piece piece, String square) {
        piece.place(game.board(), piece.route(game.board()).indexOf(square));
    }

    private static void roll(GameSession game, int movement) {
        game.dice(new DiceRoll(movement, 2, 1, movement, true));
        game.phase(GameSession.Phase.SELECT_PIECE);
        game.mutableLegalMoves().clear();
        game.mutableLegalMoves().addAll(ENGINE.calculateLegalMoves(game));
    }

    private static Random choose(int index) {
        return new Random(1) {
            @Override public int nextInt(int bound) { return index % bound; }
        };
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
