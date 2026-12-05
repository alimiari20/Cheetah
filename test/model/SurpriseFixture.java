package model;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Random;

/** Builds a staged arrival for model tests that start midway through a turn. */
final class SurpriseFixture {
    static void resolveForMovementSimulation(GameEngine engine, GameSession game, String id,
                                             String square, Random random) {
        while (square != null && game.phase() != GameSession.Phase.FINISHED) {
            String symbol = game.board().cell(square).symbol();
            if ("surprise".equals(symbol)) {
                engine.applySurprise(game, id, SurpriseOutcome.RETURN_TO_CASTLE, random);
                return;
            }
            if (!"question".equals(symbol)) return;

            var question = new Question("simulation", engine.questionLandingDifficulty(game, id),
                    "", "Simulation question", java.util.List.of("A", "B", "C", "D"), 0, "");
            var pending = engine.beginQuestion(game, id, question);
            game.submitAnswer(pending, 1);
            engine.applyPendingQuestion(game, id, pending);
            String destination = game.findPiece(id).squareId(game.board());
            if (destination.equals(square)) return;
            square = destination;
        }
    }

    private static final Field BOARD;
    static {
        try {
            BOARD = GameSession.class.getDeclaredField("board");
            BOARD.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    static void mark(GameSession game, String square, String symbol, String color) {
        var cells = new HashMap<String, Board.Cell>();
        for (var cell : game.board().cells()) cells.put(cell.id(), cell);
        var cell = cells.get(square);
        cells.put(square, new Board.Cell(cell.row(), cell.column(), cell.type(), cell.color(),
                symbol, cell.arrow(), color));
        setBoard(game, game.board().withCells(cells));
    }

    private static void setBoard(GameSession game, Board board) {
        try {
            BOARD.set(game, board);
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    static void stage(GameEngine engine, GameSession game, Piece piece) {
        int destination = piece.pathIndex() < 0 ? 0 : piece.pathIndex();
        String square = piece.route(game.board()).get(destination);
        mark(game, square, "surprise", "");
        int origin = destination + 1 == piece.route(game.board()).size() - 1 ? destination - 1 : destination + 1;
        piece.place(game.board(), origin);
        var move = engine.shiftPiece(game, piece, destination - origin);
        if (move.steps() != destination - origin || piece.pathIndex() != destination) {
            throw new AssertionError("Invalid staged surprise arrival for " + piece.id());
        }
        game.recordArrival(piece, origin);
    }

    static GameEngine.SurpriseFeedback apply(GameEngine engine, GameSession game, String id,
                                             SurpriseOutcome outcome, Random random) {
        Board board = game.board();
        try {
            stage(engine, game, game.findPiece(id));
            return engine.applySurprise(game, id, outcome, random);
        } finally {
            setBoard(game, board);
        }
    }

    static OpponentChoice opponent(GameEngine engine, GameSession game, Piece target, int die) {
        return new OpponentChoice(engine, game, target, die);
    }

    static final class OpponentChoice {
        private final GameEngine engine;
        private final GameSession game;
        private final Piece target;
        private final int die;
        private GameEngine.MoveFeedback result;

        OpponentChoice(GameEngine engine, GameSession game, Piece target, int die) {
            this.engine = engine;
            this.game = game;
            this.target = target;
            this.die = die;
        }

        void execute() {
            Piece trigger = game.current().pieces().get(3);
            int original = trigger.pathIndex();
            var board = game.board();
            trigger.place(board, trigger.route(board).indexOf(board.home(trigger.color()).get(0)));
            try {
                stage(engine, game, trigger);
                var selection = engine.beginOpponentBackward(game, trigger.id(), new Random() {
                    @Override public int nextInt(int bound) { return die - 1; }
                });
                if (!selection.targets().contains(target.id())) {
                    game.closeOpponentSelection();
                    throw new IllegalArgumentException("Ineligible Opponent Backward target");
                }
                result = engine.applyOpponentBackward(game, target.id());
            } finally {
                setBoard(game, board);
                restore(trigger, original);
            }
        }

        private void restore(Piece trigger, int original) {
            if (original < 0) trigger.returnCastle();
            else trigger.place(game.board(), original);
        }

        GameEngine.MoveFeedback getResult() { return result; }
    }
}
