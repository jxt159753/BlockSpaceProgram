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

        var tap = input.consume(5);
        assertTrue(tap.pressed(STAGE));
        assertEquals(CUTOFF, tap.throttleKeys());
        assertFalse(input.stagePending());
        assertEquals(0, input.throttleKeys());
        assertFalse(input.consume(6).pressed(STAGE));
    }

    @Test
    public void holdingCutoffKeepsItActiveButStagingNeedsAnotherPress() {
        int held = STAGE | CUTOFF | TOGGLE_RCS;
        input.update(held, 1);
        assertTrue(input.consume(1).pressed(STAGE));
        input.update(held, 2);
        var repeat = input.consume(2);
        assertFalse(repeat.pressed(STAGE | TOGGLE_RCS));
        assertEquals(held, repeat.throttleKeys());

        input.update(0, 3);
        assertEquals(0, input.consume(3).throttleKeys());
        input.update(STAGE, 4);
        assertTrue(input.consume(4).pressed(STAGE));
    }

    @Test
    public void throttleTapsAreCountedSeparatelyFromHeldKeys() {
        input.update(THROTTLE_UP_PRESS, 1);
        input.update(THROTTLE_DOWN_PRESS, 1);
        input.update(THROTTLE_UP_PRESS, 1);
        var taps = input.consume(1);
        assertEquals(2, taps.throttleUpPresses());
        assertEquals(1, taps.throttleDownPresses());
        assertTrue(taps.throttlePressed());
        assertEquals(0, input.heldKeys());

        input.update(THROTTLE_UP, 2);
        assertTrue(input.consume(2).throttlePressed());
        var held = input.consume(3);
        assertFalse(held.throttlePressed());
        assertEquals(THROTTLE_UP, held.throttleKeys());
    }

    @Test
    public void timeoutDropsPendingPressesButKeepsEdgeTriggeredKeysLatched() {
        input.update(STAGE | PITCH_UP, 2);
        assertTrue(input.consume(11).pressed(STAGE));
        assertEquals(STAGE | PITCH_UP, input.heldKeys());
        input.update(STAGE | PITCH_UP | TOGGLE_RCS | THROTTLE_UP_PRESS, 12);
        var timeout = input.consume(22);
        assertEquals(STAGE | TOGGLE_RCS, input.heldKeys());
        assertFalse(timeout.pressed(TOGGLE_RCS));
        assertFalse(timeout.throttlePressed());

        input.update(STAGE | TOGGLE_RCS, 23);
        assertFalse(input.consume(23).pressed(STAGE | TOGGLE_RCS));
    }

    @Test
    public void losingControlClearsBothHeldAndPendingInputForTheNextPilot() {
        input.update(STAGE | CUTOFF | PITCH_UP | THROTTLE_UP_PRESS | THROTTLE_DOWN_PRESS, 1);
        input.clear();
        assertEquals(0, input.heldKeys());
        assertFalse(input.stagePending());
        var empty = input.consume(1);
        assertEquals(0, empty.throttleKeys());
        assertFalse(empty.throttlePressed());
        input.update(STAGE, 2);
        assertTrue(input.consume(2).pressed(STAGE));
    }

    @Test
    public void handoffPreservesRemainingTimeAndSeparationOnlyCarriesHeldKeys() {
        input.update(STAGE | PITCH_UP | THROTTLE_DOWN_PRESS, 10);
        var next = new ShipPilotInput();
        next.copyForHandoff(input, 18, 100);
        var transferred = next.consume(101);
        assertTrue(transferred.pressed(STAGE));
        assertEquals(1, transferred.throttleDownPresses());
        assertEquals(STAGE | PITCH_UP, transferred.throttleKeys());
        assertEquals(STAGE, next.consume(102).throttleKeys());

        var primary = new ShipPilotInput();
        primary.copyHeldFrom(input);
        assertEquals(STAGE | PITCH_UP, primary.heldKeys());
        assertFalse(primary.stagePending());
        assertEquals(0, primary.consume(19).throttleDownPresses());
        assertEquals(STAGE, primary.consume(20).throttleKeys());
    }
}
