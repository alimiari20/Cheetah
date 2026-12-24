import database.*;
import java.nio.file.*;
import java.util.*;
import model.*;

/**
 * Input is a disposable copy of the completed walkthrough profile. Each prefix gets a new database.
 */
public class RestartProbe {
  public static void main(String[] args) throws Exception {
    var db = new DatabaseManager(Path.of(args[0]));
    var frames =
        MatchStore.teams(db, true, MatchStore.teams(db, true, null).get(0).getProperty("id"));
    Map<String, Integer> cuts = new LinkedHashMap<>();
    cuts.put("initial", 0);
    cuts.put("roll", 1);
    for (int i = 0; i < frames.size(); i++) {
      var p = frames.get(i);
      var m = TeamMatch.restore(p);
      if (!m.game.legal().isEmpty()) cuts.putIfAbsent("confirm", i);
      if (m.game.legal().stream().anyMatch(a -> a.legs().size() > 1))
        cuts.putIfAbsent("special", i);
      if (m.pending != null) cuts.putIfAbsent("question", i);
      if (p.containsKey("answer.id")) cuts.putIfAbsent("answer", i);
      if (m.controls.get(m.game.session().current().color()).automated())
        cuts.putIfAbsent("computer", i);
      if (p.stringPropertyNames().stream().anyMatch(k -> k.startsWith("replacement.")))
        cuts.putIfAbsent("change", i);
      if (m.game.finished()) cuts.put("victory", i);
    }
    if (cuts.size() != 9) throw new AssertionError(cuts);
    if (args.length == 1) {
      Path dir = Files.createTempDirectory("team-prefix-");
      for (var cut : cuts.entrySet()) {
        var target = new DatabaseManager(dir.resolve(cut.getKey()));
        for (int i = 0; i <= cut.getValue(); i++) TeamMatch.save(target, frames.get(i));
      }
      int exit =
          new ProcessBuilder(
                  Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                  "-cp",
                  System.getProperty("java.class.path"),
                  "RestartProbe",
                  args[0],
                  dir.toString())
              .inheritIO()
              .start()
              .waitFor();
      if (exit != 0) throw new AssertionError(exit);
    } else {
      for (var cut : cuts.entrySet()) {
        var reopened = new DatabaseManager(Path.of(args[1], cut.getKey()));
        var expected = frames.get(cut.getValue());
        var rows = MatchStore.teams(reopened, expected.containsKey("winner"), null);
        if (!rows.equals(List.of(expected))) throw new AssertionError(cut);
        var m = TeamMatch.restore(rows.get(0));
        if (!m.game.legal().equals(TeamMatch.restore(expected).game.legal()))
          throw new AssertionError(cut);
        if (expected.containsKey("answer.id") && m.pending == null) {
          try {
            m.answer(0);
            throw new AssertionError(cut);
          } catch (IllegalStateException ok) {
          }
        }
        System.out.println(cut.getKey() + " exact revision " + (cut.getValue() + 1));
      }
    }
  }
}
