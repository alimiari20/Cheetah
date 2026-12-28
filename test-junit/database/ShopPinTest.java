package database;

import model.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.*;
import static model.ShopItem.*;
import static org.junit.jupiter.api.Assertions.*;

class ShopPinTest {
    @TempDir Path home;
    private DatabaseManager db;
    private ProfileStore store;
    private UUID first,second;

    @BeforeEach void open() throws Exception {
        db=new DatabaseManager(home);
        store=new ProfileStore(db);
        first=store.create("First").id();
        second=store.create("Second").id();
        var rewards=new RewardStore(db);
        rewards.prepare(UUID.randomUUID(),"earned",Map.of(first,500L,second,500L));
        rewards.recover(List.of("earned"));
    }

    private PlayerProfile enroll(UUID id,String digits) throws Exception {
        return store.buy(id,EARS,digits.toCharArray(),digits.toCharArray()).player();
    }

    @Test void invalidAndMissingConfirmationCannotClaimAProfile() throws Exception {
        for (String bad:List.of("","012","01234"," 123","a234","１２３４")) {
            assertThrows(ProfileRepository.PinRejected.class,() -> enroll(first,bad));
        }
        assertThrows(ProfileRepository.PinRejected.class,() -> store.buy(first,EARS,null,null));
        assertThrows(ProfileRepository.PinRejected.class,() -> store.buy(first,EARS,"0071".toCharArray(),null));
        assertThrows(ProfileRepository.PinRejected.class,() -> store.buy(first,EARS,"0071".toCharArray(),"0072".toCharArray()));
        assertFalse(store.hasPin(first));
        assertEquals(500,store.paws(first));
        assertNull(store.wear(first,CROWN).equipped());
    }

    @Test void profileBoundAndPersistentWithoutChangingWearOrPaidAnswers() throws Exception {
        assertNull(enroll(first,"0071").equipped());
        enroll(second,"4291");
        store=new ProfileStore(new DatabaseManager(home));
        assertThrows(ProfileRepository.PinRejected.class,() -> store.buy(second,HAT,"0071".toCharArray(),null));
        assertThrows(ProfileRepository.PinRejected.class,() -> enrollAnother(second));
        assertEquals(475,store.paws(second));
        assertEquals(435,store.buy(second,HAT,"4291".toCharArray(),null).player().paws());
        assertEquals(435,store.buy(second,HAT,"4291".toCharArray(),null).player().paws());
        assertEquals(HAT,store.wear(second,HAT).equipped());
        assertTrue(store.pay(second,3));
        assertNull(store.wear(second,null).equipped());
        assertEquals(432,store.paws(second));
        assertEquals(475,store.paws(first));
    }

    private void enrollAnother(UUID id) throws Exception {
        store.buy(id,HAT,"0071".toCharArray(),"0071".toCharArray());
    }

    @Test void fiveAttemptsLockOnlyThisPlayerAcrossRestartAndExpire() throws Exception {
        enroll(first,"0081");
        for (int n=1;n<=5;n++) {
            var failure=assertThrows(ProfileRepository.PinRejected.class,
                    () -> store.buy(first,HAT,"0000".toCharArray(),null));
            assertEquals(n==5,failure.locked);
            store=new ProfileStore(new DatabaseManager(home));
        }
        assertTrue(assertThrows(ProfileRepository.PinRejected.class,
                () -> store.buy(first,HAT,"0081".toCharArray(),null)).locked);
        assertEquals(475,store.paws(first));
        assertEquals(475,enroll(second,"0081").paws());
        db.transaction(c -> {
            try (var s=c.createStatement();var r=s.executeQuery("SELECT * FROM shop_pin_credentials ORDER BY locked_until DESC")) {
                assertTrue(r.next());
                long remaining=r.getLong("locked_until")-System.currentTimeMillis();
                assertTrue(remaining>45000 && remaining<=60000);
                byte[] hash=r.getBytes("pin_hash"),salt=r.getBytes("salt");
                assertEquals(32,hash.length);
                assertEquals(16,salt.length);
                assertTrue(r.next());
                assertFalse(Arrays.equals(hash,r.getBytes("pin_hash")));
                assertFalse(Arrays.equals(salt,r.getBytes("salt")));
            }
            DatabaseManager.update(c,"UPDATE shop_pin_credentials SET locked_until=1 WHERE profile_id=?",first.toString());
            return null;
        });
        assertEquals(435,store.buy(first,HAT,"0081".toCharArray(),null).player().paws());
    }

    @Test void staleBalanceAndDuplicateCannotReportAnotherPayment() throws Exception {
        var stale=store.profiles().stream().filter(p->p.id().equals(first)).findFirst().orElseThrow();
        assertTrue(stale.canBuy(CROWN));
        assertTrue(store.pay(first,450));
        var result=store.buy(first,CROWN,"0174".toCharArray(),"0174".toCharArray());
        assertFalse(result.charged());
        assertFalse(store.hasPin(first));
        assertEquals(50,result.player().paws());
        assertTrue(result.player().owned().isEmpty());
        assertEquals(25,enroll(first,"0174").paws());
        var duplicate=store.buy(first,EARS,"0174".toCharArray(),null);
        assertFalse(duplicate.charged());
        assertEquals(25,duplicate.player().paws());
    }

    @Test void competingFirstPurchasesCannotReplaceTheWinningCredential() throws Exception {
        var start=new java.util.concurrent.CyclicBarrier(2);
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var calls=new ArrayList<java.util.concurrent.Future<Boolean>>();
            for (var item:List.of(EARS,HAT)) calls.add(pool.submit(() -> {
                char[] digits=(item==EARS?"7302":"8395").toCharArray();
                start.await(10,java.util.concurrent.TimeUnit.SECONDS);
                try { return store.buy(first,item,digits,digits.clone()).charged(); }
                catch (ProfileRepository.PinRejected rejected) { return false; }
            }));
            boolean ears=calls.get(0).get();
            assertNotEquals(ears,calls.get(1).get());
            var item=ears?EARS:HAT;
            store=new ProfileStore(new DatabaseManager(home));
            assertEquals(500-item.price,store.paws(first));
            assertThrows(ProfileRepository.PinRejected.class,
                    () -> store.buy(first,STARS,(ears?"8395":"7302").toCharArray(),null));
            var result=store.buy(first,STARS,(ears?"7302":"8395").toCharArray(),null);
            assertEquals(Set.of(item,STARS),result.player().owned());
            assertEquals(500-item.price-STARS.price,result.player().paws());
        } finally { pool.shutdownNow(); }
    }

    @Test void prePinDatabaseKeepsLegacyOwnershipAndEquipment() throws Exception {
        db.transaction(c -> {
            DatabaseManager.update(c,"DROP TABLE shop_pin_credentials");
            DatabaseManager.update(c,"INSERT INTO games VALUES(91,'before shop PIN','easy',42)");
            for (String old:List.of("HAT","STARS","CAPE","ARMOUR","CROWN"))
                DatabaseManager.update(c,"INSERT INTO owned_cosmetics VALUES(?,?)",first.toString(),old);
            DatabaseManager.update(c,"UPDATE player_profiles SET equipped='CROWN' WHERE id=?",first.toString());
            return null;
        });
        var upgraded=new DatabaseManager(home);
        assertEquals(91,upgraded.highestGameId());
        store=new ProfileStore(upgraded);
        assertFalse(store.hasPin(first));
        var updated=enroll(first,"0361");
        assertEquals(EnumSet.allOf(ShopItem.class),updated.owned());
        assertEquals(CROWN,updated.equipped());
        assertEquals(475,updated.paws());
        assertTrue(new ProfileStore(new DatabaseManager(home)).profiles().contains(updated));
    }
}
