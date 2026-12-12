package io.github.jxt159753.blockspaceprogram.client;

import java.util.function.IntConsumer;

import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightInput.*;

final class FlightInputPackets {
    static void send(int heldKeys, int upPresses, int downPresses, boolean cutoffPressed, int stagePresses,
            IntConsumer sendPacket) {
        int packets = Math.max(1, Math.max(upPresses, downPresses));
        for (int index = 0; index < packets; index++) {
            int presses = (index < upPresses ? THROTTLE_UP_PRESS : 0)
                    | (index < downPresses ? THROTTLE_DOWN_PRESS : 0);
            sendPacket.accept(heldKeys | presses);
        }
        // Send the held state before pulsing either key, in case the server still has its previous press latched.
        if (cutoffPressed && (heldKeys & CUTOFF) == 0) {
            sendPacket.accept(heldKeys | CUTOFF);
            sendPacket.accept(heldKeys);
        }
        for (int index = 0; index < stagePresses; index++) {
            sendPacket.accept(heldKeys | STAGE);
            sendPacket.accept(heldKeys);
        }
    }
}
