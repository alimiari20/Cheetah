package model;

import database.MatchStore;
import java.io.*;
import java.time.*;
import java.util.*;

/** One immutable seat assignment and a sequence of complete, independently playable frames. */
public final class TeamMatch {
  public final List<String> names;
  public final List<PlayerColor> colors;
  public final Map<PlayerColor, Integer> membership;
  private final Map<PlayerColor, AiLevel> seats = new EnumMap<>(PlayerColor.class);
  public final Map<PlayerColor, AiLevel> controls = Collections.unmodifiableMap(seats);
  /** What the players called team 1 and team 2; an empty name is shown as "Team 1" or "Team 2". */
  public final List<String> teamNames;
  public final D13Game game;
  private final Properties meta = new Properties();
  private long prior;
  private Properties transition;
  public Question pending;

  public TeamMatch(
      List<String> n,
      List<PlayerColor> c,
      Map<PlayerColor, Integer> teams,
      Map<PlayerColor, AiLevel> ai) {
    this(n, c, teams, ai, List.of("", ""));
  }

  public TeamMatch(
      List<String> n,
      List<PlayerColor> c,
      Map<PlayerColor, Integer> teams,
      Map<PlayerColor, AiLevel> ai,
      List<String> called) {
    names = List.copyOf(n);
    teamNames = List.copyOf(called);
    if (teamNames.size() != 2) throw new IllegalArgumentException("Two teams required");
    colors = List.copyOf(c);
    membership = Map.copyOf(teams);
    seats.putAll(Map.copyOf(ai));
    if (teams.size() != 4 || !ai.keySet().equals(teams.keySet()))
      throw new IllegalArgumentException("Four seats required");
    game = new D13Game(names, new Random(), colors, membership);
    game.enableStarQuestions();
    meta.setProperty("format", "LUDO13/1");
    meta.setProperty("id", UUID.randomUUID().toString());
    meta.setProperty("started", Instant.now().toString());
    for (int i = 0; i < 4; i++) {
      PlayerColor color = c.get(i);
      meta.setProperty("seat" + i, color.name());
      meta.setProperty("name" + color, n.get(i));
      meta.setProperty("team" + color, teams.get(color).toString());
      meta.setProperty("ai" + color, ai.get(color).name());
    }
    for (int team = 1; team <= 2; team++)
      if (!teamNames.get(team - 1).isEmpty()) meta.setProperty(TITLE + team, teamNames.get(team - 1));
  }

  /** The key of a team's name in a saved match, followed by its number; older matches do not have it. */
  private static final String TITLE = "title";

  /** The name of a team in a saved match, or an empty text. */
  public static String teamName(Properties saved, int team) {
    return saved.getProperty(TITLE + team, "");
  }

  public static TeamMatch restore(Properties p) {
    var names = new ArrayList<String>();
    var colors = new ArrayList<PlayerColor>();
    var teams = new EnumMap<PlayerColor, Integer>(PlayerColor.class);
    var ai = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
    for (int i = 0; i < 4; i++) {
      var c = PlayerColor.valueOf(p.getProperty("seat" + i));
      colors.add(c);
      names.add(p.getProperty("name" + c));
      teams.put(c, Integer.valueOf(p.getProperty("team" + c)));
      ai.put(c, AiLevel.valueOf(p.getProperty("ai" + c)));
    }
    var m = new TeamMatch(names, colors, teams, ai, List.of(teamName(p, 1), teamName(p, 2)));
    m.game.restoreState(p);
    boolean finished = m.game.finished();
    if (!(finished ? "COMPLETED" : "ACTIVE").equals(p.getProperty("status"))
        || finished != p.containsKey("winner")
        || finished
            && !Integer.toString(m.game.teamOf(m.game.winners().get(0)))
                .equals(p.getProperty("winner")))
      throw new IllegalArgumentException("Inconsistent team result");
    for (Player player : m.game.session().players())
      if (player.finishedCount() != Integer.parseInt(p.getProperty("home" + player.color())))
        throw new IllegalArgumentException("Inconsistent home count");
    p.forEach(
        (key, value) -> {
          String k = key.toString();
          if (k.equals("revision")
              || k.equals("started")
              || k.equals("id")
              || k.startsWith("remaining.")
              || k.startsWith("moves")
              || k.startsWith("captures")
              || k.startsWith("asked")
              || k.startsWith("right")) m.meta.put(k, value);
        });
    m.prior = Long.parseLong(p.getProperty("elapsed"));
    if (m.game.resolving()) m.pending = question(p);
    return m;
  }

  private static List<String> choices(Properties p, String prefix) {
    return java.util.stream.IntStream.range(0, 4).mapToObj(i -> p.getProperty(prefix + i)).toList();
  }

  static Question question(Properties p) {
    QuestionTranslation he =
        p.containsKey("he")
            ? new QuestionTranslation(p.getProperty("he"), choices(p, "he"), p.getProperty("heWhy"))
            : null;
    return new Question(
        p.getProperty("qid"),
        Difficulty.EASY,
        p.getProperty("category"),
        p.getProperty("prompt"),
        choices(p, "choice"),
        Integer.parseInt(p.getProperty("correct")),
        p.getProperty("why"),
        he);
  }

  private void count(String key, int amount) {
    meta.setProperty(key, "" + (Integer.parseInt(meta.getProperty(key, "0")) + amount));
  }

  /** Change decision makers without changing seat identity, turn state or player statistics. */
  public void replace(Map<PlayerColor, AiLevel> assignment) {
    var updated = Map.copyOf(assignment);
    if (game.finished() || !updated.keySet().equals(seats.keySet()))
      throw new IllegalArgumentException("Invalid seat assignment");
    transition = new Properties();
    for (var color : colors) {
      if (updated.get(color) != seats.get(color))
        transition.setProperty("replacement." + color, updated.get(color).name());
      seats.put(color, updated.get(color));
      meta.setProperty("ai" + color, updated.get(color).name());
    }
  }

  public void play(D13Game.Action action) {
    var actor = game.session().current().color();
    game.play(action);
    count("moves" + actor, 1);
    count("captures" + actor, action.captures().size());
    transition = new Properties();
    transition.setProperty("action.actor", actor.name());
    transition.setProperty("action.captures", String.join(",", action.captures()));
    if (action.skip() != null) transition.setProperty("action.skip", action.skip().name());
    for (int i = 0; i < action.legs().size(); i++) {
      var leg = action.legs().get(i);
      transition.setProperty("action.leg." + i, leg.piece() + "," + leg.from() + "," + leg.to());
    }
  }

  public String answer(int index) {
    if (pending == null || index < 0 || index > 3)
      throw new IllegalStateException("No valid answer pending");
    var q = pending;
    boolean ok = index == q.correctIndex();
    var actor = game.session().current().color();
    var piece = game.session().findPiece(game.nextEffect().piece());
    int before = piece.pathIndex();
    var tracked =
        game.session().players().stream()
            .flatMap(player -> player.pieces().stream())
            .filter(hero -> hero.pathIndex() >= 0)
            .toList();
    game.answer(ok, q.movementReward());
    pending = null;
    var captured = tracked.stream().filter(hero -> hero.pathIndex() < 0).map(Piece::id).toList();
    count("captures" + actor, captured.size());
    transition = new Properties();
    transition.setProperty("answer.id", q.id());
    transition.setProperty("answer.selected", "" + index);
    transition.setProperty("answer.correct", "" + q.correctIndex());
    transition.setProperty("answer.actor", actor.name());
    transition.setProperty("answer.piece", piece.id());
    transition.setProperty("answer.distance", "" + (piece.pathIndex() - before));
    transition.setProperty("answer.captures", String.join(",", captured));
    count("asked" + actor, 1);
    if (ok) count("right" + actor, 1);
    return q.id()
        + " · "
        + q.text()
        + " · "
        + (index < 0 ? "—" : q.choices().get(index))
        + " ["
        + index
        + "] · Correct: "
        + q.choices().get(q.correctIndex())
        + " · "
        + piece.id()
        + " Δ "
        + (piece.pathIndex() - before);
  }

  public void resumeQuestions(QuestionBank bank) {
    bank.restoreRotation(meta, Difficulty.EASY);
  }

  public Properties frame(String event, QuestionBank bank) {
    var now = Instant.now();
    var s = game.session();
    if (game.resolving() && pending == null)
      pending = bank.nextForPlay(Difficulty.EASY).displayed();
    count("revision", 1);
    meta.setProperty("elapsed", "" + (prior + s.playTime(now).toMillis()));
    meta.setProperty("captured", now.toString());
    meta.setProperty("event", event);
    if (game.finished()) meta.setProperty("winner", "" + game.teamOf(game.winners().get(0)));
    Properties p = new Properties();
    p.putAll(meta);
    if (transition != null) {
      p.putAll(transition);
      transition = null;
    }
    p.keySet().removeIf(k -> k.toString().startsWith("remaining."));
    p.putAll(game.saveState());
    bank.checkpoint(p);
    p.setProperty("status", game.finished() ? "COMPLETED" : "ACTIVE");
    for (var player : s.players())
      p.setProperty("home" + player.color(), "" + player.finishedCount());
    if (pending != null) {
      var q = pending;
      p.setProperty("qid", q.id());
      p.setProperty("prompt", q.text());
      p.setProperty("category", Objects.toString(q.category(), ""));
      p.setProperty("why", Objects.toString(q.explanation(), ""));
      p.setProperty("correct", "" + q.correctIndex());
      p.remove("he");
      for (int i = 0; i < 4; i++) p.setProperty("choice" + i, q.choices().get(i));
      if (q.hebrew() != null) {
        p.setProperty("he", q.prompt(true));
        p.setProperty("heWhy", q.rationale(true));
        for (int i = 0; i < 4; i++) p.setProperty("he" + i, q.answers(true).get(i));
      }
    }
    return p;
  }

  private static final class BoardBytes {
    static final byte[] DATA = encode();

    static byte[] encode() {
      try {
        return ReplayRepository.boardImage(new BoardRepository().load(Difficulty.EASY));
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
  }

  public static void save(database.DatabaseManager db, Properties state) throws IOException {
    MatchStore.appendTeam(db, state, BoardBytes.DATA);
  }
}
