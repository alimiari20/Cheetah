package database;

import model.*;
import java.sql.*;
import java.util.*;

public final class ProfileStore implements ProfileRepository {
    private final DatabaseManager db;

    public ProfileStore(DatabaseManager db) { this.db = Objects.requireNonNull(db); }

    @Override public List<PlayerProfile> profiles() throws DatabaseException {
        return db.read(c -> {
            var result = new ArrayList<PlayerProfile>();
            try (var s = c.createStatement(); var rows = s.executeQuery("""
                    SELECT id FROM player_profiles LEFT JOIN shop_recent ON profile=id
                    ORDER BY sequence DESC,name_key
                    """)) {
                while (rows.next()) result.add(load(c, UUID.fromString(rows.getString(1))));
            }
            return List.copyOf(result);
        });
    }

    @Override public void used(List<UUID> seats) throws DatabaseException {
        if (seats.isEmpty()) return;
        db.transaction(c -> {
            for (UUID id:seats) DatabaseManager.update(c,"""
                INSERT INTO shop_recent(profile,sequence)
                VALUES(?,(SELECT coalesce(max(sequence),0)+1 FROM shop_recent))
                ON CONFLICT(profile) DO UPDATE SET sequence=excluded.sequence
                """,id.toString());
            return null;
        });
        ProfileSync.snapshot(db);
    }

    private static long wins(Connection c,UUID id,String name) throws SQLException {
        long wins=0;
        try (var s=c.prepareStatement("""
                SELECT history_line FROM match_rewards JOIN shop_matches USING(match_id)
                WHERE profile=? AND paid=1
                """)) {
            s.setString(1,id.toString());
            try (var rows=s.executeQuery()) {
                while (rows.next()) if (HistoryRepository.wonReceipt(rows.getString(1),name)) wins++;
            }
        }
        return wins;
    }

    private static PlayerProfile load(Connection c, UUID id) throws SQLException {
        var owned = EnumSet.noneOf(ShopItem.class);
        try (var s = c.prepareStatement("SELECT item FROM owned_cosmetics WHERE profile=?")) {
            s.setString(1,id.toString());
            try (var rows = s.executeQuery()) {
                while (rows.next()) owned.add(ShopItem.valueOf(rows.getString(1)));
            }
        }
        try (var s = c.prepareStatement("SELECT name,paws,equipped FROM player_profiles WHERE id=?")) {
            s.setString(1,id.toString());
            try (var row = s.executeQuery()) {
                if (!row.next()) throw new SQLException("Missing profile");
                String item = row.getString(3);
                return new PlayerProfile(id,row.getString(1),row.getLong(2),owned,
                        item==null ? null : ShopItem.valueOf(item),wins(c,id,row.getString(1)));
            }
        }
    }

    private PlayerProfile change(DatabaseTransaction<PlayerProfile> work) throws DatabaseException {
        var result = db.transaction(work);
        ProfileSync.snapshot(db);
        return result;
    }

    @Override public PlayerProfile create(String input) throws DatabaseException {
        String name = PlayerProfile.clean(input);
        if (PlayerProfile.placeholder(name)) throw new IllegalArgumentException("Placeholder name");
        UUID id = UUID.randomUUID();
        return change(c -> {
            DatabaseManager.update(c,"INSERT INTO player_profiles(id,name,name_key) VALUES(?,?,?)",
                    id.toString(), name, PlayerProfile.key(name));
            return load(c,id);
        });
    }

    @Override public List<PlayerProfile> resolveNames(List<String> names) throws DatabaseException {
        var inputs=names.stream().map(PlayerProfile::clean).toList();
        if (inputs.stream().anyMatch(PlayerProfile::placeholder)
                || inputs.stream().map(PlayerProfile::key).distinct().count()!=inputs.size())
            throw new IllegalArgumentException("Invalid or duplicate player");
        var result=db.transaction(c -> {
            var players=new ArrayList<PlayerProfile>();
            try (var lookup=c.prepareStatement("SELECT id FROM player_profiles WHERE name_key=?")) {
                for (String name:inputs) {
                    String key=PlayerProfile.key(name);
                    DatabaseManager.update(c,"""
                        INSERT INTO player_profiles(id,name,name_key) VALUES(?,?,?)
                        ON CONFLICT(name_key) DO NOTHING
                        """,UUID.randomUUID().toString(),name,key);
                    lookup.setString(1,key);
                    try (var row=lookup.executeQuery()) {
                        if (!row.next()) throw new SQLException("Missing player");
                        players.add(load(c,UUID.fromString(row.getString(1))));
                    }
                }
            }
            return List.copyOf(players);
        });
        ProfileSync.snapshot(db);
        return result;
    }

    @Override public boolean hasPin(UUID id) throws DatabaseException {
        return db.read(c -> ShopPin.exists(c,id));
    }

    private record Purchase(PlayerProfile player, ShopPin.Decision decision) {}

    @Override public PurchaseResult buy(UUID id, ShopItem item, char[] pin, char[] confirmation)
            throws DatabaseException, PinRejected {
        if (id==null || item==null) throw new IllegalArgumentException("Missing purchase details");
        Purchase result=db.transaction(c -> {
            var before=load(c,id);
            if (!before.canBuy(item)) return new Purchase(before,null);
            var decision=ShopPin.authorize(c,id,pin,confirmation);
            if (decision!=ShopPin.Decision.ACCEPT) return new Purchase(null,decision);
            DatabaseManager.update(c,"UPDATE player_profiles SET paws=paws-? WHERE id=?",item.price,id.toString());
            DatabaseManager.update(c,"INSERT INTO owned_cosmetics VALUES(?,?)",id.toString(),item.name());
            return new Purchase(load(c,id),decision);
        });
        // Commit the attempt counter before reporting rejection. SQL failures roll back enrollment too.
        if (result.decision()!=null) ProfileSync.snapshot(db);
        if (result.player()==null) throw new PinRejected(result.decision()==ShopPin.Decision.LOCKED);
        return new PurchaseResult(result.player(),result.decision()==ShopPin.Decision.ACCEPT);
    }

    @Override public long paws(UUID id) throws DatabaseException {
        return db.read(c -> paws(c,id));
    }

    private static long paws(Connection c, UUID id) throws SQLException {
        try (var s = c.prepareStatement("SELECT paws FROM player_profiles WHERE id=?")) {
            s.setString(1,id.toString());
            try (var row = s.executeQuery()) {
                if (!row.next()) throw new SQLException("Missing profile");
                return row.getLong(1);
            }
        }
    }

    @Override public boolean pay(UUID id, int paws) throws DatabaseException {
        if (id==null || paws<=0) throw new IllegalArgumentException("Invalid payment");
        boolean paid = db.transaction(c -> {
            if (paws(c,id)<paws) return false;
            DatabaseManager.update(c,"UPDATE player_profiles SET paws=paws-? WHERE id=?",paws,id.toString());
            return true;
        });
        if (paid) ProfileSync.snapshot(db);
        return paid;
    }

    @Override public PlayerProfile wear(UUID id, ShopItem item) throws DatabaseException {
        if (id==null) throw new IllegalArgumentException("Missing profile");
        return change(c -> {
            var before = load(c,id);
            if (!before.canWear(item)) return before;
            DatabaseManager.update(c,"UPDATE player_profiles SET equipped=? WHERE id=?",
                    item==null ? null : item.name(),id.toString());
            return load(c,id);
        });
    }
}
