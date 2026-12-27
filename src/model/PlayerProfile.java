package model;

import java.text.Normalizer;
import java.util.*;

public record PlayerProfile(UUID id, String name, long paws, Set<ShopItem> owned, ShopItem equipped, long wins) {
    public PlayerProfile(UUID id,String name,long paws,Set<ShopItem> owned,ShopItem equipped) {
        this(id,name,paws,owned,equipped,0);
    }
    public PlayerProfile {
        Objects.requireNonNull(id);
        name = clean(name);
        owned = Set.copyOf(owned);
        if (paws < 0 || wins<0 || equipped != null && !owned.contains(equipped))
            throw new IllegalArgumentException("Invalid profile");
    }

    public static String clean(String input) {
        if (input==null) throw new IllegalArgumentException("Missing name");
        String name = Normalizer.normalize(input.strip(), Normalizer.Form.NFC);
        if (name.length() > 24 || name.regionMatches(true,0,"<html>",0,6)
                || name.codePoints().anyMatch(c -> Character.isISOControl(c) || Character.getType(c)==Character.SURROGATE)
                || name.codePoints().allMatch(c -> Character.isSpaceChar(c) || Character.getType(c)==Character.FORMAT))
            throw new IllegalArgumentException("Invalid player name");
        return name;
    }

    public static String key(String name) {
        return Normalizer.normalize(clean(name), Normalizer.Form.NFKC).strip().toUpperCase(Locale.ROOT);
    }

    public static boolean placeholder(String name) {
        return key(name).matches("(?:PLAYER|שחקן)\\s*\\d+");
    }

    public long missing(ShopItem item) { return Math.max(0, item.price - paws); }
    public boolean canBuy(ShopItem item) { return !owned.contains(item) && missing(item)==0; }
    public boolean canWear(ShopItem item) { return item==null || owned.contains(item); }
    @Override public String toString() { return name; }
}
