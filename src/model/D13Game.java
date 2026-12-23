package model;

import java.util.*;

/** Independent tactical rules on the original Cheetah Easy board. The view never mutates pieces. */
public final class D13Game {
  public enum Face {
    A("Ace · Deploy or 1 / 11"),
    TWO("Move 2"),
    THREE("Move 3"),
    FOUR("Reverse 4"),
    FIVE("Control 5"),
    SIX("Deploy or 6 + bonus"),
    SEVEN("Move 7 or split"),
    EIGHT("Move 8"),
    NINE("Move 9"),
    TEN("Move 10 or disrupt"),
    J("Jack · Swap"),
    Q("Queen · Advance 12"),
    K("King · Deploy or sweep 13");
    public final String ability;

    Face(String a) {
      ability = a;
    }

    public String symbol() {
      return switch (this) {
        case A, J, Q, K -> name();
        default -> Integer.toString(ordinal() + 1);
      };
    }
  }

  public record Leg(String piece, int from, int to) {}

  public record Action(String label, List<Leg> legs, List<String> captures, PlayerColor skip) {
    public Action {
      legs = List.copyOf(legs);
      captures = List.copyOf(captures);
    }

    public String toString() {
      return label + (captures.isEmpty() ? "" : " · " + captures.size() + " captured");
    }

    public boolean involves(String id) {
      return legs.stream().anyMatch(l -> l.piece().equals(id));
    }
  }

  public record Landing(String piece, String square, String type) {}

  // Board is immutable. Share the parsed template across matches and replay projections.
  private static final BoardRepository BOARDS = new BoardRepository();
  private final GameSession session;
  private final List<Piece> pieces;
  private final Random rng;
  private boolean quizzes;

  void enableStarQuestions() {
    quizzes = true;
  }

  private final boolean teams;
  private final Map<PlayerColor, Integer> membership;
  private List<PlayerColor> winners = List.of();
  private final EnumSet<PlayerColor> skip = EnumSet.noneOf(PlayerColor.class);
  private final ArrayDeque<Landing> effects = new ArrayDeque<>();
  private Face face;
  private List<Action> legal = List.of();
  private boolean resolving, bonus, skipOwn;
  private int sixes;

  D13Game(List<String> names, Random rng) {
    this(names, rng, false);
  }

  D13Game(List<String> names, Random rng, boolean teams) {
    this(names, rng, defaultColors(names), teams ? defaultTeams() : Map.of());
  }

  private static List<PlayerColor> defaultColors(List<String> names) {
    if (names.size() < 2 || names.size() > 4)
      throw new IllegalArgumentException("Choose 2 to 4 players");
    return Arrays.asList(PlayerColor.values()).subList(0, names.size());
  }

  public static D13Game practice(Random random) {
    return new D13Game(List.of("You", "Other team", "Your teammate", "Other team"), random, true);
  }

  public static Map<PlayerColor, Integer> defaultTeams() {
    return Map.of(
        PlayerColor.RED, 1, PlayerColor.YELLOW, 1, PlayerColor.GREEN, 2, PlayerColor.BLUE, 2);
  }

  /** Each seat owns a unique color. Teams are immutable for the match. */
  D13Game(
      List<String> names,
      Random rng,
      List<PlayerColor> colors,
      Map<PlayerColor, Integer> membership) {
    this.rng = Objects.requireNonNull(rng);
    this.membership = Map.copyOf(membership);
    teams = !membership.isEmpty();
    if (names.size() < 2
        || names.size() > 4
        || colors.size() != names.size()
        || new HashSet<>(colors).size() != colors.size()
        || colors.stream().anyMatch(Objects::isNull))
      throw new IllegalArgumentException("Choose 2–4 unique colors");
    if (teams
        && (names.size() != 4
            || !this.membership.keySet().equals(EnumSet.allOf(PlayerColor.class))
            || Collections.frequency(this.membership.values(), 1) != 2
            || Collections.frequency(this.membership.values(), 2) != 2))
      throw new IllegalArgumentException("Choose two teams of two players");
    List<Integer> order = new ArrayList<>();
    for (int i = 0; i < names.size(); i++) order.add(i);
    if (teams) {
      int first = teamOf(colors.get(0));
      List<Integer> own = order.stream().filter(i -> teamOf(colors.get(i)) == first).toList();
      List<Integer> other = order.stream().filter(i -> teamOf(colors.get(i)) != first).toList();
      order = List.of(own.get(0), other.get(0), own.get(1), other.get(1));
    }
    session =
        new GameEngine(BOARDS)
            .start(
                Difficulty.EASY,
                order.stream().map(names::get).toList(),
                0,
                order.stream().map(colors::get).toList());
    pieces = session.players().stream().flatMap(p -> p.pieces().stream()).toList();
    session.record(
        teams
            ? "Manual teams. Eight heroes Home wins."
            : "Individual mode: thirteen equally likely faces.");
  }

  public boolean teamMode() {
    return teams;
  }

  public int teamOf(PlayerColor color) {
    return membership.getOrDefault(color, 0);
  }

  public boolean allied(PlayerColor a, PlayerColor b) {
    return a == b || (teams && teamOf(a) == teamOf(b));
  }

  public long teamProgress(int team) {
    return session.players().stream()
        .filter(p -> teamOf(p.color()) == team)
        .mapToLong(Player::finishedCount)
        .sum();
  }

  public List<PlayerColor> winners() {
    return winners;
  }

  public boolean helpingPartner() {
    return teams && session.current().hasFinished() && !finished();
  }

  private boolean friendly(int a, int b) {
    return allied(pieces.get(a).color(), pieces.get(b).color());
  }

  private boolean friendlyToTurn(int i) {
    return allied(pieces.get(i).color(), session.current().color());
  }

  private boolean canMove(int i) {
    return teams && helpingPartner() ? friendlyToTurn(i) : own(i);
  }

  public GameSession session() {
    return session;
  }

  public Face face() {
    return face;
  }

  public List<Action> legal() {
    return legal;
  }

  public boolean resolving() {
    return resolving;
  }

  public boolean finished() {
    return session.phase() == GameSession.Phase.FINISHED;
  }

  public void roll() {
    roll(Face.values()[rng.nextInt(13)]);
  }

  // Package-private deterministic injection for tests; normal UI uses roll().
  void roll(Face outcome) {
    if (resolving || session.phase() != GameSession.Phase.ROLL)
      throw new IllegalStateException("Finish the current action first");
    face = Objects.requireNonNull(outcome);
    bonus = face == Face.SIX;
    sixes = bonus ? sixes + 1 : 0;
    session.record(session.current().name() + " rolled " + face.symbol() + " — " + face.ability);
    if (sixes >= 3) {
      session.record("Third consecutive six canceled.");
      bonus = false;
      advance();
      return;
    }
    legal = generate();
    session.mutableLegalMoves().clear();
    for (Action a : legal) for (Leg l : a.legs()) session.mutableLegalMoves().add(l.piece());
    session.phase(GameSession.Phase.SELECT_PIECE);
  }

  public void pass() {
    if (resolving || session.phase() != GameSession.Phase.SELECT_PIECE || !legal.isEmpty())
      throw new IllegalStateException("Pass only when no action is legal");
    session.record("No legal action.");
    endAction();
  }

  public void play(Action action) {
    if (resolving || session.phase() != GameSession.Phase.SELECT_PIECE || !legal.contains(action))
      throw new IllegalArgumentException("Action is not legal in this turn");
    int[] pos = snapshot();
    for (String id : action.captures()) pos[index(id)] = -1;
    for (Leg l : action.legs()) pos[index(l.piece())] = l.to();
    apply(pos);
    session.record(session.current().name() + ": " + action);
    if (action.skip() != null) skip.add(action.skip());
    for (Leg l : action.legs()) {
      Piece p = pieces.get(index(l.piece()));
      if (!allied(p.color(), session.current().color())
          || p.state() != Piece.State.TRACK
          || l.from() == l.to()) continue;
      Board.Cell c = session.board().cell(p.squareId(session.board()));
      if (quizzes && "star".equals(c.symbol()))
        effects.add(new Landing(p.id(), c.id(), "question"));
      else if ("question".equals(c.symbol()) || "surprise".equals(c.symbol()))
        effects.add(new Landing(p.id(), c.id(), c.symbol()));
    }
    legal = List.of();
    session.mutableLegalMoves().clear();
    resolving = true;
    if (checkWin()) return;
    if (effects.isEmpty()) endAction();
  }

  public Landing nextEffect() {
    return effects.peek();
  }

  public void answer(boolean correct, int distance) {
    Landing l = requireEffect("question");
    if (distance < 1 || distance > 3)
      throw new IllegalArgumentException("Invalid question distance");
    effectMove(index(l.piece()), correct ? distance : -distance);
    session.record(
        correct
            ? "Correct answer: reward applied when legal."
            : "Incorrect answer: penalty applied when legal.");
    finishEffect();
  }

  public void surprise(SurpriseOutcome outcome) {
    Landing l = requireEffect("surprise");
    int i = index(l.piece());
    int[] pos = snapshot();
    switch (Objects.requireNonNull(outcome)) {
      case DIRECT_FINISH -> {
        pos[i] = route(i).size() - 1;
        apply(pos);
      }
      case RETURN_TO_CASTLE -> {
        pos[i] = -1;
        apply(pos);
      }
      case BACKWARD_THREE -> effectMove(i, -3);
      case LOSE_NEXT_TURN -> {
        if (bonus) bonus = false;
        else skipOwn = true;
      }
      case ULTRABOOST -> bonus = true;
      case OPPONENT_BACKWARD -> {
        int n = (rng.nextInt(6) + 2) / 2;
        List<Integer> candidates = new ArrayList<>();
        for (int j = 0; j < pieces.size(); j++)
          if (!friendlyToTurn(j) && exposed(pos, j) && step(pos, j, -n, false, false) != null)
            candidates.add(j);
        if (!candidates.isEmpty()) effectMove(candidates.get(rng.nextInt(candidates.size())), -n);
      }
    }
    session.record(
        "Surprise: "
            + outcome.name().replace('_', ' ')
            + (outcome == SurpriseOutcome.ULTRABOOST ? " → bonus D13 roll" : ""));
    finishEffect();
  }

  private Landing requireEffect(String type) {
    Landing l = effects.peek();
    if (!resolving || l == null || !l.type().equals(type))
      throw new IllegalStateException("No pending " + type);
    return l;
  }

  private void finishEffect() {
    effects.remove();
    while (!effects.isEmpty()) {
      Landing l = effects.peek();
      Piece p = pieces.get(index(l.piece()));
      if (p.state() == Piece.State.TRACK && p.squareId(session.board()).equals(l.square())) break;
      effects.remove();
    }
    if (checkWin()) return;
    if (effects.isEmpty()) endAction();
  }

  private void effectMove(int i, int distance) {
    int[] p = snapshot(), n = step(p, i, distance, false, false);
    if (n != null) apply(n);
  }

  private boolean checkWin() {
    for (Player p : session.players())
      if (p.hasFinished() && (!teams || teamProgress(teamOf(p.color())) == 8)) {
        winners =
            teams
                ? session.players().stream()
                    .map(Player::color)
                    .filter(c -> allied(c, p.color()))
                    .toList()
                : List.of(p.color());
        session.record(
            teams
                ? "Team " + teamOf(p.color()) + " wins — all eight heroes Home!"
                : p.name() + " wins — all four heroes Home!");
        session.phase(GameSession.Phase.FINISHED);
        legal = List.of();
        effects.clear();
        resolving = false;
        session.mutableLegalMoves().clear();
        return true;
      }
    return false;
  }

  private void endAction() {
    resolving = false;
    legal = List.of();
    session.mutableLegalMoves().clear();
    if (checkWin()) return;
    if (skipOwn) {
      skip.add(session.current().color());
      skipOwn = false;
    }
    if (bonus) {
      bonus = false;
      session.phase(GameSession.Phase.ROLL);
      session.record("Bonus roll for " + session.current().name());
    } else advance();
  }

  private void advance() {
    resolving = false;
    legal = List.of();
    session.mutableLegalMoves().clear();
    session.phase(GameSession.Phase.ROLL);
    sixes = 0;
    int n = session.players().size();
    do {
      session.currentPlayer((session.currentIndex() + 1) % n);
      session.turn(session.turn() + 1);
      if (!skip.remove(session.current().color())) break;
      session.record(session.current().name() + " skips this turn.");
    } while (true);
  }

  private List<Action> generate() {
    int[] p = snapshot();
    List<Action> a = new ArrayList<>();
    for (int i = 0; i < p.length; i++) {
      if (canMove(i) || (teams && friendlyToTurn(i) && (face == Face.SEVEN || face == Face.FIVE)))
        switch (face) {
          case A -> {
            deploy(a, p, i);
            move(a, p, i, 1, false);
            move(a, p, i, 11, false);
          }
          case TWO, THREE, EIGHT, NINE, TEN -> move(a, p, i, face.ordinal() + 1, false);
          case FOUR -> move(a, p, i, -4, false);
          case FIVE -> move(a, p, i, 5, false);
          case SIX -> {
            deploy(a, p, i);
            move(a, p, i, 6, false);
          }
          case SEVEN -> {
            if (canMove(i)) move(a, p, i, 7, false);
            for (int k = 1; k <= 6; k++) {
              int[] mid = step(p, i, k, false, false);
              if (mid == null) continue;
              for (int j = 0; j < p.length; j++)
                if (j != i && (teams ? friendlyToTurn(j) && (canMove(i) || canMove(j)) : own(j))) {
                  int[] end = step(mid, j, 7 - k, false, false);
                  if (end != null)
                    add(
                        a,
                        p,
                        end,
                        "Split " + hero(i) + " " + k + " + " + hero(j) + " " + (7 - k),
                        List.of(i, j),
                        null);
                }
            }
          }
          case J -> {
            if (exposed(p, i))
              for (int j = 0; j < p.length; j++)
                if (j != i
                    && (teams ? pieces.get(i).color() != pieces.get(j).color() : !own(j))
                    && exposed(p, j)) {
                  int dest = route(i).indexOf(square(p, j)), other = route(j).indexOf(square(p, i));
                  if (dest >= 0 && other >= 0 && track(i, dest) && track(j, other)) {
                    int[] n = p.clone();
                    n[i] = dest;
                    n[j] = other;
                    add(a, p, n, "Swap " + hero(i) + " ↔ " + hero(j), List.of(i, j), null);
                  }
                }
          }
          case Q -> move(a, p, i, 12, false);
          case K -> {
            deploy(a, p, i);
            move(a, p, i, 13, true);
          }
        }
      else if (face == Face.FIVE && !friendlyToTurn(i) && exposed(p, i)) {
        int[] n = step(p, i, 5, false, true);
        if (n != null) add(a, p, n, "Control " + hero(i) + " +5", List.of(i), null);
      }
    }
    if (face == Face.TEN) {
      PlayerColor next =
          session.players().get((session.currentIndex() + 1) % session.players().size()).color();
      if (!allied(next, session.current().color()) && !skip.contains(next))
        a.add(
            new Action(
                "Disrupt " + next.label() + " (skip next turn)", List.of(), List.of(), next));
    }
    return List.copyOf(a);
  }

  private void deploy(List<Action> a, int[] p, int i) {
    if (p[i] != -1) return;
    int[] n = p.clone();
    String dest = route(i).get(0);
    if (blocked(p, i, dest)) return;
    n[i] = 0;
    add(a, p, n, "Deploy " + hero(i), List.of(i), null);
  }

  private void move(List<Action> a, int[] p, int i, int steps, boolean king) {
    int[] n = step(p, i, steps, king, false);
    if (n != null)
      add(
          a,
          p,
          n,
          hero(i) + (steps > 0 ? " +" : " ") + steps + (king ? " · Royal sweep" : ""),
          List.of(i),
          null);
  }

  private int[] step(int[] p, int i, int steps, boolean king, boolean controlled) {
    int from = p[i], to = from + steps;
    if (from < 0 || from >= route(i).size() - 1 || to < 0 || to >= route(i).size() || steps == 0)
      return null;
    if (steps < 0 && !track(i, from)) return null;
    if (controlled && (!track(i, from) || !track(i, to))) return null;
    int[] n = p.clone();
    int sign = Integer.signum(steps);
    for (int k = from + sign; ; k += sign) {
      String sq = route(i).get(k);
      if (blocked(n, i, sq) || (teams && king && alliedBlockade(n, i, sq))) return null;
      boolean capture = (k == to || king) && !session.board().isSafe(sq);
      if (capture)
        for (int j = 0; j < n.length; j++)
          if (j != i
              && track(j, n[j])
              && sq.equals(square(n, j))
              && (!friendly(i, j) || (!teams && king))) n[j] = -1;
      if (k == to) break;
    }
    n[i] = to;
    return n;
  }

  private int groupCount(int[] p, int i, String sq, boolean same) {
    int count = 0;
    for (int j = 0; j < p.length; j++)
      if (j != i && friendly(i, j) == same && track(j, p[j]) && sq.equals(square(p, j))) count++;
    return count;
  }

  private boolean alliedBlockade(int[] p, int i, String sq) {
    return groupCount(p, i, sq, true) >= 2;
  }

  private boolean blocked(int[] p, int i, String sq) {
    if (teams) return groupCount(p, i, sq, false) >= 2;
    for (PlayerColor c : PlayerColor.values())
      if (c != pieces.get(i).color()) {
        int count = 0;
        for (int j = 0; j < p.length; j++)
          if (pieces.get(j).color() == c && track(j, p[j]) && sq.equals(square(p, j))) count++;
        if (count >= 2) return true;
      }
    return false;
  }

  private boolean exposed(int[] p, int i) {
    return track(i, p[i])
        && !session.board().isSafe(square(p, i))
        && !alliedBlockadeIncludingSelf(p, i);
  }

  private boolean alliedBlockadeIncludingSelf(int[] p, int i) {
    return groupCount(p, i, square(p, i), true) >= 1;
  }

  private boolean track(int i, int at) {
    return at >= 0 && at < route(i).size() - session.board().home(pieces.get(i).color()).size();
  }

  private String square(int[] p, int i) {
    return p[i] < 0 ? "" : route(i).get(p[i]);
  }

  private List<String> route(int i) {
    return pieces.get(i).route(session.board());
  }

  private boolean own(int i) {
    return pieces.get(i).color() == session.current().color();
  }

  private String hero(int i) {
    Piece p = pieces.get(i);
    return p.color().label()
        + " "
        + List.of("Knight", "Wizard", "Archer", "Lancer").get(p.number());
  }

  private int index(String id) {
    for (int i = 0; i < pieces.size(); i++) if (pieces.get(i).id().equals(id)) return i;
    throw new IllegalArgumentException("Unknown hero");
  }

  private int[] snapshot() {
    return pieces.stream().mapToInt(Piece::pathIndex).toArray();
  }

  private void apply(int[] p) {
    for (int i = 0; i < p.length; i++) {
      if (p[i] == pieces.get(i).pathIndex()) continue;
      if (p[i] < 0) pieces.get(i).returnCastle();
      else pieces.get(i).place(session.board(), p[i]);
    }
  }

  private void add(
      List<Action> a, int[] p, int[] n, String label, List<Integer> moved, PlayerColor skip) {
    List<Leg> legs = new ArrayList<>();
    List<String> captured = new ArrayList<>();
    for (int i : moved) legs.add(new Leg(pieces.get(i).id(), p[i], n[i]));
    for (int i = 0; i < p.length; i++) if (p[i] >= 0 && n[i] < 0) captured.add(pieces.get(i).id());
    a.add(new Action(label, legs, captured, skip));
  }

  /**
   * Stable Easy-board match snapshot; pending legal moves are regenerated, never trusted from disk.
   */
  public Properties saveState() {

    Properties p = new Properties();
    p.setProperty("phase", session.phase().name());
    p.setProperty("turn", Integer.toString(session.turn()));
    p.setProperty("current", session.current().color().name());
    p.setProperty("face", face == null ? "" : face.name());
    p.setProperty("bonus", Boolean.toString(bonus));
    p.setProperty("sixes", Integer.toString(sixes));
    p.setProperty("skip", String.join(",", skip.stream().map(Enum::name).toList()));
    p.setProperty("stars", Boolean.toString(quizzes));
    int k = 0;
    for (Landing l : effects) p.setProperty("pending." + (k++), l.piece());
    for (Piece piece : pieces) p.setProperty(piece.id(), Integer.toString(piece.pathIndex()));
    return p;
  }

  public void restoreState(Properties p) {
    // Construct a fresh match first. No state from an older game survives restoration.
    if (session.turn() != 1 || session.phase() != GameSession.Phase.ROLL || face != null)
      throw new IllegalStateException("Restore into a new match");
    GameSession.Phase phase = GameSession.Phase.valueOf(p.getProperty("phase"));
    int turn = Integer.parseInt(p.getProperty("turn")),
        streak = Integer.parseInt(p.getProperty("sixes"));
    if (turn < 1 || streak < 0 || streak > 2) throw new IllegalArgumentException("Invalid turn");
    PlayerColor current = PlayerColor.valueOf(p.getProperty("current"));
    int seat = -1;
    for (int i = 0; i < session.players().size(); i++)
      if (session.players().get(i).color() == current) seat = i;
    if (seat < 0) throw new IllegalArgumentException("Invalid player");
    String fs = p.getProperty("face");
    Face f = fs.isEmpty() ? null : Face.valueOf(fs);
    String bs = p.getProperty("bonus");
    if (!"true".equals(bs) && !"false".equals(bs))
      throw new IllegalArgumentException("Invalid bonus");
    boolean b = Boolean.parseBoolean(bs);
    if (phase == GameSession.Phase.SELECT_PIECE && (f == null || b != (f == Face.SIX))
        || phase == GameSession.Phase.ROLL && b)
      throw new IllegalArgumentException("Invalid pending roll");
    EnumSet<PlayerColor> skipped = EnumSet.noneOf(PlayerColor.class);
    String sk = p.getProperty("skip");
    if (!sk.isEmpty())
      for (String v : sk.split(",")) {
        PlayerColor c = PlayerColor.valueOf(v);
        if (session.players().stream().noneMatch(x -> x.color() == c))
          throw new IllegalArgumentException("Invalid skipped player");
        skipped.add(c);
      }
    int[] positions = new int[pieces.size()];
    for (int i = 0; i < positions.length; i++) {
      positions[i] = Integer.parseInt(p.getProperty(pieces.get(i).id()));
      if (positions[i] < -1 || positions[i] >= route(i).size())
        throw new IllegalArgumentException("Invalid position");
    }
    apply(positions);
    session.currentPlayer(seat);
    session.turn(turn);
    face = f;
    bonus = b;
    sixes = streak;
    skip.addAll(skipped);
    if (checkWin()) {
      if (phase != GameSession.Phase.FINISHED) throw new IllegalArgumentException("Unexpected win");
      return;
    }
    if (phase == GameSession.Phase.FINISHED) throw new IllegalArgumentException("Missing winner");
    session.phase(phase);
    quizzes = Boolean.parseBoolean(p.getProperty("stars"));
    for (int k = 0; p.containsKey("pending." + k); k++) {
      Piece hero = pieces.get(index(p.getProperty("pending." + k)));
      String square = hero.squareId(session.board());
      if (!quizzes
          || phase != GameSession.Phase.SELECT_PIECE
          || k >= 2
          || !"star".equals(session.board().cell(square).symbol()))
        throw new IllegalArgumentException("Invalid pending question");
      effects.add(new Landing(hero.id(), square, "question"));
      resolving = true;
    }
    if (resolving) return;
    if (phase == GameSession.Phase.SELECT_PIECE) {
      legal = generate();
      for (Action a : legal) for (Leg l : a.legs()) session.mutableLegalMoves().add(l.piece());
    }
    session.record("Saved match restored.");
  }

  public Action bestAction() {
    return ranked(true);
  }

  /** All levels choose from the exact same plans as humans. Never consume gameplay RNG. */
  public Action choose(AiLevel level, Random decisions) {
    if (level == AiLevel.HUMAN || legal.isEmpty())
      throw new IllegalStateException("No computer action");
    if (level == AiLevel.EASY && decisions.nextInt(4) != 0)
      return legal.get(decisions.nextInt(legal.size()));
    return ranked(level == AiLevel.HARD);
  }

  private Action ranked(boolean tactical) {
    Action best = null;
    int highest = Integer.MIN_VALUE;
    for (Action a : legal) {
      int score = a.skip() == null ? 0 : 5;
      for (String id : a.captures()) score += friendlyToTurn(index(id)) ? -55 : 35;
      for (var leg : a.legs()) {
        int i = index(leg.piece());
        var path = route(i);
        int left = path.size() - 1 - leg.to();
        int gain = leg.from() < 0 ? 20 : leg.to() - leg.from();
        if (left == 0) gain += 130;
        else if (tactical) {
          String dest = path.get(leg.to());
          boolean safe = session.board().isSafe(dest);
          if (safe) gain += 7;
          if (left <= 13) gain += Math.min(9, 14 - left);
          if (!safe && track(i, leg.to())) {
            for (var opponent : pieces) {
              if (allied(opponent.color(), pieces.get(i).color())
                  || opponent.state() != Piece.State.TRACK
                  || a.captures().contains(opponent.id())) continue;
              int ahead = opponent.route(session.board()).indexOf(dest) - opponent.pathIndex();
              if (ahead > 0 && ahead <= 13 && ahead != 4) {
                gain -= 6;
                break;
              }
            }
          }
        }
        score += friendlyToTurn(i) ? gain : -gain;
      }
      if (score > highest) {
        highest = score;
        best = a;
      }
    }
    return best;
  }

  public String destination(Action a) {
    return a.legs().stream()
        .map(
            l ->
                hero(index(l.piece()))
                    + " → "
                    + (l.to() < 0 ? "Castle" : route(index(l.piece())).get(l.to())))
        .reduce((x, y) -> x + "; " + y)
        .orElse("Next opponent loses one turn");
  }
}
