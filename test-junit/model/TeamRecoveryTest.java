package model;

import static org.junit.Assert.*;

import database.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class TeamRecoveryTest {
  @Rule public TemporaryFolder folder = new TemporaryFolder();

  @Test
  public void rollbackRecoveryAndReplacementKeepTheSamePendingRoll() throws Exception {
    var dir = folder.newFolder().toPath();
    var db = new DatabaseManager(dir);
    var match = TeamPersistenceTest.fresh();
    var bank = new QuestionBank(new Random(123));
    match.game.roll(D13Game.Face.A);
    var first = match.frame("Ace", bank);
    TeamMatch.save(db, first);
    var controls = new EnumMap<>(match.controls);
    controls.put(PlayerColor.RED, AiLevel.HUMAN);
    match.replace(controls);
    var next = match.frame("Take over", bank);
    db.transaction(
        c -> {
          try (var s = c.createStatement()) {
            s.execute(
                "CREATE TRIGGER stop_write BEFORE INSERT ON team_frames BEGIN SELECT"
                    + " RAISE(ABORT,'interrupt'); END");
          }
          return null;
        });
    assertThrows(DatabaseException.class, () -> TeamMatch.save(db, next));
    assertEquals(first, MatchStore.teams(db, false, null).get(0));
    db.transaction(
        c -> {
          try (var s = c.createStatement()) {
            s.execute("DROP TRIGGER stop_write");
            s.execute("UPDATE mode_versions SET version=1");
            s.execute("DROP VIEW completed_matches");
          }
          return null;
        });
    var upgraded = new DatabaseManager(dir);
    TeamMatch.save(upgraded, next);
    upgraded.transaction(
        c -> {
          try (var s = c.createStatement()) {
            s.execute("UPDATE match_checkpoints SET state=x'00'");
            try (var r = s.executeQuery("SELECT count(*) FROM completed_matches")) {
              assertTrue(r.next());
              assertEquals(0, r.getInt(1));
            }
          }
          return null;
        });
    var resumed = TeamMatch.restore(MatchStore.teams(upgraded, false, null).get(0));
    assertEquals(AiLevel.HUMAN, resumed.controls.get(PlayerColor.RED));
    assertEquals(match.game.legal(), resumed.game.legal());
    assertEquals(match.game.saveState(), resumed.game.saveState());
    assertEquals(match.membership, resumed.membership);
    assertEquals(match.names, resumed.names);
    assertThrows(DatabaseException.class, () -> TeamMatch.save(upgraded, next));
    upgraded.transaction(
        c -> {
          try (var s = c.createStatement()) {
            s.execute("UPDATE team_frames SET state=x'00' WHERE revision=2");
          }
          return null;
        });
    assertThrows(DatabaseException.class, () -> MatchStore.teams(upgraded, false, null));
  }
}
