package model;

import static org.junit.Assert.*;

import database.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

/** Unified statistics must agree with persisted team frames and never join seats by name. */
public class MatchStatisticsTest {
  @Rule public TemporaryFolder folder = new TemporaryFolder();

  /** Plays one complete match, saving every frame, and returns the final frame. */
  private static Properties play(DatabaseManager db, QuestionBank bank, long seed)
      throws java.io.IOException {
    var match = TeamPersistenceTest.fresh();
    var state = match.frame("Start", bank);
    TeamMatch.save(db, state);
    Random dice = new Random(seed);
    int answers = 0;
    for (int frames = 1; !match.game.finished() && frames < 4000; frames++) {
      var g = match.game;
      String event;
      if (g.resolving()) {
        var q = match.pending;
        event = match.answer(answers++ % 3 == 0 ? (q.correctIndex() + 1) % 4 : q.correctIndex());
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
      state = match.frame(event, bank);
      TeamMatch.save(db, state);
    }
    assertTrue("match must finish", match.game.finished());
    return state;
  }

  @Test
  public void teamStatisticsMatchFramesAndKeepSameNamesApart() throws Exception {
    var path = folder.newFolder().toPath();
    DatabaseManager.start(path);
    var repository = new QuestionRepository(path.resolve("questions.xlsx"));
    var bank = new QuestionBank(new Random(3), repository.list(), new Random(5));
    var db = DatabaseManager.forFile(repository.workbookPath());
    var first = play(db, bank, 11);
    var second = play(db, bank, 29);
    var history = new HistoryRepository(path.resolve("history.csv"));

    var stats = MatchStatistics.load(history, false, true);
    assertEquals(2, stats.games());
    assertEquals(8, stats.seats().size());
    long expected =
        (Long.parseLong(first.getProperty("elapsed")) + Long.parseLong(second.getProperty("elapsed")))
            / 2;
    assertEquals(expected, stats.averageMillis());

    // Same display names in both matches; each seat keeps its own match identity.
    var ids = new HashSet<String>();
    for (var s : stats.seats()) ids.add(s.id() + "#" + s.seat());
    assertEquals(8, ids.size());
    assertEquals(2, stats.seats().stream().map(MatchStatistics.Seat::id).distinct().count());

    for (var final_ : List.of(first, second)) {
      var seats = MatchStatistics.team(final_);
      int winner = Integer.parseInt(final_.getProperty("winner"));
      // Both teammates share the team result; no individual ranking is invented.
      assertEquals(2, seats.stream().filter(MatchStatistics.Seat::won).count());
      assertTrue(seats.stream().filter(MatchStatistics.Seat::won).allMatch(s -> s.team() == winner));
      assertEquals(8, seats.stream().filter(s -> s.team() == winner).mapToLong(s -> s.home()).sum());
      for (var s : seats) {
        assertTrue(s.right() >= 0 && s.wrong() >= 0 && s.captures() >= 0);
        assertTrue(s.home() >= 0 && s.home() <= 4);
      }
      // Totals agree with the persisted per-frame transitions.
      var frames = MatchStore.teams(db, true, final_.getProperty("id"));
      long captures = 0, answered = 0, right = 0;
      for (var f : frames) {
        for (String key : new String[] {"action.captures", "answer.captures"}) {
          String list = f.getProperty(key, "");
          if (!list.isEmpty()) captures += list.split(",").length;
        }
        if (f.containsKey("answer.id")) {
          answered++;
          if (f.getProperty("answer.selected").equals(f.getProperty("answer.correct"))) right++;
        }
      }
      assertEquals(captures, seats.stream().mapToLong(MatchStatistics.Seat::captures).sum());
      assertEquals(
          answered, seats.stream().mapToLong(s -> s.right() + s.wrong()).sum());
      assertEquals(right, seats.stream().mapToLong(MatchStatistics.Seat::right).sum());
    }

    // The regular-only filter sees no team rows, and the all-games filter adds nothing extra.
    assertEquals(0, MatchStatistics.load(history, true, false).games());
    assertEquals(2, MatchStatistics.load(history, true, true).games());
  }
}
