package model;

import java.util.Random;

/** Medium = normal d6 and a d3 Boost multiplier (N - 1). */
public final class BoostDiceStrategy implements DiceStrategy {
    @Override
    public DiceProfile profile() {
        return DiceProfile.BOOST;
    }

    @Override
    public DiceRoll roll(Random random) {
        return profile().roll(random);
    }
}
