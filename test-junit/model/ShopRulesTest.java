package model;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ShopRulesTest {
    @Test void amounts() {
        assertEquals(5, RewardRules.total(1,false,false,Difficulty.MEDIUM,2));
        assertEquals(20, RewardRules.total(0,true,true,Difficulty.MEDIUM,2));
        assertEquals(5, RewardRules.total(0,false,true,Difficulty.MEDIUM,2));
        assertEquals(0, RewardRules.total(0,true,false,Difficulty.MEDIUM,2));
        assertEquals(40, RewardRules.total(4,true,true,Difficulty.MEDIUM,2));
    }

    @Test void catalogAndOwnership() {
        assertArrayEquals(new int[]{25,40,60,80,110,150},Arrays.stream(ShopItem.values()).mapToInt(i->i.price).toArray());
        assertEquals(6, ShopItem.values().length);
        var player = new PlayerProfile(UUID.randomUUID(),"Robin",25,Set.of(),null);
        assertTrue(player.canBuy(ShopItem.EARS));
        assertFalse(player.canWear(ShopItem.EARS));
        assertEquals(125, player.missing(ShopItem.CROWN));
        assertEquals(PlayerProfile.key(" Robin "),PlayerProfile.key("robin"));
        assertThrows(IllegalArgumentException.class, () -> PlayerProfile.clean("  "));
    }

    @Test void oneProfileOnlyEarnsAnswers() {
        for (Difficulty difficulty:Difficulty.values()) {
            assertEquals(5,RewardRules.total(1,true,true,difficulty,1));
            assertEquals(0,RewardRules.total(0,false,true,difficulty,1));
            assertEquals(10,RewardRules.total(2,true,false,difficulty,2));
            assertEquals(5,RewardRules.total(0,false,true,difficulty,2));
        }
        assertEquals(10,RewardRules.total(0,true,true,Difficulty.EASY,2));
        assertEquals(20,RewardRules.total(0,true,true,Difficulty.MEDIUM,2));
        assertEquals(40,RewardRules.total(0,true,true,Difficulty.HARD,2));
    }
}
