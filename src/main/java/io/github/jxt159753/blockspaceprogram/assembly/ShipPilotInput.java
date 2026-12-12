package io.github.jxt159753.blockspaceprogram.assembly;

import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightInput.*;

/** Accumulates the pilot's packets between server control ticks. */
final class ShipPilotInput {
    private static final int INPUT_TIMEOUT = 10;

    private int heldKeys;
    private int pressedKeys;
    private int pendingStages;
    private int throttleUpPresses;
    private int throttleDownPresses;
    private long expiresAt = Long.MIN_VALUE;

    void update(int keys, long gameTime) {
        int held = keys & ~THROTTLE_PRESSES;
        int pressed = held & ~heldKeys;
        pressedKeys |= pressed & ~STAGE;
        if ((pressed & STAGE) != 0) {
            pendingStages++;
        }
        heldKeys = held;
        throttleUpPresses += Integer.bitCount(keys & THROTTLE_UP_PRESS);
        throttleDownPresses += Integer.bitCount(keys & THROTTLE_DOWN_PRESS);
        expiresAt = gameTime + INPUT_TIMEOUT;
    }

    int heldKeys() {
        return heldKeys;
    }

    boolean stagePending() {
        return pendingStages > 0;
    }

    int throttleKeys() {
        return heldKeys | (pressedKeys & CUTOFF);
    }

    Tick consume(long gameTime, boolean canStage) {
        if (gameTime >= expiresAt) {
            heldKeys = releaseHeldKeys(heldKeys);
            clearPresses();
            pendingStages = 0;
        }
        int pressed = pressedKeys;
        if (canStage && stagePending()) {
            pendingStages--;
            pressed |= STAGE;
        }
        var tick = new Tick(throttleKeys(), pressed, throttleUpPresses, throttleDownPresses);
        clearPresses();
        return tick;
    }

    void clear() {
        heldKeys = 0;
        clearPresses();
        pendingStages = 0;
        expiresAt = Long.MIN_VALUE;
    }

    private void clearPresses() {
        pressedKeys = 0;
        throttleUpPresses = 0;
        throttleDownPresses = 0;
    }

    void copyForSeparation(ShipPilotInput source) {
        heldKeys = source.heldKeys;
        pendingStages = source.pendingStages;
        expiresAt = source.expiresAt;
    }

    void copyFrom(ShipPilotInput source) {
        heldKeys = source.heldKeys;
        pressedKeys = source.pressedKeys;
        pendingStages = source.pendingStages;
        throttleUpPresses = source.throttleUpPresses;
        throttleDownPresses = source.throttleDownPresses;
        expiresAt = source.expiresAt;
    }

    void copyForHandoff(ShipPilotInput source, long sourceTime, long targetTime) {
        copyFrom(source);
        expiresAt = source.expiresAt > sourceTime ? targetTime + source.expiresAt - sourceTime : Long.MIN_VALUE;
    }

    record Tick(int throttleKeys, int pressedKeys, int throttleUpPresses, int throttleDownPresses) {
        boolean pressed(int key) {
            return (pressedKeys & key) != 0;
        }

        boolean throttlePressed() {
            return pressed(THROTTLE_HELD) || throttleUpPresses > 0 || throttleDownPresses > 0;
        }
    }
}
