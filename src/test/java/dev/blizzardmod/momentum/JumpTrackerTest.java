package dev.blizzardmod.momentum;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class JumpTrackerTest {
    private final JumpTracker jump = new JumpTracker();

    private void takeOff(boolean sprinting) {
        jump.update(true, false, sprinting, 5, Double.NaN);
    }

    private void air(boolean sprinting) {
        jump.update(false, false, sprinting, 5, Double.NaN);
    }

    private void ground(boolean sprinting) {
        jump.update(false, true, sprinting, 5, Double.NaN);
    }

    @Test
    void countsTheTicksUntilASprintStartedInTheAir() {
        takeOff(false);
        air(false);
        air(true);

        assertEquals(JumpTracker.Sprint.LATE, jump.sprint());
        assertEquals(2, jump.lateTicks());
    }

    @Test
    void sprintStartedOnTheGroundInAChainCountsAsBeforeTheTakeoff() {
        takeOff(false);
        air(false);
        ground(false);
        ground(true);
        takeOff(true);

        assertEquals(JumpTracker.Sprint.BEFORE, jump.sprint());
        air(true);
        assertEquals(JumpTracker.Sprint.BEFORE, jump.sprint());
    }

    @Test
    void keepsTheLateResultInTheNextJumpOfAChain() {
        takeOff(false);
        air(true);
        ground(true);
        takeOff(true);

        assertEquals(JumpTracker.Sprint.LATE, jump.sprint());
        assertEquals(1, jump.lateTicks());
    }

    @Test
    void doesNotJudgeAChainThatIsAlreadySprinting() {
        takeOff(true);
        air(true);
        ground(true);
        takeOff(true);

        assertEquals(JumpTracker.Sprint.NONE, jump.sprint());
    }
}
