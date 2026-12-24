package model;

import java.util.*;

/** Test helper: plays one complete in-memory 2v2 match and returns every recorded frame. */
public final class TeamFrames {
  private TeamFrames() {}

  public static List<Properties> play(long seed, List<String> names) {
    return play(seed, names, new QuestionBank(new Random(seed)));
  }

  /** Same, drawing questions from the given bank, for example one without Hebrew. */
  public static List<Properties> play(long seed, List<String> names, QuestionBank bank) {
    var ai = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
    for (var c : PlayerColor.values()) ai.put(c, AiLevel.HARD);
    var match = new TeamMatch(names, List.of(PlayerColor.values()), D13Game.defaultTeams(), ai);
    var frames = new ArrayList<Properties>();
    frames.add(match.frame("Start", bank));
    var dice = new Random(seed);
    int answers = 0;
    while (!match.game.finished() && frames.size() < 4000) {
      var g = match.game;
      String event;
      if (g.resolving()) {
        var q = match.pending;
        event = match.answer(answers++ % 2 == 0 ? q.correctIndex() : (q.correctIndex() + 1) % 4);
      } else if (g.session().phase() == GameSession.Phase.ROLL) {
        g.roll(D13Game.Face.values()[dice.nextInt(13)]);
        event = g.face().name();
      } else if (g.legal().isEmpty()) {
        g.pass();
        event = "pass";
      } else {
        var a = g.bestAction();
        match.play(a);
        event = a.toString();
      }
      frames.add(match.frame(event, bank));
    }
    if (!match.game.finished()) throw new IllegalStateException("match did not finish");
    return frames;
  }
}
