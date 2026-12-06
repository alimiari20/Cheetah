package model;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ObserverDeliveryRegressionTest {
    private final GameEngine engine = new GameEngine(new BoardRepository());
    private final GameSession session = engine.start(Difficulty.EASY, List.of("A", "B"));
    private final Question question = new Question("fixture", Difficulty.EASY, "Test", "Choose",
            List.of("A", "B", "C", "D"), 2, "Reason");

    @Test
    void observerFailuresAndReentrantEventsPreserveOrderAndSnapshotMembership() {
        var deliveries = new ArrayList<String>();
        GameObserver removed = event -> deliveries.add("removed:" + answer(event).selected());
        GameObserver replacement = event -> deliveries.add("replacement:" + answer(event).selected());
        GameObserver first = event -> {
            int index = answer(event).selected();
            deliveries.add("first:" + index);
            if (index == 0) {
                session.removeObserver(removed);
                session.addObserver(replacement);
                session.submitAnswer(question, 1);
            }
            throw new IllegalStateException("synthetic observer failure");
        };
        session.addObserver(first);
        session.addObserver(first);
        session.addObserver(removed);
        session.submitAnswer(question, 0);
        assertEquals(List.of("first:0", "removed:0", "first:1", "replacement:1"), deliveries);
    }

    @Test
    void aFailedObserverDoesNotRepeatAnAnswerOrItsMovement() {
        var piece = session.current().pieces().get(0);
        var square = piece.route(session.board()).get(5);
        SurpriseFixture.mark(session, square, "question", "green");
        piece.place(session.board(), 4);
        engine.shiftPiece(session, piece, 1);
        session.recordArrival(piece, 4);
        var token = engine.beginQuestion(session, piece.id(), question);
        var received = new ArrayList<GameEvent>();
        session.addObserver(event -> { throw new IllegalArgumentException("fixture"); });
        session.addObserver(received::add);
        session.submitAnswer(token, 2);
        assertTrue(session.submittedAnswer(token).correct());
        assertEquals(1, received.size());
        assertThrows(IllegalStateException.class, () -> session.submitAnswer(token, 2));
        assertTrue(engine.applyPendingQuestion(session, piece.id(), token).correct());
        assertEquals(6, piece.pathIndex());
        assertThrows(IllegalStateException.class, () -> session.submittedAnswer(token));
        assertThrows(IllegalStateException.class, () -> engine.applyPendingQuestion(session, piece.id(), token));
        assertEquals(1, received.size());
    }

    private static GameEvent.QuestionAnswered answer(GameEvent event) {
        return (GameEvent.QuestionAnswered) event;
    }
}
