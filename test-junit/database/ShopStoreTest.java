package database;

import model.*;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static model.ShopItem.*;

class ShopStoreTest {
    @TempDir Path dir;
    DatabaseManager db;
    ProfileStore store;
    UUID id;
    private PlayerProfile purchase(UUID player,ShopItem item) throws Exception {
        char[] pin="0172".toCharArray();
        return store.buy(player,item,pin,player!=null && store.hasPin(player)?null:pin.clone()).player();
    }

    @BeforeEach void open() throws Exception {
        db = new DatabaseManager(dir);
        store = new ProfileStore(db);
        id = store.create("Alex").id();
    }
    PlayerProfile reopen() throws Exception {
        return new ProfileStore(new DatabaseManager(dir)).profiles().get(0);
    }
    void grant(long amount) throws Exception {
        var rewards = new RewardStore(db);
        String line = UUID.randomUUID().toString();
        rewards.prepare(UUID.randomUUID(),line,Map.of(id,amount));
        rewards.recover(List.of(line));
    }
    @Test void resolvingSetupNamesReusesOwnershipAndRollsBackTheEntireBatch() throws Exception {
        grant(75);
        purchase(id,EARS);
        var before=store.wear(id,EARS);
        var resolved=store.resolveNames(List.of(" alex ","Robin"));
        assertEquals(before,resolved.get(0));
        var added=resolved.get(1);
        assertEquals(0,added.paws());
        assertNull(added.equipped());
        assertTrue(added.owned().isEmpty());
        assertThrows(IllegalArgumentException.class,()->store.resolveNames(List.of("One"," ONE ")));
        assertThrows(IllegalArgumentException.class,()->store.resolveNames(List.of("Player 2")));
        sql("CREATE TRIGGER reject_last BEFORE INSERT ON player_profiles WHEN NEW.name='Last' BEGIN SELECT RAISE(ABORT,'test'); END");
        assertThrows(DatabaseException.class,()->store.resolveNames(List.of("First","Last")));
        assertEquals(resolved,new ProfileStore(new DatabaseManager(dir)).profiles());
    }

    @Test void exactAndDuplicate() throws Exception {
        assertThrows(DatabaseException.class, () -> store.create(" alex "));
        assertTrue(purchase(id,EARS).owned().isEmpty());
        assertNull(store.wear(id,EARS).equipped());
        grant(25);
        assertEquals(0,purchase(id,EARS).paws());
        grant(40);
        assertEquals(40,purchase(id,EARS).paws());
        assertEquals(40,purchase(id,CAPE).paws());
        store.wear(id,EARS);
        assertEquals(EARS,reopen().equipped());
        assertNull(store.wear(id,null).equipped());
    }
    @Test void anAnswerIsPaidOnceOrNotAtAll() throws Exception {
        assertFalse(store.pay(id,3));
        grant(12);
        assertTrue(store.pay(id,10));
        assertEquals(2,store.paws(id));
        assertFalse(store.pay(id,3));
        assertEquals(2,reopen().paws());
        assertThrows(IllegalArgumentException.class,()->store.pay(id,0));
        assertThrows(IllegalArgumentException.class,()->store.pay(id,-5));
        assertThrows(DatabaseException.class,()->store.pay(UUID.randomUUID(),3));
        grant(8);
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var a=pool.submit(()->store.pay(id,10));
            var b=pool.submit(()->store.pay(id,10));
            assertTrue(a.get()^b.get());
            assertEquals(0,reopen().paws());
        } finally { pool.shutdownNow(); }
    }

    @Test void simultaneousClicks() throws Exception {
        grant(100);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> purchase(id,EARS));
            var b = pool.submit(() -> purchase(id,EARS));
            a.get(); b.get();
            assertEquals(75,reopen().paws());
        } finally { pool.shutdownNow(); }
    }

    @Test void oldPurchasesAndRecentNamesSurviveReopening() throws Exception {
        assertThrows(IllegalArgumentException.class,()->store.create(" player 1 "));
        assertThrows(IllegalArgumentException.class,()->store.create("שחקן 2"));
        grant(85);
        sql("INSERT INTO owned_cosmetics SELECT id,'CROWN' FROM player_profiles");
        sql("UPDATE player_profiles SET equipped='CROWN'");
        assertEquals(CROWN,reopen().equipped());
        assertEquals(85,purchase(id,CROWN).paws());
        var other=store.create("Robin");
        assertThrows(DatabaseException.class,()->store.create(" robin "));
        store.used(List.of(id,other.id()));
        assertEquals(other.id(),reopen().id());
        store.used(List.of(id));
        assertEquals(id,reopen().id());
    }
    void sql(String command) throws Exception {
        db.transaction(c -> { DatabaseManager.update(c,command); return null; });
    }

    @Test void invalidRequestsAndNamesLeaveStateIntact() throws Exception {
        var before = store.profiles();
        assertThrows(DatabaseException.class, () -> purchase(UUID.randomUUID(),EARS));
        assertThrows(IllegalArgumentException.class, () -> purchase(null,EARS));
        assertThrows(IllegalArgumentException.class, () -> purchase(id,null));
        assertThrows(IllegalArgumentException.class, () -> store.wear(null,HAT));
        assertThrows(IllegalArgumentException.class, () -> ShopItem.valueOf("INVALID"));
        assertThrows(DatabaseException.class, () -> sql("UPDATE player_profiles SET paws=-1"));
        assertThrows(DatabaseException.class, () -> sql("UPDATE player_profiles SET paws=9223372036854775808"));
        assertThrows(DatabaseException.class, () -> sql("INSERT INTO owned_cosmetics SELECT id,'INVALID' FROM player_profiles"));
        for (String bad : Arrays.asList(null,""," ","\u00a0","\u200b","<html>Tom","\ud800","x".repeat(25)))
            assertThrows(IllegalArgumentException.class, () -> store.create(bad));
        assertEquals(before,store.profiles());
    }

    @Test void normalizedUnicodeAndIsolation() throws Exception {
        assertThrows(DatabaseException.class, () -> store.create("\u00a0ALEX\u00a0"));
        assertThrows(DatabaseException.class, () -> store.create("ＡＬＥＸ"));
        var first=store.create("Café");
        assertThrows(DatabaseException.class, () -> store.create("CAFE\u0301"));
        var other=store.create("לאנה 🐾");
        grant(50);
        purchase(id,EARS);
        store.wear(id,EARS);
        assertTrue(store.profiles().containsAll(List.of(first,other)));
        assertEquals(24,store.create("x".repeat(24)).name().length());
    }

    @Test void overflowRejectedBeforeHistoryPublication() throws Exception {
        grant(Long.MAX_VALUE);
        var rewards=new RewardStore(db);
        assertThrows(DatabaseException.class, () -> rewards.prepare(UUID.randomUUID(),"overflow",Map.of(id,5L)));
        assertThrows(DatabaseException.class, () -> rewards.prepare(UUID.randomUUID(),"negative",Map.of(id,-1L)));
        assertEquals(Long.MAX_VALUE,reopen().paws());
        assertEquals(Long.MAX_VALUE-25,purchase(id,EARS).paws());
        rewards.recover(List.of("overflow"));
        assertEquals(Long.MAX_VALUE-25,reopen().paws());
    }
    @Test void failedPurchaseRollsBackDebit() throws Exception {
        grant(100);
        sql("CREATE TRIGGER fail BEFORE INSERT ON owned_cosmetics BEGIN SELECT RAISE(ABORT,'test'); END");
        assertThrows(DatabaseException.class, () -> purchase(id,EARS));
        assertFalse(store.hasPin(id));
        assertEquals(100,reopen().paws());
        assertTrue(reopen().owned().isEmpty());
    }
    @Test void interruptedBeforeFileAndBeforeReceipt() throws Exception {
        UUID match = UUID.randomUUID();
        var rewards = new RewardStore(db);
        rewards.prepare(match,"record",Map.of(id,20L));
        new RewardStore(new DatabaseManager(dir)).recover(List.of());
        assertEquals(0,reopen().paws());
        rewards.prepare(match,"record",Map.of(id,20L));
        sql("CREATE TRIGGER fail BEFORE UPDATE ON shop_matches BEGIN SELECT RAISE(ABORT,'test'); END");
        assertThrows(DatabaseException.class, () -> rewards.recover(List.of("record")));
        assertEquals(0,reopen().paws());
        sql("DROP TRIGGER fail");
        for (int i=0;i<3;i++) new RewardStore(new DatabaseManager(dir)).recover(List.of("record"));
        assertEquals(20,reopen().paws());
        assertEquals("record",rewards.receipt(match));
    }
    @Test void upgradeFromExistingVersionTwo() throws Exception {
        sql("INSERT INTO games VALUES(77,'old','easy',42)");
        // Reconstruct the previous schema only in this empty, disposable fixture.
        sql("DROP TABLE match_rewards");
        sql("DROP TABLE shop_matches");
        sql("DROP TABLE shop_recent");
        sql("DROP TABLE shop_pin_credentials");
        sql("DROP TABLE owned_cosmetics");
        sql("DROP TABLE player_profiles");
        var upgraded = new DatabaseManager(dir);
        assertEquals(77,upgraded.highestGameId());
        assertTrue(new ProfileStore(upgraded).profiles().isEmpty());
    }

    @Test void versionOnePreservesSettingsQuestionsAndResults() throws Exception {
        var old=java.nio.file.Files.createDirectory(dir.resolve("v1"));
        try (var c=java.sql.DriverManager.getConnection("jdbc:sqlite:"+old.resolve("cheetah.db"))) {
            DatabaseMigration.install(c);
            DatabaseManager.update(c,"CREATE TABLE schema_versions(version INTEGER PRIMARY KEY)");
            DatabaseManager.update(c,"INSERT INTO schema_versions VALUES(1)");
            DatabaseManager.update(c,"INSERT INTO games VALUES(9,'old','easy',12)");
            DatabaseManager.update(c,"INSERT INTO application_settings VALUES('language','he')");
            DatabaseManager.update(c,"INSERT INTO questions VALUES('original',1,'easy','old','original prompt',0,'why')");
        }
        var migrated=new DatabaseManager(old);
        assertEquals(9,migrated.highestGameId());
        assertTrue(new ProfileStore(migrated).profiles().isEmpty());
        migrated.read(c -> {
            try (var s=c.createStatement(); var rows=s.executeQuery(
                    "SELECT * FROM application_settings CROSS JOIN questions")) {
                assertTrue(rows.next());
                assertEquals("he",rows.getString(2));
                assertEquals("original prompt",rows.getString("prompt"));
            }
            return null;
        });
    }

    @Test void simultaneousDifferentItemsCannotOverspend() throws Exception {
        grant(50);
        var pool=java.util.concurrent.Executors.newFixedThreadPool(4);
        try {
            var calls=new ArrayList<java.util.concurrent.Future<PlayerProfile>>();
            for (int i=0;i<20;i++) {
                var item=i%2==0 ? EARS : HAT;
                calls.add(pool.submit(() -> purchase(id,item)));
            }
            for (var call:calls) call.get();
            var p=reopen();
            assertEquals(1,p.owned().size());
            assertEquals(50-p.owned().iterator().next().price,p.paws());
        } finally { pool.shutdownNow(); }
    }

    @Test void backupRestoresPurchasesAndReceipts() throws Exception {
        DatabaseManager.start(dir);
        var questions = new QuestionRepository(dir.resolve("questions.xlsx"));
        var bank = questions.list();
        grant(100);
        purchase(id,EARS);
        store.wear(id,EARS);
        var copy = DatabaseBackup.create(db);
        var expected = store.profiles();
        java.nio.file.Files.move(dir.resolve("cheetah.db"),dir.resolve("original.db"));
        DatabaseBackup.restore(copy,dir);
        DatabaseManager.start(dir);
        var restored = new ProfileStore(new DatabaseManager(dir));
        assertEquals(expected,restored.profiles());
        assertEquals(bank,questions.list());
        assertTrue(restored.hasPin(id));
        assertEquals(75,restored.buy(id,EARS,"0172".toCharArray(),null).player().paws());
        assertThrows(ProfileRepository.PinRejected.class,() -> restored.buy(id,HAT,"0000".toCharArray(),null));
        assertEquals(75,restored.paws(id));
        var purchased=restored.buy(id,HAT,"0172".toCharArray(),null);
        assertTrue(purchased.charged());
        assertEquals(35,purchased.player().paws());
        assertEquals(EARS,purchased.player().equipped());
    }
}
