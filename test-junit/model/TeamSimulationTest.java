package model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

public class TeamSimulationTest {
  @Test
  public void seededTeamGames() {
    var levels = List.of(AiLevel.EASY, AiLevel.MEDIUM, AiLevel.HARD);
    var faces = EnumSet.noneOf(D13Game.Face.class);
    int rolls = 0, answers = 0, actions = 0, controlledCaptures = 0;
    for (int trial = 0; trial < 1000; trial++) {
      long seed = 130000L + trial;
      var decisions = new Random(seed * 17);
      var colors = new ArrayList<>(List.of(PlayerColor.values()));
      Collections.shuffle(colors, decisions);
      var teams = new EnumMap<PlayerColor, Integer>(PlayerColor.class);
      for (int i = 0; i < 4; i++) teams.put(colors.get(i), i == 0 || i == 1 + trial % 3 ? 1 : 2);
      var game = new D13Game(List.of("A", "B", "C", "D"), new Random(seed), colors, teams);
      game.enableStarQuestions();
      var session = game.session();
      int config = (trial / 3) % 4;
      for (int turn = 0; !game.finished() && turn < 10000; turn++) {
        assertEquals(GameSession.Phase.ROLL, session.phase());
        var actor = session.current().color();
        var level = levels.get(config == 3 ? session.currentIndex() % 3 : config);
        game.roll();
        rolls++;
        faces.add(game.face());
        if (session.phase() == GameSession.Phase.SELECT_PIECE) {
          if (game.legal().isEmpty()) game.pass();
          else {
            var action = game.choose(level, decisions);
            actions++;
            assertTrue(game.legal().contains(action));
            if (action.skip() != null) assertFalse(game.allied(actor, action.skip()));
            for (var leg : action.legs()) {
              var mover = session.findPiece(leg.piece());
              assertEquals(mover.pathIndex(), leg.from());
              for (var captured : action.captures()) {
                var victim = session.findPiece(captured);
                assertFalse(game.allied(mover.color(), victim.color()));
                if (game.allied(actor, victim.color())) {
                  assertEquals(D13Game.Face.FIVE, game.face());
                  controlledCaptures++;
                }
              }
            }
            game.play(action);
            for (var leg : action.legs())
              assertEquals(leg.to(), session.findPiece(leg.piece()).pathIndex());
            for (String id : action.captures()) assertEquals(-1, session.findPiece(id).pathIndex());
            while (game.resolving()) {
              assertEquals("question", game.nextEffect().type());
              game.answer(decisions.nextBoolean(), 1);
              answers++;
            }
          }
        }
        int[] home = new int[3];
        for (var player : session.players())
          for (var piece : player.pieces()) {
            assertTrue(
                piece.pathIndex() >= -1 && piece.pathIndex() < piece.route(session.board()).size());
            if (piece.state() == Piece.State.FINISHED) home[game.teamOf(player.color())]++;
          }
        assertEquals(home[1] == 8 || home[2] == 8, game.finished());
        assertTrue(game.legal().isEmpty());
      }
      assertTrue(game.finished(), "seed " + seed);
      assertEquals(2, game.winners().size());
      assertTrue(game.allied(game.winners().get(0), game.winners().get(1)));
      assertEquals(8, game.teamProgress(game.teamOf(game.winners().get(0))));
    }
    assertEquals(13, faces.size());
    assertTrue(controlledCaptures > 0);
    System.out.printf(
        "1000 matches, %d rolls, %d actions, %d answers, %d controlled captures of rolling team%n",
        rolls, actions, answers, controlledCaptures);
  }
}
