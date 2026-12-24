package database;

import java.sql.*;
import java.util.*;
import model.*;
import model.HistoryRepository.Entry;
import static database.DatabaseManager.update;

public final class MatchStore {
    private MatchStore() {}

    /** Read the complete ranking in one snapshot, including games missing from CSV. */
    public static List<Entry> history(DatabaseManager db) throws DatabaseException {
        return db.read(c -> {
            var result = new ArrayList<Entry>();
            try (var s = c.prepareStatement("""
                    SELECT g.id,g.played,g.difficulty,g.seconds,p.place,p.name
                    FROM games g LEFT JOIN game_players p ON g.id=p.game ORDER BY g.id,p.place
                    """); var r = s.executeQuery()) {
                boolean more = r.next();
                while (more) {
                    int id = r.getInt(1);
                    String date = r.getString(2), difficulty = r.getString(3);
                    long seconds = r.getLong(4);
                    var names = new ArrayList<String>();
                    do {
                        if (r.getInt(5) != names.size()+1 || r.getString(6).isBlank())
                            throw new SQLException("Invalid ranking " + id);
                        names.add(r.getString(6));
                    } while ((more = r.next()) && r.getInt(1)==id);
                    if (names.size()<2 || names.size()>4) throw new SQLException("Incomplete ranking " + id);
                    result.add(new Entry(date,difficulty,names.size(),names.get(0),
                            String.join(" > ",names),seconds,id,names));
                }
            }
            return result;
        });
    }

    public static Set<Integer> reconcile(DatabaseManager db, List<Entry> entries) throws DatabaseException {
        var pending = new HashMap<Integer,Entry>();
        var missing = new HashSet<Integer>();
        for (var e : entries) {
            if (pending.put(e.gameId(),e) != null)
                throw new DatabaseException(new SQLException("Duplicate CSV game ID " + e.gameId()));
            missing.add(e.gameId());
        }
        // Compare the entire CSV in one read snapshot. Only new games need a writer lock.
        if (entries.isEmpty()) return missing;
        db.read(c -> {
            String query = """
                    SELECT g.id,g.played,g.difficulty,g.seconds,p.place,p.name,r.game
                    FROM games g LEFT JOIN game_players p ON p.game=g.id
                    LEFT JOIN replays r ON r.game=g.id
                    """ + (entries.size() == 1 ? "WHERE g.id=? " : "") + "ORDER BY g.id,p.place";
            try (var s = c.prepareStatement(query)) {
                if (entries.size() == 1) s.setInt(1, entries.get(0).gameId());
                try (var rows = s.executeQuery()) {
                    int previous = -1, place = 0;
                    Entry e = null;
                    while (rows.next()) {
                        int id = rows.getInt(1);
                        if (id != previous) {
                            if (e != null && place != e.players()) throw new SQLException("Incomplete ranking " + previous);
                            previous = id;
                            place = 0;
                            e = pending.remove(id);
                        }
                        if (e == null) continue;
                        place++;
                        if (!e.date().equals(rows.getString(2)) || !e.difficulty().equals(rows.getString(3))
                                || e.seconds()!=rows.getLong(4) || place != rows.getInt(5)
                                || place > e.placements().size() || !e.placements().get(place-1).equals(rows.getString(6)))
                            throw new SQLException("Conflicting CSV game or ranking " + id);
                        if (rows.getInt(7) == id) missing.remove(id);
                    }
                    if (e != null && place != e.players()) throw new SQLException("Incomplete ranking " + previous);
                }
            }
            return null;
        });
        if (!pending.isEmpty()) db.transaction(c -> {
            try (var s = c.prepareStatement("SELECT 1 FROM replays WHERE game=?")) {
                for (var e : pending.values()) {
                    ensureGame(c,e);
                    s.setInt(1,e.gameId());
                    try (var r = s.executeQuery()) { if (r.next()) missing.remove(e.gameId()); }
                }
            }
            return null;
        });
        for (var e : entries) {
            db.highestGame.accumulateAndGet(e.gameId(), Math::max);
            if (!missing.contains(e.gameId())) db.recordings.add(e.gameId());
        }
        return missing;
    }

    private static void ensureGame(Connection c, Entry e) throws SQLException {
        int id = e.gameId();
        if (e.gameId() <= 0 || e.seconds() < 0 || e.placements().stream().anyMatch(String::isBlank)
                || e.players() != e.placements().size() || e.players() < 2 || e.players() > 4)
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
        try (var s = c.prepareStatement("SELECT name,place FROM game_players WHERE game=? ORDER BY place")) {
            s.setInt(1,id);
            try (var r = s.executeQuery()) {
                while (r.next()) {
                    if (r.getInt(2) != names.size()+1) throw new SQLException("Invalid ranking " + id);
                    names.add(r.getString(1));
                }
            }
        }
        if (names.isEmpty()) {
            for (int i = 0; i < e.players(); i++)
                update(c,"INSERT INTO game_players(game,place,name) VALUES(?,?,?)", id,i+1,e.placements().get(i));
        } else if (!names.equals(e.placements())) throw new SQLException("Conflicting CSV ranking " + id);
    }

    public static byte[] recording(DatabaseManager db, int id) throws DatabaseException {
        return db.read(c -> {
            try (var s = c.prepareStatement("SELECT recording FROM replays WHERE game=?")) {
                s.setInt(1,id);
                try (var r = s.executeQuery()) { return r.next() ? r.getBytes(1) : null; }
            }
        });
    }

    public static void record(DatabaseManager db, Entry e, Replay replay, byte[] bytes) throws DatabaseException {
        record(db,e,replay,bytes,null);
    }

    public static byte[] translation(DatabaseManager db,int id) throws DatabaseException {
        return db.read(c -> {
            try (var s=c.prepareStatement("SELECT hebrew FROM replays WHERE game=?")) {
                s.setInt(1,id);
                try (var r=s.executeQuery()) { return r.next()?r.getBytes(1):null; }
            }
        });
    }

    public static void record(DatabaseManager db,Entry e,Replay replay,byte[] bytes,byte[] hebrew)
            throws DatabaseException {
        db.transaction(c -> {
            ensureGame(c,e);
            int id = e.gameId();
            var ranking = replay.frames().get(replay.frames().size()-1).ranking();
            try (var s = c.prepareStatement("SELECT recording=?,hebrew FROM replays WHERE game=?")) {
                s.setBytes(1,bytes);
                s.setInt(2,id);
                try (var r = s.executeQuery()) {
                    if (r.next()) {
                        if (!r.getBoolean(1)) throw new SQLException("Conflicting replay for game " + id);
                        if (hebrew!=null) {
                            byte[] prior=r.getBytes(2);
                            if (prior==null) update(c,"UPDATE replays SET hebrew=? WHERE game=?",hebrew,id);
                            else if (!Arrays.equals(prior,hebrew)) throw new SQLException("Conflicting replay translation "+id);
                        }
                        return null;
                    }
                }
            }
            if (ranking.size() != e.players() || !replay.board().difficulty().name().equals(e.difficulty()))
                throw new SQLException("Replay does not match history");
            for (int i=0; i<replay.players().size(); i++) {
                var player = replay.players().get(i);
                int place = ranking.indexOf(player.color()) + 1;
                if (!e.placements().get(place-1).equals(player.name().trim())) throw new SQLException("Replay mismatch");
                update(c,"UPDATE game_players SET seat=?,color=?,control=? WHERE game=? AND place=?",
                        i, player.color().name(), player.control().name(), id, place);
            }
            update(c,"INSERT INTO replays(game,recording,hebrew) VALUES(?,?,?)",id,bytes,hebrew);
            try (var events = c.prepareStatement("INSERT INTO game_events VALUES(?,?,?,?,?,?,?,?)");
                 var rolls = c.prepareStatement("INSERT INTO dice_rolls VALUES(?,?,?,?,?,NULL)");
                 var opponents = c.prepareStatement("INSERT INTO dice_rolls(event,opponent) VALUES(?,?)");
                 var moves = c.prepareStatement("INSERT INTO piece_movements VALUES(?,?,?,?,?)");
                 var attempts = c.prepareStatement("INSERT INTO question_attempts VALUES(?,?,?,?,?,?,?)")) {
                int seq = 0;
                for (var frame : replay.frames()) {
                    long event = ((long) id << 32) | seq;
                    update(events,event,id,seq++,frame.kind().name(),
                            frame.elapsedMillis(),frame.turn(),frame.currentPlayer(),Objects.toString(frame.surprise(),null));
                    var dice = frame.dice();
                    if (frame.kind() == Replay.Kind.ROLL && dice != null)
                        update(rolls,event,dice.regular(),dice.special(),dice.multiplier(),dice.movement());
                    if (frame.kind() == Replay.Kind.OPPONENT && frame.opponentDie()>0)
                        update(opponents,event,frame.opponentDie());
                    int move = 0;
                    for (var m : frame.motions())
                        update(moves,event,move++,m.piece(),String.join(" ",m.route()),m.captured()?1:0);
                    var a = frame.answer();
                    if (a != null) {
                        var q = a.question();
                        update(attempts,event,q.id(),q.text(),a.selected(),
                                q.correctIndex(),a.selected()<0?null:q.choices().get(a.selected()),q.choices().get(q.correctIndex()));
                    }
                }
            }
            return null;
        });
        if (hebrew!=null) db.translated.add(e.gameId());
        db.recordings.add(e.gameId());
        db.highestGame.accumulateAndGet(e.gameId(), Math::max);
    }

    public static void appendTeam(DatabaseManager db, Properties frame, byte[] board) throws java.io.IOException {
        frame=(Properties)frame.clone();
        TeamMatch.restore(frame);
        var stream=new java.io.ByteArrayOutputStream();
        frame.store(stream,null);
        byte[] state=stream.toByteArray();
        String id=frame.getProperty("id"), started=frame.getProperty("started"), now=frame.getProperty("captured");
        int revision=Integer.parseInt(frame.getProperty("revision"));
        long elapsed=Long.parseLong(frame.getProperty("elapsed"));
        String winner=frame.getProperty("winner");
        db.transaction(c->{
            if(revision==1)update(c,"INSERT INTO team_matches VALUES(?,'LUDO13',?,NULL,?,1,NULL)",id,started,elapsed);
            else try(var s=c.prepareStatement("""
                 UPDATE team_matches SET revision=?,elapsed=?,winner=?,finished=?
                 WHERE id=? AND revision=? AND winner IS NULL""")){
                s.setInt(1,revision);s.setLong(2,elapsed);s.setString(3,winner);
                s.setString(4,winner==null?null:now);s.setString(5,id);s.setInt(6,revision-1);
                if(s.executeUpdate()!=1)throw new SQLException("Stale or completed match");
            }
            update(c,"INSERT INTO team_frames VALUES(?,?,?,?)",id,revision,state,ProfileData.digest(state));
            if(winner==null)update(c,"""
                INSERT INTO match_checkpoints VALUES(?,?,?,?,'LUDO13',?,?,?)
                ON CONFLICT(match_id) DO UPDATE SET revision=excluded.revision,captured=excluded.captured,
                state=excluded.state,digest=excluded.digest""",id,revision,started,now,board,state,ProfileData.digest(board,state));
            else update(c,"DELETE FROM match_checkpoints WHERE match_id=? AND difficulty='LUDO13'",id);
            return null;
        });
        if(winner!=null)ProfileSync.snapshot(db);
    }

    public static List<Properties> teams(DatabaseManager db, boolean completed, String replay) throws DatabaseException {
        return db.read(c->{
            String query=replay!=null?"SELECT state,digest,match_id,revision FROM team_frames WHERE match_id=? ORDER BY revision":
              completed?"""
              SELECT f.state,f.digest,m.id,m.revision,m.winner FROM team_matches m LEFT JOIN team_frames f
              ON m.id=f.match_id AND m.revision=f.revision WHERE m.winner IS NOT NULL ORDER BY m.finished DESC""":
              """
              SELECT f.state,f.digest,m.id,m.revision,m.winner FROM team_matches m LEFT JOIN team_frames f
              ON m.id=f.match_id AND m.revision=f.revision WHERE m.winner IS NULL ORDER BY m.started DESC""";
            List<Properties> result=new ArrayList<>();
            try(var s=c.prepareStatement(query)){
                if(replay!=null)s.setString(1,replay);
                try(var rows=s.executeQuery()){
                    while(rows.next()){
                        byte[] state=rows.getBytes(1);
                        if(state==null||state.length>16777216 || (replay!=null && rows.getInt(4)!=result.size()+1))
                            throw new SQLException("Missing or oversized team frame");
                        byte[] hash=ProfileData.digest(state);
                        if(!java.security.MessageDigest.isEqual(hash,rows.getBytes(2)))throw new SQLException("Damaged team frame");
                        Properties p=new Properties();
                        try{p.load(new java.io.ByteArrayInputStream(state));}
                        catch(java.io.IOException|IllegalArgumentException e){throw new SQLException(e);}
                        if(!"LUDO13/1".equals(p.getProperty("format")))throw new SQLException("Unsupported team replay");
                        if(!rows.getString(3).equals(p.getProperty("id")) ||
                           !Integer.toString(rows.getInt(4)).equals(p.getProperty("revision")))
                            throw new SQLException("Mismatched team frame");
                        if(replay==null){
                            if(!Objects.equals(rows.getString(5),p.getProperty("winner")))throw new SQLException("Result mismatch");
                            try{TeamMatch.restore(p);}
                            catch(RuntimeException invalid){throw new SQLException("Invalid team result",invalid);}
                        }
                        result.add(p);
                    }
                }
            }
            if(replay!=null) {
                try(var check=c.prepareStatement("SELECT revision,winner FROM team_matches WHERE id=?")){
                    check.setString(1,replay);
                    try(var r=check.executeQuery()){if(!r.next()||result.isEmpty()||r.getInt(1)!=result.size()||!Objects.equals(r.getString(2),result.get(result.size()-1).getProperty("winner")))throw new SQLException("Incomplete recording");}
                }
            }
            return result;
        });
    }
}
