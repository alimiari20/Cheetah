package database;

import java.sql.*;
import java.util.*;
import model.*;
import model.HistoryRepository.Entry;
import static database.DatabaseManager.update;

public final class MatchStore {
    private MatchStore() {}

    public static Set<Integer> reconcile(DatabaseManager db, List<Entry> entries) throws DatabaseException {
        return db.transaction(c -> {
            var missing = new HashSet<Integer>();
            for (var e : entries) {
                ensureGame(c, e);
                try (var s = c.prepareStatement("SELECT 1 FROM replays WHERE game=?")) {
                    s.setInt(1, e.gameId());
                    try (var r = s.executeQuery()) {
                        if (!r.next()) missing.add(e.gameId());
                    }
                }
            }
            return missing;
        });
    }

    private static void ensureGame(Connection c, Entry e) throws SQLException {
        int id = e.gameId();
        if (e.players() != e.placements().size() || e.players() < 2 || e.players() > 4)
            throw new SQLException("Invalid placements");
        update(c, "INSERT INTO games VALUES(?,?,?,?) ON CONFLICT(id) DO NOTHING", id, e.date(), e.difficulty(), e.seconds());
        try (var s = c.prepareStatement("SELECT played,difficulty,seconds FROM games WHERE id=?")) {
            s.setInt(1,id);
            try (var r = s.executeQuery()) {
                if (!r.next() || !e.date().equals(r.getString(1)) || !e.difficulty().equals(r.getString(2))
                        || e.seconds() != r.getLong(3)) throw new SQLException("Conflicting CSV game ID " + id);
            }
        }
        var names = new ArrayList<String>();
        try (var s = c.prepareStatement("SELECT name FROM game_players WHERE game=? ORDER BY place")) {
            s.setInt(1,id);
            try (var r = s.executeQuery()) { while (r.next()) names.add(r.getString(1)); }
        }
        if (names.isEmpty()) {
            for (int i = 0; i < e.players(); i++)
                update(c,"INSERT INTO game_players(game,place,name) VALUES(?,?,?)", id,i+1,e.placements().get(i));
        } else if (!names.equals(e.placements())) throw new SQLException("Conflicting CSV ranking " + id);
    }

    public static byte[] recording(DatabaseManager db, int id) throws DatabaseException {
        return db.transaction(c -> {
            try (var s = c.prepareStatement("SELECT recording FROM replays WHERE game=?")) {
                s.setInt(1,id);
                try (var r = s.executeQuery()) { return r.next() ? r.getBytes(1) : null; }
            }
        });
    }

    public static void record(DatabaseManager db, Entry e, Replay replay, byte[] bytes) throws DatabaseException {
        db.transaction(c -> {
            ensureGame(c,e);
            int id = e.gameId();
            var ranking = replay.frames().get(replay.frames().size()-1).ranking();
            update(c,"DELETE FROM replays WHERE game=?",id);
            update(c,"UPDATE game_players SET seat=NULL WHERE game=?",id);
            for (int i=0; i<replay.players().size(); i++) {
                var player = replay.players().get(i);
                int place = ranking.indexOf(player.color()) + 1;
                if (!e.placements().get(place-1).equals(player.name().trim())) throw new SQLException("Replay mismatch");
                update(c,"UPDATE game_players SET seat=?,color=?,control=? WHERE game=? AND place=?",
                        i, player.color().name(), player.control().name(), id, place);
            }
            update(c,"INSERT INTO replays VALUES(?,?)",id,bytes);
            int seq = 0;
            for (var frame : replay.frames()) {
                long event = ((long) id << 32) | seq;
                update(c,"INSERT INTO game_events VALUES(?,?,?,?,?,?,?,?)",event,id,seq++,frame.kind().name(),
                        frame.elapsedMillis(),frame.turn(),frame.currentPlayer(),Objects.toString(frame.surprise(),null));
                var dice = frame.dice();
                if (frame.kind() == Replay.Kind.ROLL && dice != null)
                    update(c,"INSERT INTO dice_rolls VALUES(?,?,?,?,?,NULL)",event,dice.regular(),dice.special(),dice.multiplier(),dice.movement());
                if (frame.kind() == Replay.Kind.OPPONENT && frame.opponentDie()>0)
                    update(c,"INSERT INTO dice_rolls(event,opponent) VALUES(?,?)",event,frame.opponentDie());
                int move = 0;
                for (var m : frame.motions())
                    update(c,"INSERT INTO piece_movements VALUES(?,?,?,?,?)",event,move++,m.piece(),String.join(" ",m.route()),m.captured()?1:0);
                var a = frame.answer();
                if (a != null) {
                    var q = a.question();
                    update(c,"INSERT INTO question_attempts VALUES(?,?,?,?,?,?,?)",event,q.id(),q.text(),a.selected(),
                            q.correctIndex(),a.selected()<0?null:q.choices().get(a.selected()),q.choices().get(q.correctIndex()));
                }
            }
            return null;
        });
    }
}
