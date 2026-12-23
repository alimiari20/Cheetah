package model;

import java.util.*;

public final class D13GameTests {
  static int checks;

  static void ok(boolean b, String m) {
    checks++;
    if (!b) throw new AssertionError(m);
  }

  static D13Game g() {
    return new D13Game(List.of("Red", "Green", "Yellow", "Blue"), new Random(7));
  }

  static Piece p(D13Game g, String id) {
    return g.session().findPiece(id);
  }

  static void place(D13Game g, String id, int at) {
    p(g, id).place(g.session().board(), at);
  }

  static void at(D13Game g, String id, String sq) {
    place(g, id, p(g, id).route(g.session().board()).indexOf(sq));
  }

  static D13Game.Action move(D13Game g, String id, int to) {
    return g.legal().stream()
        .filter(
            a ->
                a.legs().size() == 1
                    && a.legs().get(0).piece().equals(id)
                    && a.legs().get(0).to() == to)
        .findFirst()
        .orElseThrow();
  }

  static void reject(Runnable r) {
    try {
      r.run();
      throw new AssertionError("Expected rejection");
    } catch (IllegalArgumentException | IllegalStateException e) {
      checks++;
    }
  }

  static void effects(D13Game g, Random r) {
    while (g.resolving()) {
      if (g.nextEffect().type().equals("question")) g.answer(r.nextBoolean(), 1);
      else g.surprise(SurpriseOutcome.draw(r));
    }
  }

  static void targeted() {
    for (var f : D13Game.Face.values()) {
      D13Game x = g();
      x.roll(f);
      ok(
          x.legal().stream().anyMatch(a -> a.legs().stream().anyMatch(l -> l.from() < 0))
              == (f == D13Game.Face.A || f == D13Game.Face.SIX || f == D13Game.Face.K),
          "Deploy only A 6 K");
      reject(() -> x.roll(f));
    }
    D13Game x = g();
    x.roll(D13Game.Face.SIX);
    x.play(move(x, "red-0", 0));
    ok(x.session().currentIndex() == 0, "Bonus");
    x.roll(D13Game.Face.SIX);
    x.play(move(x, "red-1", 0));
    x.roll(D13Game.Face.SIX);
    ok(x.session().currentIndex() == 1, "Third six canceled");
    x = g();
    place(x, "red-0", 2);
    x.roll(D13Game.Face.FOUR);
    ok(x.legal().isEmpty(), "Reverse underflow rejected");
    x.pass();
    ok(x.session().currentIndex() == 1, "Pass");
    x = g();
    place(x, "red-0", 8);
    x.roll(D13Game.Face.FOUR);
    x.play(move(x, "red-0", 4));
    ok(p(x, "red-0").pathIndex() == 4, "Reverse");
    x = g();
    place(x, "red-0", 1);
    place(x, "red-1", 6);
    x.roll(D13Game.Face.SEVEN);
    var split =
        x.legal().stream()
            .filter(a -> a.legs().size() == 2 && a.legs().get(0).to() - a.legs().get(0).from() == 3)
            .findFirst()
            .orElseThrow();
    ok(split.legs().stream().mapToInt(l -> l.to() - l.from()).sum() == 7, "Split sum");
    x.play(split);
    ok(
        p(x, split.legs().get(1).piece()).pathIndex() == split.legs().get(1).to(),
        "Both split legs");
    x = g();
    at(x, "red-0", "R9-C4");
    at(x, "green-0", "R7-C6");
    x.roll(D13Game.Face.J);
    var swap = x.legal().stream().filter(a -> a.legs().size() == 2).findFirst().orElseThrow();
    x.play(swap);
    ok(
        p(x, "red-0").squareId(x.session().board()).equals("R7-C6")
            && p(x, "green-0").squareId(x.session().board()).equals("R9-C4"),
        "Actual board swap");
    x = g();
    place(x, "red-0", 0);
    at(x, "green-0", "R7-C6");
    x.roll(D13Game.Face.J);
    ok(x.legal().isEmpty(), "Protected start");
    x = g();
    at(x, "green-0", "R7-C6");
    at(x, "green-1", "R7-C6");
    x.roll(D13Game.Face.FIVE);
    ok(x.legal().isEmpty(), "Protected blockade control");
    x = g();
    place(x, "red-0", 3);
    String sq = p(x, "red-0").route(x.session().board()).get(6);
    at(x, "green-0", sq);
    at(x, "green-1", sq);
    x.roll(D13Game.Face.K);
    ok(x.legal().stream().noneMatch(a -> a.involves("red-0")), "King blockade");
    x = g();
    place(x, "red-0", 4);
    place(x, "red-1", 7);
    at(x, "green-0", "R9-C5");
    x.roll(D13Game.Face.K);
    var king = x.legal().stream().filter(a -> a.involves("red-0")).findFirst().orElseThrow();
    ok(
        king.captures().contains("green-0") && king.captures().contains("red-1"),
        "King captures exposed enemy and own");
    x.play(king);
    ok(p(x, "green-0").pathIndex() == -1 && p(x, "red-1").pathIndex() == -1, "Captured returned");
    x = g();
    int end = p(x, "red-0").route(x.session().board()).size() - 1;
    for (int i = 0; i < 3; i++) place(x, "red-" + i, end);
    place(x, "red-3", end - 2);
    x.roll(D13Game.Face.THREE);
    ok(x.legal().isEmpty(), "Exact finish rejects overshoot");
    x = g();
    for (int i = 0; i < 3; i++) place(x, "red-" + i, end);
    place(x, "red-3", end - 2);
    x.roll(D13Game.Face.TWO);
    x.play(move(x, "red-3", end));
    ok(x.finished(), "Win");
    x = g();
    x.roll(D13Game.Face.TEN);
    x.play(x.legal().stream().filter(a -> a.skip() != null).findFirst().orElseThrow());
    ok(x.session().currentIndex() == 2, "Disrupt");
    D13Game y = g();
    y.roll(D13Game.Face.A);
    reject(
        () ->
            y.play(
                new D13Game.Action(
                    "fake", List.of(new D13Game.Leg("red-0", -1, 10)), List.of(), null)));
    ok(p(y, "red-0").state() == Piece.State.CASTLE, "Rejected action atomic");
  }

  public static void main(String[] args) {
    targeted();
    Random r = new Random(1234);
    long rolls = 0;
    int games = 0;
    for (int n = 2; n <= 4; n++)
      for (int k = 0; k < 100; k++) {
        D13Game x =
            new D13Game(List.of("A", "B", "C", "D").subList(0, n), new Random(r.nextLong()));
        int count = 0;
        while (!x.finished() && count++ < 15000) {
          x.roll();
          if (x.session().phase() == GameSession.Phase.SELECT_PIECE) {
            if (x.legal().isEmpty()) x.pass();
            else x.play(x.bestAction());
            effects(x, r);
          }
          for (Player player : x.session().players())
            for (Piece q : player.pieces()) {
              ok(
                  q.pathIndex() >= -1 && q.pathIndex() < q.route(x.session().board()).size(),
                  "Route index");
              ok((q.pathIndex() < 0) == (q.state() == Piece.State.CASTLE), "Castle invariant");
            }
          rolls++;
        }
        ok(x.finished(), "Simulation completes n=" + n + " seed=" + k);
        games++;
      }
    System.out.println(
        "D13 PASS: "
            + games
            + " completed matches, "
            + rolls
            + " rolls, "
            + checks
            + " assertions.");
  }
}
