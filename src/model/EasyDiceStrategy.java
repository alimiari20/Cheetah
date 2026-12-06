package model;

import java.util.Random;

/** Easy = a single fair six-sided die. */
public final class EasyDiceStrategy implements DiceStrategy {
    @Override
    public DiceRoll roll(Random random) {
        return profile().roll(random);
    }
}
