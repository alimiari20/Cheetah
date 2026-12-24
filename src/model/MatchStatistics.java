package model;

import database.*;
import java.io.IOException;
import java.util.*;

/** Identity is one seat in one match. Display names never form a join key. */
public record MatchStatistics(int games, long averageMillis, List<Seat> seats) {
  public record Seat(
      String id,
      String name,
      int seat,
      int team,
      boolean won,
      long home,
      long captures,
      long right,
      long wrong) {}

  public MatchStatistics {
    seats = List.copyOf(seats);
  }

  public static MatchStatistics load(HistoryRepository history, boolean regular, boolean teams)
      throws IOException {
    var db = history.teamDatabase();
    var rows = new ArrayList<Seat>();
    long elapsed = 0;
    int games = 0;
    if (regular) {
      var repository = new ReplayRepository(history);
      for (var entry : MatchStore.history(db)) {
        games++;
        elapsed += entry.seconds() * 1000;
        var replay = repository.forReport(db,entry);
        if (replay.isPresent()) rows.addAll(regular(entry.gameId(), replay.get()));
        else
          for (int i = 0; i < entry.players(); i++)
            rows.add(
                new Seat(
                    "R" + entry.gameId(),
                    entry.placements().get(i),
                    i + 1,
                    0,
                    i == 0,
                    -1,
                    -1,
                    -1,
                    -1));
      }
    }
    if (teams)
      for (var p : history.teamEntries(true)) {
        games++;
        elapsed += Long.parseLong(p.getProperty("elapsed"));
        rows.addAll(team(p));
      }
    return new MatchStatistics(games, games == 0 ? 0 : elapsed / games, rows);
  }

  public static List<Seat> regular(int id, Replay replay) {
    int size = replay.players().size();
    long[] captured = new long[size], right = new long[size], wrong = new long[size];
    for (var frame : replay.frames()) {
      int seat = frame.currentPlayer();
      captured[seat] += frame.motions().stream().filter(Replay.Motion::captured).count();
      if (frame.answer() != null) {
        if (frame.answer().correct()) right[seat]++;
        else wrong[seat]++;
      }
    }
    var end = replay.project(replay.frames().size() - 1);
    var result = new ArrayList<Seat>();
    for (int i = 0; i < size; i++) {
      Player player = end.players().get(i);
      result.add(
          new Seat(
              "R" + id,
              player.name(),
              i + 1,
              0,
              end.ranking().get(0) == player.color(),
              player.finishedCount(),
              captured[i],
              right[i],
              wrong[i]));
    }
    return result;
  }

  public static List<Seat> team(Properties p) {
    var result = new ArrayList<Seat>();
    for (int i = 0; i < 4; i++) {
      var color = p.getProperty("seat" + i);
      int team = Integer.parseInt(p.getProperty("team" + color));
      int right = Integer.parseInt(p.getProperty("right" + color, "0"));
      result.add(
          new Seat(
              "T" + p.getProperty("id"),
              p.getProperty("name" + color),
              i + 1,
              team,
              team == Integer.parseInt(p.getProperty("winner")),
              Integer.parseInt(p.getProperty("home" + color)),
              Integer.parseInt(p.getProperty("captures" + color, "0")),
              right,
              Integer.parseInt(p.getProperty("asked" + color, "0")) - right));
    }
    return result;
  }
}
