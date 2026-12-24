import database.*;
import java.nio.file.*;
import java.util.*;
import model.*;

/** Always uses a new temporary profile. The child terminates mid-transaction. */
public class ProfileProbe {
  public static void main(String[] args) throws Exception {
    if (args.length == 1) {
      var path = Path.of(args[0]);
      if (!Files.isSameFile(path.getParent(), Path.of(System.getProperty("java.io.tmpdir")))
          || !path.getFileName().toString().startsWith("cheetah-rc-")
          || !Files.exists(path.resolve("probe"))) throw new IllegalArgumentException();
      var db = new DatabaseManager(path);
      db.transaction(
          c -> {
            try (var st = c.createStatement()) {
              st.executeUpdate("UPDATE team_matches SET revision=999 WHERE revision=2");
            }
            Runtime.getRuntime().halt(77);
            return null;
          });
      throw new AssertionError();
    }
    var path = Files.createTempDirectory("cheetah-rc-");
    Files.createFile(path.resolve("probe"));
    var db = new DatabaseManager(path);
    var ai = new EnumMap<PlayerColor, AiLevel>(PlayerColor.class);
    for (var color : PlayerColor.values()) ai.put(color, AiLevel.HARD);
    var match =
        new TeamMatch(
            List.of("North", "East", "South", "West"),
            List.of(PlayerColor.values()),
            D13Game.defaultTeams(),
            ai);
    var bank = new QuestionBank(new Random(17));
    TeamMatch.save(db, match.frame("Start", bank));
    match.game.roll();
    var committed = match.frame("Roll", bank);
    TeamMatch.save(db, committed);
    int exit =
        new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp",
                System.getProperty("java.class.path"),
                "ProfileProbe",
                path.toString())
            .inheritIO()
            .start()
            .waitFor();
    if (exit != 77) throw new AssertionError(exit);
    db = new DatabaseManager(path);
    if (!MatchStore.teams(db, false, null).equals(List.of(committed)))
      throw new AssertionError("Lost roll");
    System.out.println("Child exit " + exit + " / exact revision 2 recovered");
    long[] writes = new long[100], reads = new long[100];
    for (int i = 0; i < writes.length; i++) {
      var state = match.frame("Probe", bank);
      long t = System.nanoTime();
      TeamMatch.save(db, state);
      long t2 = System.nanoTime();
      var result = MatchStore.teams(db, false, null);
      reads[i] = System.nanoTime() - t2;
      writes[i] = t2 - t;
      if (!result.equals(List.of(state))) throw new AssertionError();
    }
    Arrays.sort(reads);
    Arrays.sort(writes);
    System.out.printf(
        Locale.ROOT,
        "100 revisions / read %.3f ms / write %.3f ms (p50)%n",
        reads[49] / 1e6,
        writes[49] / 1e6);
  }
}
