package model;

import java.util.Random;

/** Hard / surprise = normal d6 and an independent d6 UltraBoost die. */
public final class UltraBoostDiceStrategy implements DiceStrategy {
    @Override
    public DiceProfile profile() {
        return DiceProfile.ULTRA_BOOST;
    }

    @Override
    public DiceRoll roll(Random random) {
        return profile().roll(random);
    }
}
