package model;

import java.util.*;

/** Test helper: a finished two-player regular match, with its replay, including one question. */
public final class RegularFixtures {
  private RegularFixtures() {}

  public record Finished(GameSession session, Replay replay) {}

  public static Finished finished(List<String> names) {
    return finished(names, new QuestionBank(new Random(4)).all().get(0));
  }

  /** As above, with the given question recorded as answered correctly. */
  public static Finished finished(List<String> names, Question question) {
    var engine = new GameEngine(new BoardRepository());
    var game = engine.start(Difficulty.EASY, names, 0, List.of(PlayerColor.RED, PlayerColor.BLUE));
    var recorder =
        new ReplayRecorder(
            game, new EnumMap<>(Map.of(PlayerColor.RED, AiLevel.HUMAN, PlayerColor.BLUE, AiLevel.HARD)));
    recorder.record(Replay.Kind.QUESTION, null, new Replay.Answer(question, question.correctIndex(), true), null, 0);
    for (Piece piece : game.findPlayer(PlayerColor.RED).pieces()) engine.finishPieceDirectly(game, piece);
    recorder.record(Replay.Kind.TURN);
    return new Finished(game, recorder.complete());
  }
}
