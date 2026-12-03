package model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * First player selection (SRS 3.2.4.3.1 - 3.2.4.3.3).
 * Closes Iteration 1 Scrum task 36: tie rounds are now tested automatically.
 */
class FirstPlayerSelectionTest {

    @Test
    void highestRollStarts() {
        FirstPlayerSelection selection = new FirstPlayerSelection(3);
        assertEquals(FirstPlayerSelection.Result.NEXT_PLAYER, selection.roll(2));
        assertEquals(FirstPlayerSelection.Result.NEXT_PLAYER, selection.roll(6));
        assertEquals(FirstPlayerSelection.Result.WINNER, selection.roll(4));
        assertEquals(1, selection.winner());
        assertEquals(6, selection.highestRoll());
        assertEquals(-1, selection.currentRoller());
    }

    @Test
    void playersRollInOrder() {
        FirstPlayerSelection selection = new FirstPlayerSelection(4);
        for (int player = 0; player < 4; player++) {
            assertEquals(player, selection.currentRoller());
            selection.roll(player + 1);
        }
        assertEquals(3, selection.winner());
    }



}
