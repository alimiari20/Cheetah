package model;

import static model.D13GameTests.*;

import java.util.*;

public final class D13TeamTests {
  static D13Game team() {
    return new D13Game(List.of("Red", "Green", "Yellow", "Blue"), new Random(9), true);
  }

  static int end(D13Game g, String id) {
    return p(g, id).route(g.session().board()).size() - 1;
  }

  static void finish(D13Game g, String color) {
    for (int i = 0; i < 4; i++) place(g, color + "-" + i, end(g, color + "-" + i));
  }

  static void targeted() {
    reject(() -> new D13Game(List.of("A", "B"), new Random(), true));
    D13Game x = team();
    ok(
        x.allied(PlayerColor.RED, PlayerColor.YELLOW)
            && x.allied(PlayerColor.GREEN, PlayerColor.BLUE)
            && !x.allied(PlayerColor.RED, PlayerColor.GREEN),
        "Opposite partnerships");
    for (int i = 0; i < 3; i++) place(x, "red-" + i, end(x, "red-" + i));
    place(x, "red-3", end(x, "red-3") - 2);
    x.roll(D13Game.Face.TWO);
    x.play(move(x, "red-3", end(x, "red-3")));
    ok(!x.finished() && x.teamProgress(1) == 4, "Four does not win team match");
    x = team();
    finish(x, "red");
    place(x, "yellow-0", 3);
    x.roll(D13Game.Face.TWO);
    ok(x.helpingPartner(), "Finished partner assists");
    x.play(move(x, "yellow-0", 5));
    ok(p(x, "yellow-0").pathIndex() == 5, "Normal partner control after finishing");
    x = team();
    finish(x, "red");
    for (int i = 0; i < 3; i++) place(x, "yellow-" + i, end(x, "yellow-" + i));
    place(x, "yellow-3", end(x, "yellow-3") - 2);
    x.roll(D13Game.Face.TWO);
    x.play(move(x, "yellow-3", end(x, "yellow-3")));
    ok(
        x.finished()
            && x.winners().equals(List.of(PlayerColor.RED, PlayerColor.YELLOW))
            && x.teamProgress(1) == 8,
        "Team victory both partners");
    x = team();
    place(x, "red-0", 1);
    place(x, "yellow-0", 6);
    x.roll(D13Game.Face.SEVEN);
    var split =
        x.legal().stream()
            .filter(
                a ->
                    a.involves("red-0")
                        && a.involves("yellow-0")
                        && a.legs().get(0).piece().equals("red-0")
                        && a.legs().get(0).to() - a.legs().get(0).from() == 3)
            .findFirst()
            .orElseThrow();
    x.play(split);
    ok(
        p(x, "red-0").pathIndex() == 4 && p(x, "yellow-0").pathIndex() == 10,
        "Cross-team split 3+4");
    x = team();
    place(x, "yellow-0", 3);
    x.roll(D13Game.Face.FIVE);
    x.play(move(x, "yellow-0", 8));
    ok(p(x, "yellow-0").pathIndex() == 8, "Five assists partner before finishing");
    x = team();
    at(x, "red-0", "R9-C4");
    at(x, "yellow-0", "R7-C6");
    x.roll(D13Game.Face.J);
    var swap =
        x.legal().stream()
            .filter(a -> a.involves("red-0") && a.involves("yellow-0"))
            .findFirst()
            .orElseThrow();
    x.play(swap);
    ok(
        p(x, "red-0").squareId(x.session().board()).equals("R7-C6")
            && p(x, "yellow-0").squareId(x.session().board()).equals("R9-C4"),
        "Jack partner swap");
    x = team();
    place(x, "red-0", 4);
    place(x, "red-1", 7);
    String allySq = p(x, "red-0").route(x.session().board()).get(8);
    at(x, "yellow-0", allySq);
    at(x, "green-0", "R9-C5");
    x.roll(D13Game.Face.K);
    var king = x.legal().stream().filter(a -> a.involves("red-0")).findFirst().orElseThrow();
    ok(
        king.captures().contains("green-0")
            && !king.captures().contains("red-1")
            && !king.captures().contains("yellow-0"),
        "King protects all allied heroes");
    x.play(king);
    ok(p(x, "yellow-0").pathIndex() >= 0 && p(x, "red-1").pathIndex() == 7, "No friendly fire");
    x = team();
    place(x, "red-0", 3);
    String block = p(x, "red-0").route(x.session().board()).get(6);
    at(x, "green-0", block);
    at(x, "blue-0", block);
    x.roll(D13Game.Face.K);
    ok(
        x.legal().stream().noneMatch(a -> a.involves("red-0")),
        "Mixed enemy blockade prevents royal sweep");
    x = team();
    at(x, "green-0", "R7-C6");
    at(x, "blue-0", "R7-C6");
    x.roll(D13Game.Face.FIVE);
    ok(
        x.legal().stream().noneMatch(a -> a.involves("green-0") || a.involves("blue-0")),
        "Mixed blockade cannot be controlled");
    x = team();
    x.roll(D13Game.Face.TEN);
    var skip = x.legal().stream().filter(a -> a.skip() != null).findFirst().orElseThrow();
    ok(skip.skip() == PlayerColor.GREEN, "Disrupt enemy only");
    x.play(skip);
    ok(x.session().current().color() == PlayerColor.YELLOW, "Partner remains in turn order");
    x = team();
    place(x, "red-0", 3);
    place(x, "yellow-0", 5);
    x.roll(D13Game.Face.TWO);
    ok(
        x.legal().stream().noneMatch(a -> a.involves("yellow-0")),
        "Ordinary turns not shared before finishing");
  }

  public static void main(String[] args) {
    targeted();
    long rolls = 0;
    Random r = new Random(88);
    for (int i = 0; i < 120; i++) {
      D13Game g = new D13Game(List.of("A", "B", "C", "D"), new Random(r.nextLong()), true);
      int n = 0;
      while (!g.finished() && n++ < 15000) {
        g.roll();
        if (g.session().phase() == GameSession.Phase.SELECT_PIECE) {
          if (g.legal().isEmpty()) g.pass();
          else {
            var a = g.bestAction();
            for (var l : a.legs())
              for (String id : a.captures())
                ok(!g.allied(p(g, l.piece()).color(), p(g, id).color()), "No allied capture");
            g.play(a);
            effects(g, r);
          }
        }
        for (Player player : g.session().players())
          for (Piece q : player.pieces()) {
            ok(
                q.pathIndex() >= -1 && q.pathIndex() < q.route(g.session().board()).size(),
                "Route invariant");
            ok((q.pathIndex() < 0) == (q.state() == Piece.State.CASTLE), "Castle invariant");
          }
        rolls++;
      }
      ok(g.finished(), "Team simulation completes " + i);
      ok(
          g.winners().size() == 2 && g.teamProgress(g.teamOf(g.winners().get(0))) == 8,
          "Exactly two allied winners and eight home");
    }
    System.out.println(
        "D13 TEAM PASS: 120 matches, " + rolls + " rolls, " + checks + " assertions.");
  }
}
