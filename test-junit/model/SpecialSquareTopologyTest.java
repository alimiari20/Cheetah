package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class SpecialSquareTopologyTest {
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void officialPlacementBandsAndProtectedGeometryRemainConsistent(Difficulty difficulty) {
        var repo = new BoardRepository();
        var template = repo.load(difficulty);
        var board = repo.createGameBoard(difficulty, new Random(42));
        var outskirts = board.cells().stream()
                .filter(c -> c.row() == 1 || c.column() == 1 || c.row() == board.size() || c.column() == board.size())
                .toList();
        long perimeterProtection = outskirts.stream().filter(c -> c.symbol().equals("star")).count();
        long perimeterQuestions = outskirts.stream().filter(c -> c.symbol().equals("question")).count();
        long perimeterSurprises = outskirts.stream().filter(c -> c.symbol().equals("surprise")).count();
        if (difficulty == Difficulty.EASY) {
            // SRS 3.2.2.3.2 and 3.2.2.3.6: Easy has one 52-square track, and it touches the board's
            // edge, so a protection square may land there. Easy has no question or surprise squares.
            assertEquals(4L, board.cells().stream().filter(c -> c.symbol().equals("star")).count());
            assertEquals(List.of(0L, 0L), List.of(perimeterQuestions, perimeterSurprises));
            assertTrue(board.cells().stream().noneMatch(c -> c.symbol().equals("question") || c.symbol().equals("surprise")));
        } else {
            assertEquals(difficulty == Difficulty.MEDIUM ? List.of(4L, 6L, 2L) : List.of(4L, 3L, 1L),
                    List.of(perimeterProtection, perimeterQuestions, perimeterSurprises));
        }
        for (var cell : template.cells()) {
            if (!cell.type().equals("track") || !cell.arrow().equals("-") || cell.symbol().equals("start")) {
                assertEquals(cell, board.cell(cell.id()));
            }
        }
        assertSame(template, repo.load(difficulty));
    }

    @Test
    void alternativeTopologyAssignsCustomBandsWithoutBypassingPlacementEligibility() {
        var template = new BoardRepository().load(Difficulty.EASY);
        var generator = new SpecialSquareGenerator();
        var selectedCell = template.cells().stream()
                .filter(c -> c.type().equals("track") && c.symbol().equals("-") && c.arrow().equals("-"))
                .map(Board.Cell::id).sorted().findFirst().orElseThrow();
        var protectedCells = template.cells().stream()
                .filter(c -> !c.type().equals("track") || c.symbol().equals("start") || !c.arrow().equals("-"))
                .map(Board.Cell::id).collect(Collectors.toSet());
        var placements = List.of(SpecialSquareGenerator.Placement.protection(100, 1));
        var result = generator.generate(template, new Random(9), placements,
                c -> c.id().equals(selectedCell) || protectedCells.contains(c.id()) ? 100 : 200);
        assertEquals(Set.of(selectedCell), result.cells().stream().filter(c -> c.symbol().equals("star"))
                .map(Board.Cell::id).collect(Collectors.toSet()));
        protectedCells.forEach(id -> assertEquals(template.cell(id), result.cell(id)));
        assertEquals("-", template.cell(selectedCell).symbol());
        assertThrows(IllegalStateException.class, () ->
                generator.generate(template, new Random(9), placements,
                        c -> protectedCells.contains(c.id()) ? 100 : 200));
    }
}
