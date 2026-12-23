package model;

import static model.D13GameTests.*;

import java.util.*;

public final class D13ManualTeamTests {
  public static void main(String[] args) {
    var colors = List.of(PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE);
    var names = List.of("Ali", "Omar", "Lina", "Maya");
    Random r = new Random(873);
    long rolls = 0;
    for (int j = 1; j < 4; j++) {
      Map<PlayerColor, Integer> m = new EnumMap<>(PlayerColor.class);
      for (int i = 0; i < 4; i++) m.put(colors.get(i), i == 0 || i == j ? 1 : 2);
      for (int k = 0; k < 20; k++) {
        var selected = new ArrayList<>(colors);
        Collections.shuffle(selected, r);
        var g = new D13Game(names, new Random(r.nextLong()), selected, m);
        for (int i = 0; i < 4; i++) {
          final int seat = i;
          ok(
              g.session().players().stream()
                  .anyMatch(
                      p -> p.color() == selected.get(seat) && p.name().equals(names.get(seat))),
              "Name/color stable");
          ok(
              !g.allied(
                  g.session().players().get(i).color(),
                  g.session().players().get((i + 1) % 4).color()),
              "Alternating teams");
        }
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
              if (a.skip() != null)
                ok(!g.allied(g.session().current().color(), a.skip()), "Enemy only skip");
              g.play(a);
              effects(g, r);
            }
          }
          for (var player : g.session().players())
            for (var q : player.pieces())
              ok(
                  q.pathIndex() >= -1 && q.pathIndex() < q.route(g.session().board()).size(),
                  "Route bounds");
          rolls++;
        }
        ok(g.finished(), "Manual match completes");
        ok(
            g.winners().size() == 2
                && g.allied(g.winners().get(0), g.winners().get(1))
                && g.teamProgress(g.teamOf(g.winners().get(0))) == 8,
            "Custom team wins together");
      }
    }
    var x =
        new D13Game(
            List.of("A", "B"),
            new Random(),
            List.of(PlayerColor.BLUE, PlayerColor.YELLOW),
            Map.of());
    ok(
        x.session().current().color() == PlayerColor.BLUE && !x.teamMode(),
        "Individual color choice");
    System.out.println(
        "Manual teams PASS: all 3 pairings, 60 completed matches, "
            + rolls
            + " rolls, "
            + checks
            + " assertions.");
  }
}
