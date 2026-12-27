package model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What the screens call a computer player, and the names that saved matches depend on. */
class ComputerNameTest {
    @Test
    void aComputerIsARobotCheetahWithItsLevel() {
        assertEquals("Robot Cheetah • Easy", AiLevel.EASY.toString());
        assertEquals("Robot Cheetah • Medium", AiLevel.MEDIUM.toString());
        assertEquals("Robot Cheetah • Hard", AiLevel.HARD.toString());
        assertEquals("Player", AiLevel.HUMAN.toString());
    }

    @Test
    void aTeammateAgainstTheCheetahIsNotCalledACheetah() {
        assertEquals("Computer: Medium", AiLevel.MEDIUM.label(true));
        assertEquals("Player", AiLevel.HUMAN.label(true));
    }

    @Test
    void savedMatchesStillFindTheirPlayers() {
        for (String saved : new String[]{"HUMAN", "EASY", "MEDIUM", "HARD"})
            assertEquals(saved, AiLevel.valueOf(saved).name());
    }
}
