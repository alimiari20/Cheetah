package model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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

    @Test
    void onlyTiedPlayersRollAgain() {
        FirstPlayerSelection selection = new FirstPlayerSelection(4);
        selection.roll(5);
        selection.roll(3);
        selection.roll(5);
        assertEquals(FirstPlayerSelection.Result.TIE, selection.roll(1));

        assertTrue(selection.tieRound());
        assertEquals(2, selection.round());
        assertEquals(List.of(0, 2), selection.contenders());
        assertFalse(selection.isContender(1));
        assertEquals(0, selection.rollOf(0), "tied players start the new round without a die");
        assertEquals(0, selection.currentRoller());

        selection.roll(2);
        assertEquals(2, selection.currentRoller());
        assertEquals(FirstPlayerSelection.Result.WINNER, selection.roll(4));
        assertEquals(2, selection.winner());
    }

    @Test
    void tieRoundsRepeatUntilOnePlayerIsLeft() {
        FirstPlayerSelection selection = new FirstPlayerSelection(2);
        selection.roll(6);
        assertEquals(FirstPlayerSelection.Result.TIE, selection.roll(6));
        selection.roll(3);
        assertEquals(FirstPlayerSelection.Result.TIE, selection.roll(3));
        assertEquals(3, selection.round());
        selection.roll(1);
        assertEquals(FirstPlayerSelection.Result.WINNER, selection.roll(2));
        assertEquals(1, selection.winner());
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 4})
    void repeatedFullRosterTiesNarrowWithoutReinstatingEliminatedPlayers(int players) {
        var selection = new FirstPlayerSelection(players);
        for (int round = 1; round <= 2; round++) {
            assertEquals(round, selection.round());
            for (int i = 0; i < players; i++) {
                assertEquals(i, selection.currentRoller());
                assertEquals(i == players - 1 ? FirstPlayerSelection.Result.TIE
                        : FirstPlayerSelection.Result.NEXT_PLAYER, selection.roll(6));
            }
        }
        for (int i = 0; i < players; i++) {
            assertEquals(i, selection.currentRoller());
            selection.roll(i == 0 || i == players - 1 ? 4 : 3);
        }
        assertEquals(List.of(0, players - 1), selection.contenders());
        assertEquals(4, selection.round());
        assertEquals(FirstPlayerSelection.Result.NEXT_PLAYER, selection.roll(2));
        assertEquals(players - 1, selection.currentRoller());
        assertEquals(FirstPlayerSelection.Result.WINNER, selection.roll(5));
        assertEquals(players - 1, selection.winner());
        assertEquals(-1, selection.currentRoller());
    }

    @Test
    void invalidInputIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new FirstPlayerSelection(1));
        assertThrows(IllegalArgumentException.class, () -> new FirstPlayerSelection(5));
        FirstPlayerSelection selection = new FirstPlayerSelection(2);
        assertThrows(IllegalArgumentException.class, () -> selection.roll(0));
        assertThrows(IllegalArgumentException.class, () -> selection.roll(7));
        selection.roll(4);
        selection.roll(1);
        assertThrows(IllegalStateException.class, () -> selection.roll(3));
    }
}
