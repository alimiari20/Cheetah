package model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Model for choosing the first player (SRS 3.2.4.3.1 - 3.2.4.3.3, Iteration 1 Scrum task 36).
 * Every player rolls one die; the highest roll starts. When several players share the highest
 * roll, only those players roll again in a new round, until exactly one player is left.
 *
 * The rules live here in the model (MVC); FirstPlayerDialog only shows them.
 */
public final class FirstPlayerSelection {

    /** What happened after a roll. */
    public enum Result { NEXT_PLAYER, TIE, WINNER }

    private final int[] rolls;
    private final List<Integer> contenders = new ArrayList<>();
    private int turn;
    private int round = 1;
    private int winner = -1;
    private boolean tieRound;

    public FirstPlayerSelection(int players) {
        if (players < 2 || players > 4) {
            throw new IllegalArgumentException("A game needs 2 to 4 players, not " + players);
        }
        rolls = new int[players];
        for (int i = 0; i < players; i++) contenders.add(i);
    }

    /** Index of the player who must roll now, or -1 when the starter is already known. */
    public int currentRoller() {
        return finished() ? -1 : contenders.get(turn);
    }

    /** Records the die result of the current player and moves the selection forward. */
    public Result roll(int die) {
        if (finished()) throw new IllegalStateException("The first player was already chosen");
        if (die < 1 || die > 6) throw new IllegalArgumentException("A die shows 1 to 6, not " + die);
        rolls[contenders.get(turn)] = die;
        turn++;
        if (turn < contenders.size()) return Result.NEXT_PLAYER;

        List<Integer> tied = playersWithHighestRoll();
        if (tied.size() == 1) {
            winner = tied.get(0);
            tieRound = false;
            return Result.WINNER;
        }
        startTieRound(tied);
        return Result.TIE;
    }

    /** Starts a new round in which only the tied players roll again, from the first of them, with their dice cleared. */
    private void startTieRound(List<Integer> tied) {
        round++;
        tieRound = true;
        contenders.clear();
        contenders.addAll(tied);
        turn = 0;
        for (int player : tied) rolls[player] = 0;
    }

    /** The players of the current round who rolled its highest die, in turn order. */
    private List<Integer> playersWithHighestRoll() {
        int high = highestRoll();
        List<Integer> tied = new ArrayList<>();
        for (int player : contenders) if (rolls[player] == high) tied.add(player);
        return tied;
    }

    /** Highest die among the players of the current round (0 if nobody rolled yet). */
    public int highestRoll() {
        int high = 0;
        for (int player : contenders) high = Math.max(high, rolls[player]);
        return high;
    }

    public boolean finished() { return winner >= 0; }
    public int winner() { return winner; }
    public int round() { return round; }
    public boolean tieRound() { return tieRound; }

    /** Die shown for a player in the current round (0 = has not rolled yet). */
    public int rollOf(int player) { return rolls[player]; }

    /** Players who still take part in the current round. */
    public List<Integer> contenders() { return Collections.unmodifiableList(contenders); }

    /** True when the player is still in the current round. */
    public boolean isContender(int player) { return contenders.contains(player); }
}
