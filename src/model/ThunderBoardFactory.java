package model;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** Preserves the live Hard layout inside the two Thunder perimeters. */
final class ThunderBoardFactory extends BoardFactory {
    private final BoardRepository repository;

    ThunderBoardFactory(BoardRepository repository) {
        super(repository);
        this.repository = repository;
    }

    @Override public Difficulty difficulty() { return Difficulty.THUNDER; }

    @Override public Board createBoard(Random random) {
        Board template = repository.load(difficulty());
        Board hard = repository.createGameBoard(Difficulty.HARD, random);
        Map<String, Board.Cell> cells = new HashMap<>();
        for (Board.Cell cell : template.cells()) cells.put(cell.id(), cell);
        for (Board.Cell cell : hard.cells()) {
            var shifted = new Board.Cell(cell.row() + 2, cell.column() + 2, cell.type(),
                    cell.color(), cell.symbol(), cell.arrow(), cell.specialColor());
            cells.put(shifted.id(), shifted);
        }
        return template.withCells(cells);
    }
}
