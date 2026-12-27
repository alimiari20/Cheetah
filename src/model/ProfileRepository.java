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
    PlayerProfile buy(UUID id, ShopItem item) throws IOException;
    /** The paws this player has now. */
    default long paws(UUID id) throws IOException {
        return profiles().stream().filter(profile -> profile.id().equals(id)).findFirst()
                .orElseThrow(() -> new IOException("Missing profile")).paws();
    }
    /** Takes this many paws, or nothing at all when there are too few. */
    default boolean pay(UUID id, int paws) throws IOException { throw new IOException("Payments are unavailable"); }
    PlayerProfile wear(UUID id, ShopItem item) throws IOException;
}
