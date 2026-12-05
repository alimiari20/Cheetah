package model;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import static model.PlayerColor.BLUE;
import static model.PlayerColor.RED;
import static org.junit.jupiter.api.Assertions.*;

class ZeroQuestionArrivalDefectReproTest {
    @Test
    void aConsumedQuestionCannotBeReopenedWithoutANewArrival() {
        var engine = new GameEngine(new BoardRepository());
        var game = engine.start(Difficulty.MEDIUM, List.of("Red", "Blue"), 0, List.of(RED, BLUE));
        var route = game.board().path(RED);
        var opponents = game.board().path(BLUE);
        int index = IntStream.range(4, route.size() - 10)
                .filter(i -> opponents.contains(route.get(i + 1))).findFirst().orElseThrow();
        SurpriseFixture.mark(game, route.get(index), "question", "green");
        var piece = game.findPiece("red-0");
        piece.place(game.board(), index - 1);
        int block = opponents.indexOf(route.get(index + 1));
        game.findPiece("blue-0").place(game.board(), block);
        game.findPiece("blue-1").place(game.board(), block);
        engine.roll(game, new Random() {
            int draws;
            @Override public int nextInt(int bound) { return draws++ == 0 ? 0 : 1; }
        });
        assertEquals(route.get(index), engine.move(game, piece.id()).squareId());
        var question = new Question("repro", Difficulty.EASY, "", "Question?", List.of("A", "B", "C", "D"), 0, "");
        var pending = engine.beginQuestion(game, piece.id(), question);
        game.submitAnswer(pending, 0);
        assertTrue(engine.applyPendingQuestion(game, piece.id(), pending).correct());
        assertEquals(index, piece.pathIndex());
        assertThrows(IllegalStateException.class, () -> engine.applyPendingQuestion(game, piece.id(), pending));
        assertThrows(IllegalStateException.class, () -> engine.beginQuestion(game, piece.id(), question),
                "Without a new arrival, the engine must not issue a second token");
    }
}
