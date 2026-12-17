package database;

import model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.prefs.AbstractPreferences;
import static org.junit.jupiter.api.Assertions.*;

class ProfileExtensionTest {
    @TempDir Path dir;

    private DatabaseManager start() throws Exception {
        DatabaseManager.start(dir);
        return DatabaseManager.forFile(dir.resolve("history.csv"));
    }

    private static void drain() throws Exception {
        var done=new CountDownLatch(1);
        ProfileSync.submit(done::countDown);
        assertTrue(done.await(15,TimeUnit.SECONDS));
    }

    private static String value(DatabaseManager db,String sql) throws Exception {
        return db.read(c -> {
            try (var s=c.createStatement(); var r=s.executeQuery(sql)) {
                assertTrue(r.next());
                return r.getString(1);
            }
        });
    }

    @Test void migrateV2AndRejectUnknownRevision() throws Exception {
        try (var c=java.sql.DriverManager.getConnection("jdbc:sqlite:"+dir.resolve("cheetah.db"));
             var s=c.createStatement()) {
            DatabaseMigration.install(c);
            s.execute("CREATE TABLE schema_versions(version INTEGER PRIMARY KEY,applied TEXT)");
            s.execute("INSERT INTO schema_versions(version) VALUES(1),(2)");
            s.execute("CREATE TABLE question_checkpoint(id INTEGER PRIMARY KEY,sealed BLOB NOT NULL)");
            s.execute("INSERT INTO application_settings VALUES('language','he')");
        }
        var db=start();
        assertEquals("1",value(db,"PRAGMA user_version"));
        assertEquals("he",value(db,"SELECT value FROM application_settings"));
        assertEquals("4",value(start(),"SELECT count(*) FROM profile_content"));
        db.transaction(c -> { DatabaseManager.update(c,"PRAGMA user_version=99"); return null; });
        assertThrows(DatabaseException.class,this::start);
        assertEquals("99",value(db,"PRAGMA user_version"));
    }

    @Test void activeSnapshotIsIsolatedFromHistoryAndSurvivesRestore() throws Exception {
        var db=start();
        var bank=new QuestionRepository(dir.resolve("questions.xlsx")).list();
        var game=new GameEngine(new BoardRepository()).startNewGame(Difficulty.MEDIUM,
                List.of("נועה","A"),0,List.of(PlayerColor.RED,PlayerColor.GREEN),new Random(7));
        var checkpoint=new HistoryRepository(dir.resolve("history.csv")).checkpoint(game);
        var state=game.checkpoint(Map.of(PlayerColor.GREEN,AiLevel.HARD),Map.of());
        new QuestionBank(new Random(9),bank).checkpoint(state);
        checkpoint.save(state);
        state.setProperty("turn","changed after submission");
        drain();
        var saved=new Properties();
        byte[] data=db.read(c -> {
            try (var s=c.createStatement();var r=s.executeQuery("SELECT state,board FROM match_checkpoints")) {
                assertTrue(r.next());
                return r.getBytes(1);
            }
        });
        saved.loadFromXML(new java.io.ByteArrayInputStream(data));
        assertEquals("1",saved.getProperty("turn"));
        assertEquals("נועה",saved.getProperty("seat.0.name"));
        assertEquals("HARD",saved.getProperty("seat.1.control"));
        assertEquals("0",value(db,"SELECT count(*) FROM games"));
        DatabaseBackup.rotate(db);
        Files.delete(dir.resolve("cheetah.db"));
        var restored=start();
        assertEquals("1",value(restored,"SELECT count(*) FROM match_checkpoints"));
        checkpoint.close();
        checkpoint.save(state);
        drain();
        assertEquals("0",value(restored,"SELECT count(*) FROM match_checkpoints"));
        assertFalse(Files.exists(dir.resolve("history.csv")));
    }

    @Test void localizedReplayIsRebuiltFromValidatedSnapshot() throws Exception {
        var db=start();
        var q=new QuestionRepository(dir.resolve("questions.xlsx")).list().get(0);
        var csv=dir.resolve("history.csv");
        Files.writeString(csv,HistoryRepository.HEADER+"\n1,easy,10/12/2026; 10:11:12,A,B,,,00:01:02\n");
        var history=new HistoryRepository(csv);
        var entry=history.readEntries().get(0);
        var repo=new ReplayRepository(history);
        var positions=Collections.nCopies(8,-1);
        var players=List.of(new Replay.Participant("A",PlayerColor.RED,AiLevel.HUMAN),
                new Replay.Participant("B",PlayerColor.BLUE,AiLevel.HARD));
        var first=new Replay.Frame(Replay.Kind.START,0,1,0,GameSession.Phase.ROLL,null,0,false,0,
                positions,List.of(),List.of(),List.of(),List.of(),null,null,0);
        var answer=new Replay.Frame(Replay.Kind.QUESTION,1000,1,0,GameSession.Phase.ROLL,null,0,false,0,
                positions,List.of(),List.of(),List.of(),List.of(),new Replay.Answer(q,q.correctIndex(),true),null,0);
        var last=new Replay.Frame(Replay.Kind.FINISH,62000,2,0,GameSession.Phase.FINISHED,null,0,false,0,
                positions,List.of(PlayerColor.RED,PlayerColor.BLUE),List.of(),List.of(),List.of(),null,null,0);
        var replay=new Replay(new BoardRepository().load(Difficulty.EASY),players,List.of(first,answer,last));
        repo.save(entry,replay);
        drain();
        var local=dir.resolve("history.csv.replays/1.replay-he.gz");
        var image=Files.readAllBytes(local);
        assertArrayEquals(image,MatchStore.translation(db,1));
        Files.delete(local);
        start();
        assertEquals(q,repo.load(entry).orElseThrow().frames().get(1).answer().question());
        assertArrayEquals(image,Files.readAllBytes(local));
        Files.writeString(local,"broken");
        assertEquals(q,repo.load(entry).orElseThrow().frames().get(1).answer().question());
        assertEquals("broken",Files.readString(local));
    }

    @Test void settingsFillMissingValuesWithoutRollingBackCurrentOnes() throws Exception {
        var prefs = new AbstractPreferences(null,"") {
            final Map<String,String> items=new HashMap<>();
            protected void putSpi(String k,String v){items.put(k,v);}
            protected String getSpi(String k){return items.get(k);}
            protected void removeSpi(String k){items.remove(k);}
            protected void removeNodeSpi(){items.clear();}
            protected String[] keysSpi(){return items.keySet().toArray(String[]::new);}
            protected String[] childrenNamesSpi(){return new String[0];}
            protected AbstractPreferences childSpi(String n){throw new UnsupportedOperationException();}
            protected void syncSpi(){}
            protected void flushSpi(){}
        };
        prefs.put("language","he");
        prefs.put("symbols","true");
        ProfileSync.settings(start(),prefs);
        prefs.remove("symbols");
        prefs.put("language","en");
        var db=start();
        ProfileSync.settings(db,prefs);
        assertEquals("true",prefs.get("symbols",null));
        assertEquals("en",value(db,"SELECT value FROM application_settings WHERE name='language'"));
    }
}
