package model;

import static org.junit.jupiter.api.Assertions.*;

import database.*;
import java.util.*;
import org.junit.jupiter.api.*;

public class TeamPersistenceTest {
  @org.junit.jupiter.api.io.TempDir java.nio.file.Path folder;

  static TeamMatch fresh() {
    var ai = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
    for (var c : PlayerColor.values()) ai.put(c, AiLevel.HARD);
    return new TeamMatch(
        List.of("A", "B", "C", "D"), List.of(PlayerColor.values()), D13Game.defaultTeams(), ai);
  }

  @Test
  public void previousProfileUpgradesInPlace() throws Exception {
    var path = folder;
    var db = new DatabaseManager(path);
    db.transaction(
        c -> {
          try (var s = c.createStatement()) {
            s.execute("INSERT INTO games VALUES(7,'today','Easy',80)");
            s.execute("DROP TABLE team_frames");
            s.execute("DROP TABLE team_matches");
            s.execute("DROP TABLE mode_versions");
          }
          return null;
        });
    var upgraded = new DatabaseManager(path);
    assertEquals(7, upgraded.highestGameId());
    assertTrue(MatchStore.teams(upgraded, false, null).isEmpty());
  }

  @Test
  public void checkpointQuestionReplayVictoryAndRestore() throws Exception {
    var path = folder;
    DatabaseManager.start(path);
    var repository = new QuestionRepository(path.resolve("questions.xlsx"));
    var bank = new QuestionBank(new Random(1), repository.list(), new Random(7));
    var db = DatabaseManager.forFile(repository.workbookPath());
    assertEquals(bank.all().size(), QuestionStore.load(db).questions().size());
    var match = fresh();
    var initial = match.frame("Start", bank);
    TeamMatch.save(db, initial);
    assertThrows(DatabaseException.class, () -> TeamMatch.save(db, initial));
    Random dice = new Random(824);
    int answers = 0, frames = 1;
    while (!match.game.finished() && frames < 3000) {
      var g = match.game;
      String event;
      if (g.resolving()) {
        var saved = MatchStore.teams(db, false, null).get(0);
        var q = match.pending;
        match = TeamMatch.restore(saved);
        assertEquals(q, match.pending);
        event = match.answer(answers++ % 2 == 0 ? q.correctIndex() : (q.correctIndex() + 1) % 4);
        assertNull(match.pending);
        TeamMatch answered = match;
        assertThrows(IllegalStateException.class, () -> answered.answer(0));
      } else if (g.session().phase() == GameSession.Phase.ROLL) {
        g.roll(D13Game.Face.values()[dice.nextInt(13)]);
        event = g.face().name();
      } else if (g.legal().isEmpty()) {
        event = "pass";
        g.pass();
      } else {
        var a = g.bestAction();
        match.play(a);
        event = a.toString();
      }
      var state = match.frame(event, bank);
      TeamMatch.save(db, state);
      frames++;
      var copy = TeamMatch.restore(state);
      assertEquals(match.game.legal(), copy.game.legal());
      assertEquals(match.game.saveState(), copy.game.saveState());
      if (frames == 3 || match.game.finished())
        assertThrows(DatabaseException.class, () -> TeamMatch.save(db, state));
    }
    assertTrue(answers >= 2);
    assertEquals(2, match.game.winners().size());
    assertTrue(MatchStore.teams(db, false, null).isEmpty());
    var backup = DatabaseBackup.create(db);
    java.nio.file.Files.move(path.resolve("cheetah.db"), path.resolve("original.db"));
    DatabaseBackup.restore(backup, path);
    var restored = new DatabaseManager(path);
    var rows = MatchStore.teams(restored, true, null);
    assertEquals(1, rows.size());
    assertEquals(frames, MatchStore.teams(restored, true, initial.getProperty("id")).size());
    assertEquals(match.game.winners(), TeamMatch.restore(rows.get(0)).game.winners());
    assertTrue(MatchStore.history(restored).isEmpty());
  }

  @Test
  void teamNamesSurviveSavingAndOlderMatchesOpenWithoutThem() {
    var colors = List.of(PlayerColor.values());
    var controls = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
    for (var color : colors) controls.put(color, AiLevel.HUMAN);
    var names = List.of("Maya", "Omar", "Adam", "Noa");
    var named = new TeamMatch(names, colors, D13Game.defaultTeams(), controls, List.of("Tigers", ""));
    var saved = named.frame("Start", new QuestionBank(new Random(1)));
    assertEquals(List.of("Tigers", ""), TeamMatch.restore(saved).teamNames);
    saved.remove("title1");
    assertEquals(List.of("", ""), TeamMatch.restore(saved).teamNames);
  }
}
