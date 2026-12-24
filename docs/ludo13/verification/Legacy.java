package database;

import java.nio.file.*;
import java.sql.*;

public class Legacy {
  public static void main(String[] args) throws Exception {
    for (int base = 1; base <= 2; base++) {
      var dir = Files.createTempDirectory("base-schema-");
      try (var c = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("cheetah.db"));
          var s = c.createStatement()) {
        DatabaseMigration.install(c);
        s.execute("CREATE TABLE schema_versions(version INTEGER PRIMARY KEY,applied TEXT)");
        s.execute("INSERT INTO schema_versions(version) VALUES(1)");
        if (base == 2) {
          s.execute("INSERT INTO schema_versions(version) VALUES(2)");
          s.execute(
              "CREATE TABLE question_checkpoint(id INTEGER PRIMARY KEY,sealed BLOB NOT NULL)");
        }
        s.execute("INSERT INTO application_settings VALUES('language','he')");
        s.execute("INSERT INTO games VALUES(5,'24/12/2026; 09:00:00','EASY',109)");
        s.execute("INSERT INTO game_players(game,place,name) VALUES(5,1,'North'),(5,2,'South')");
      }
      var db = new DatabaseManager(dir);
      var entry = MatchStore.history(new DatabaseManager(dir)).get(0);
      if (entry.gameId() != 5 || entry.seconds() != 109 || !entry.winner().equals("North"))
        throw new AssertionError();
      try (var c = db.open();
          var s = c.createStatement()) {
        try (var r =
            s.executeQuery(
                "SELECT value, (select version from mode_versions where mode='LUDO13'), (select"
                    + " max(version) from schema_versions) FROM application_settings WHERE"
                    + " name='language'")) {
          if (!r.next() || !"he".equals(r.getString(1)) || r.getInt(2) != 2 || r.getInt(3) != 2)
            throw new AssertionError();
        }
        if (s.executeQuery("pragma foreign_key_check").next()) throw new AssertionError();
        s.executeUpdate("UPDATE mode_versions SET version=3 WHERE mode='LUDO13'");
      }
      try {
        new DatabaseManager(dir);
        throw new AssertionError();
      } catch (DatabaseException expected) {
      }
      System.out.println(
          "Base v"
              + base
              + " upgrade and repeat open preserve ranking and preference, future mode rejected");
    }
  }
}
