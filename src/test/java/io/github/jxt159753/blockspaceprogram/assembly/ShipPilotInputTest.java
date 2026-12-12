package io.github.jxt159753.blockspaceprogram.assembly;

import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightInput.*;
import static org.junit.Assert.*;

public class ShipPilotInputTest {
    private final ShipPilotInput input = new ShipPilotInput();

    @Test
    public void tapBetweenTicksSurvivesReleaseAndIsConsumedOnce() {
        input.update(STAGE | CUTOFF, 5);
        input.update(0, 5);
        assertTrue(input.stagePending());
        assertEquals(0, input.heldKeys());
        assertEquals(CUTOFF, input.throttleKeys());

        var tap = input.consume(5, true);
        assertTrue(tap.pressed(STAGE));
        assertEquals(CUTOFF, tap.throttleKeys());
        assertFalse(input.stagePending());
        assertEquals(0, input.throttleKeys());
        assertFalse(input.consume(6, true).pressed(STAGE));
    }

    @Test
    public void holdingCutoffKeepsItActiveButStagingNeedsAnotherPress() {
        int held = STAGE | CUTOFF | TOGGLE_RCS;
        input.update(held, 1);
        assertTrue(input.consume(1, true).pressed(STAGE));
        input.update(held, 2);
        var repeat = input.consume(2, true);
        assertFalse(repeat.pressed(STAGE | TOGGLE_RCS));
        assertEquals(held, repeat.throttleKeys());

        input.update(0, 3);
        assertEquals(0, input.consume(3, true).throttleKeys());
        input.update(STAGE, 4);
        assertTrue(input.consume(4, true).pressed(STAGE));
    }

    @Test
    public void twoStagePressesBeforeOneServerTickAdvanceOnSuccessiveTicks() {
        input.update(STAGE, 5);
        input.update(0, 5);
        input.update(STAGE, 5);
        input.update(0, 5);

        assertTrue(input.consume(5, true).pressed(STAGE));
        assertTrue(input.stagePending());
        assertTrue(input.consume(6, true).pressed(STAGE));
        assertFalse(input.stagePending());
        assertFalse(input.consume(7, true).pressed(STAGE));
    }

    @Test
    public void stagingWaitsWhilePhysicsIsFrozenAndExpiresWithPilotInput() {
        input.update(STAGE, 5);
        input.update(0, 5);
        assertFalse(input.consume(5, false).pressed(STAGE));
        assertTrue(input.stagePending());
        assertTrue(input.consume(6, true).pressed(STAGE));

        input.update(STAGE, 7);
        assertFalse(input.consume(7, false).pressed(STAGE));
        assertFalse(input.consume(17, true).pressed(STAGE));
        assertFalse(input.stagePending());
    }

    @Test
    public void throttleTapsAreCountedSeparatelyFromHeldKeys() {
        input.update(THROTTLE_UP_PRESS, 1);
        input.update(THROTTLE_DOWN_PRESS, 1);
        input.update(THROTTLE_UP_PRESS, 1);
        var taps = input.consume(1, true);
        assertEquals(2, taps.throttleUpPresses());
        assertEquals(1, taps.throttleDownPresses());
        assertTrue(taps.throttlePressed());
        assertEquals(0, input.heldKeys());

        input.update(THROTTLE_UP, 2);
        assertTrue(input.consume(2, true).throttlePressed());
        var held = input.consume(3, true);
        assertFalse(held.throttlePressed());
        assertEquals(THROTTLE_UP, held.throttleKeys());
    }

    @Test
    public void timeoutDropsPendingPressesButKeepsEdgeTriggeredKeysLatched() {
        input.update(STAGE | PITCH_UP, 2);
        assertTrue(input.consume(11, true).pressed(STAGE));
        assertEquals(STAGE | PITCH_UP, input.heldKeys());
        input.update(STAGE | PITCH_UP | TOGGLE_RCS | THROTTLE_UP_PRESS, 12);
        var timeout = input.consume(22, true);
        assertEquals(STAGE | TOGGLE_RCS, input.heldKeys());
        assertFalse(timeout.pressed(TOGGLE_RCS));
        assertFalse(timeout.throttlePressed());

        input.update(STAGE | TOGGLE_RCS, 23);
        assertFalse(input.consume(23, true).pressed(STAGE | TOGGLE_RCS));
    }

    @Test
    public void losingControlClearsBothHeldAndPendingInputForTheNextPilot() {
        input.update(STAGE | CUTOFF | PITCH_UP | THROTTLE_UP_PRESS | THROTTLE_DOWN_PRESS, 1);
        input.clear();
        assertEquals(0, input.heldKeys());
        assertFalse(input.stagePending());
        var empty = input.consume(1, true);
        assertEquals(0, empty.throttleKeys());
        assertFalse(empty.throttlePressed());
        input.update(STAGE, 2);
        assertTrue(input.consume(2, true).pressed(STAGE));
    }

    @Test
    public void handoffPreservesRemainingTimeAndSeparationKeepsQueuedStages() {
        input.update(STAGE | PITCH_UP, 10);
        input.update(PITCH_UP, 10);
        input.update(STAGE | PITCH_UP | THROTTLE_DOWN_PRESS, 10);
        var next = new ShipPilotInput();
        next.copyForHandoff(input, 18, 100);
        var transferred = next.consume(101, true);
        assertTrue(transferred.pressed(STAGE));
        assertEquals(1, transferred.throttleDownPresses());
        assertEquals(STAGE | PITCH_UP, transferred.throttleKeys());
        assertEquals(STAGE, next.consume(102, true).throttleKeys());

        assertTrue(input.consume(18, true).pressed(STAGE));
        input.update(STAGE | PITCH_UP | THROTTLE_DOWN_PRESS, 18);
        var primary = new ShipPilotInput();
        primary.copyForSeparation(input);
        assertEquals(STAGE | PITCH_UP, primary.heldKeys());
        var remaining = primary.consume(19, true);
        assertTrue(remaining.pressed(STAGE));
        assertEquals(0, remaining.throttleDownPresses());
        assertFalse(primary.stagePending());
        assertFalse(primary.consume(20, true).pressed(STAGE));
    }
}
