package database;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.UUID;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Called only from the shop's immediate write transaction. */
final class ShopPin {
    private static final int ITERATIONS=600_000;
    private static final SecureRandom RANDOM=new SecureRandom();
    enum Decision { ACCEPT, REJECT, LOCKED }

    private ShopPin() {}

    static boolean exists(Connection c, UUID id) throws SQLException {
        try (var s=c.prepareStatement("SELECT 1 FROM shop_pin_credentials WHERE profile_id=?")) {
            s.setString(1,id.toString());
            try (var row=s.executeQuery()) { return row.next(); }
        }
    }

    private static boolean valid(char[] pin) {
        if (pin==null || pin.length!=4) return false;
        for (char ch:pin) if (ch<'0' || ch>'9') return false;
        return true;
    }

    private static byte[] derive(char[] pin, byte[] salt, int rounds) throws SQLException {
        var spec=new PBEKeySpec(pin,salt,rounds,256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException failure) {
            throw new SQLException("PIN verification unavailable",failure);
        } finally { spec.clearPassword(); }
    }

    static Decision authorize(Connection c, UUID id, char[] pin, char[] confirmation) throws SQLException {
        if (!valid(pin)) return Decision.REJECT;
        String key=id.toString();
        if (!exists(c,id)) {
            if (!Arrays.equals(pin,confirmation)) return Decision.REJECT;
            byte[] salt=new byte[16];
            RANDOM.nextBytes(salt);
            DatabaseManager.update(c,"""
                    INSERT INTO shop_pin_credentials(profile_id,pin_hash,salt,iterations) VALUES(?,?,?,?)
                    """,key,derive(pin,salt,ITERATIONS),salt,ITERATIONS);
            return Decision.ACCEPT;
        }
        if (confirmation!=null) return Decision.REJECT; // stale enrollment can never replace an existing PIN
        int failures;
        boolean match;
        try (var s=c.prepareStatement("SELECT * FROM shop_pin_credentials WHERE profile_id=?")) {
            s.setString(1,key);
            try (var row=s.executeQuery()) {
                if (!row.next()) throw new SQLException("Missing purchase credential");
                if (row.getLong("locked_until")>System.currentTimeMillis()) return Decision.LOCKED;
                failures=row.getInt("failed_attempts");
                byte[] candidate=derive(pin,row.getBytes("salt"),row.getInt("iterations"));
                try { match=MessageDigest.isEqual(row.getBytes("pin_hash"),candidate); }
                finally { Arrays.fill(candidate,(byte)0); }
            }
        }
        boolean locked=!match && failures==4;
        DatabaseManager.update(c,"UPDATE shop_pin_credentials SET failed_attempts=?,locked_until=? WHERE profile_id=?",
                match || locked ? 0 : failures+1,locked ? System.currentTimeMillis()+60_000 : 0,key);
        return match ? Decision.ACCEPT : locked ? Decision.LOCKED : Decision.REJECT;
    }
}
