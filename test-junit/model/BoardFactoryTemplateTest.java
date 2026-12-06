package model;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class BoardFactoryTemplateTest {
    @ParameterizedTest
    @EnumSource(Difficulty.class)
    void alternateTemplateProviderPreservesIndependentProductsEvenAfterPlacementFailure(Difficulty mode) {
        var template = new BoardRepository().load(mode);
        var original = cells(template);
        var calls = new AtomicInteger();
        var alternate = new BoardFactory(request -> {
            assertSame(mode, request);
            calls.incrementAndGet();
            return template;
        }) {
            @Override public Difficulty difficulty() { return mode; }
            @Override public Board createBoard(Random random) {
                return randomBoard(random, SpecialSquareGenerator.Placement.protection(
                        SpecialSquareGenerator.ORIGINAL_TRACK, 1));
            }
            Board infeasible() {
                return randomBoard(new Random(11), SpecialSquareGenerator.Placement.protection(
                        SpecialSquareGenerator.ORIGINAL_TRACK, template.cells().size() + 1));
            }
        };
        assertThrows(IllegalStateException.class, alternate::infeasible);
        var first = alternate.createBoard(new Random(11));
        var repeat = alternate.createBoard(new Random(11));
        assertEquals(3, calls.get());
        assertNotSame(template, first);
        assertNotSame(first, repeat);
        assertEquals(cells(first), cells(repeat));
        assertEquals(original, cells(template));
        assertEquals(Map.of("star", 1L), first.cells().stream().filter(c -> c.symbol().equals("star"))
                .collect(Collectors.groupingBy(Board.Cell::symbol, Collectors.counting())));
        for (var color : PlayerColor.values()) {
            assertEquals(template.path(color), first.path(color));
            assertEquals(template.home(color), first.home(color));
            assertEquals(template.start(color), first.start(color));
        }
    }

    private static Map<String, Board.Cell> cells(Board board) {
        return board.cells().stream().collect(Collectors.toMap(Board.Cell::id, c -> c));
    }
}
