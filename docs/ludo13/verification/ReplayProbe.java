import database.*;
import java.nio.file.*;
import java.util.*;
import model.*;

/** Use a disposable copy of a test profile containing one finished team match. */
public class ReplayProbe {
  public static void main(String[] args) throws Exception {
    var db = new DatabaseManager(Path.of(args[0]));
    var id = MatchStore.teams(db, true, null).get(0).getProperty("id");
    var frames = MatchStore.teams(db, true, id);
    var times = new long[7];
    var decisions = new ArrayList<Long>();
    for (int k = 0; k < times.length; k++) {
      long sum = 0, start = System.nanoTime();
      for (var p : frames) {
        var m = TeamMatch.restore(p);
        sum += m.game.session().turn() + m.game.legal().size();
      }
      times[k] = System.nanoTime() - start;
      System.out.println(frames.size() + " " + sum + " " + times[k] / 1e6);
    }
    var random = new Random(42);
    for (var p : frames) {
      var g = TeamMatch.restore(p).game;
      if (g.legal().isEmpty()) continue;
      long start = System.nanoTime();
      var action = g.choose(AiLevel.HARD, random);
      decisions.add(System.nanoTime() - start);
      if (!g.legal().contains(action)) throw new AssertionError();
    }
    Collections.sort(decisions);
    Arrays.sort(times);
    System.out.printf(
        Locale.ROOT,
        "Median %.3f ms, %d hard AI choices, p95 %.3f ms%n",
        times[3] / 1e6,
        decisions.size(),
        decisions.get((decisions.size() * 95 - 1) / 100) / 1e6);
  }
}
