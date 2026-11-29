package model;

import java.util.List;

public sealed interface GameEvent {
    record QuestionAnswered(Question question, int selected, boolean correct) implements GameEvent {}

    record TokenMoved(String pieceId, int fromIndex, int toIndex,
                      List<String> capturedPieceIds) implements GameEvent {
        public TokenMoved {
            capturedPieceIds = List.copyOf(capturedPieceIds);
        }
    }
}
