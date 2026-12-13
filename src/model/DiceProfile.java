package model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;

/** Dice configuration and its equally likely outcomes, including duplicate distances. */
public enum DiceProfile {
    STANDARD(1, false),
    BOOST(3, false),
    ULTRA_BOOST(6, true);

    private static final int REGULAR_SIDES = 6;
    private final int specialSides;
    private final boolean ultraBoost;
    private final List<DiceRoll> outcomes;

    DiceProfile(int specialSides, boolean ultraBoost) {
        this.specialSides = specialSides;
        this.ultraBoost = ultraBoost;
        outcomes = allOutcomes();
    }

    /**
     * Every pair of regular and special die faces, regular die first, each one equally likely.
     * Needs {@code specialSides} and {@code ultraBoost} to be set already.
     */
    private List<DiceRoll> allOutcomes() {
        var rolls = new ArrayList<DiceRoll>();
        for (int regular = 1; regular <= REGULAR_SIDES; regular++) {
            for (int special = 1; special <= specialSides; special++) {
                rolls.add(outcome(regular, special));
            }
        }
        return List.copyOf(rolls);
    }

    public boolean hasSpecialDie() {
        return specialSides > 1;
    }

    public boolean isUltraBoost() {
        return ultraBoost;
    }

    public List<DiceRoll> outcomes() {
        return outcomes;
    }

    public DiceRoll roll(Random random) {
        int regular = Objects.requireNonNull(random).nextInt(REGULAR_SIDES) + 1;
        int special = hasSpecialDie() ? random.nextInt(specialSides) + 1 : 1;
        return outcome(regular, special);
    }

    private DiceRoll outcome(int regular, int special) {
        int multiplier = hasSpecialDie() ? special - 1 : 1;
        return new DiceRoll(regular, special, multiplier, regular * multiplier, isUltraBoost());
    }
}
