package model;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

/** All operations return committed state. Null appearance restores the original hero. */
public interface ProfileRepository {
    List<PlayerProfile> profiles() throws IOException;
    default void used(List<UUID> seats) throws IOException {}
    PlayerProfile create(String name) throws IOException;
    /** Resolve a validated set of human names together, in seat order. */
    List<PlayerProfile> resolveNames(List<String> names) throws IOException;
    boolean hasPin(UUID id) throws IOException;
    /** Report what this transaction did even if the caller had a stale wallet. */
    record PurchaseResult(PlayerProfile player, boolean charged) {}
    /** Confirmation is required for enrollment. On subsequent purchases it must be absent. */
    PurchaseResult buy(UUID id, ShopItem item, char[] pin, char[] confirmation) throws IOException;

    final class PinRejected extends IOException {
        private static final long serialVersionUID = 1L;
        public final boolean locked;
        public PinRejected(boolean locked) { super("Purchase declined"); this.locked=locked; }
    }
    /** The paws this player has now. */
    default long paws(UUID id) throws IOException {
        return profiles().stream().filter(profile -> profile.id().equals(id)).findFirst()
                .orElseThrow(() -> new IOException("Missing profile")).paws();
    }
    /** Takes this many paws, or nothing at all when there are too few. */
    default boolean pay(UUID id, int paws) throws IOException { throw new IOException("Payments are unavailable"); }
    PlayerProfile wear(UUID id, ShopItem item) throws IOException;
}
