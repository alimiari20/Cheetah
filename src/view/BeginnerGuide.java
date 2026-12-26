package view;

import java.util.*;
import model.*;

/** Converts only already-legal model actions into plain, concrete instructions. */
final class BeginnerGuide {
  private static final List<String> HEROES = List.of("Knight", "Wizard", "Archer", "Lancer");

  private BeginnerGuide() {}

  static String hero(D13Game game, String id) {
    Piece p = game.session().findPiece(id);
    return Messages.get(p.color().label())
        + " "
        + (Messages.isHebrew() ? List.of("אביר", "קוסם", "קשת", "רומח") : HEROES).get(p.number());
  }

  static String action(D13Game game, D13Game.Action a) {
    if (Messages.isHebrew()) {
      if (a.skip() != null) return "דילוג על " + Messages.get(a.skip().label());
      if (game.face() == D13Game.Face.J)
        return "החלפה בין "
            + hero(game, a.legs().get(0).piece())
            + " לבין "
            + hero(game, a.legs().get(1).piece());
      return a.legs().stream()
          .map(
              l ->
                  hero(game, l.piece())
                      + (l.from() < 0
                          ? " יוצא מהטירה"
                          : " · "
                              + Math.abs(l.to() - l.from())
                              + (l.to() < l.from() ? " אחורה" : " קדימה")))
          .collect(java.util.stream.Collectors.joining("\n+ "));
    }
    if (a.skip() != null) return a.skip().label() + " misses their next turn";
    var legs = a.legs();
    if (game.face() == D13Game.Face.J && legs.size() == 2)
      return "Swap " + hero(game, legs.get(0).piece()) + " and " + hero(game, legs.get(1).piece());
    List<String> parts = new ArrayList<>();
    for (var l : legs) {
      String name = hero(game, l.piece());
      if (l.from() < 0) parts.add("Move " + name + " out of the castle");
      else {
        int n = l.to() - l.from();
        boolean home =
            l.to() == game.session().findPiece(l.piece()).route(game.session().board()).size() - 1;
        parts.add(
            name
                + ": "
                + Math.abs(n)
                + (Math.abs(n) == 1 ? " step" : " steps")
                + (n < 0 ? " back" : " forward")
                + (home ? " to HOME" : ""));
      }
    }
    return String.join("\n+ ", parts)
        + (a.captures().isEmpty()
            ? ""
            : " · Send "
                + a.captures().size()
                + " opposing hero"
                + (a.captures().size() == 1 ? "" : "es")
                + " back");
  }

  static boolean humanMustPass(D13Game game, boolean computer) {
    return !computer
        && !game.resolving()
        && game.session().phase() == GameSession.Phase.SELECT_PIECE
        && game.legal().isEmpty();
  }

  static String confirmLabel(D13Game.Action a) {
    return a.skip() != null
        ? "Skip next opponent"
        : a.legs().size() > 1 ? "Move selected heroes" : "Move selected hero";
  }

  static String partner(D13Game game) {
    Player current = game.session().current();
    return game.session().players().stream()
        .filter(p -> p != current && game.allied(current.color(), p.color()))
        .map(p -> p.name() + " (" + Messages.get(p.color().label()) + ")")
        .findFirst()
        .orElse("");
  }

  /** Every square that this hero reaches in one of these moves. */
  static List<String> destinations(D13Game game, List<D13Game.Action> moves, String hero) {
    return moves.stream()
        .flatMap(a -> destinations(game, a.legs().stream().filter(l -> l.piece().equals(hero)).toList()).stream())
        .distinct()
        .toList();
  }

  static List<String> destinations(D13Game game, D13Game.Action a) {
    return destinations(game, a.legs());
  }

  private static List<String> destinations(D13Game game, List<D13Game.Leg> legs) {
    return legs.stream()
        .filter(l -> l.to() >= 0)
        .map(l -> game.session().findPiece(l.piece()).route(game.session().board()).get(l.to()))
        .toList();
  }
}
