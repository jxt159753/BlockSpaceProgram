package io.github.jxt159753.blockspaceprogram.client;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightInput.*;
import static org.junit.Assert.assertEquals;

public class FlightInputPacketsTest {
    private final List<Integer> packets = new ArrayList<>();

    @Test
    public void cutoffTapAndStageTapSurviveAReleasedSample() {
        FlightInputPackets.send(0, 0, 0, true, 1, packets::add);

        assertEquals(List.of(0, CUTOFF, 0, STAGE, 0), packets);
    }

    @Test
    public void multiplePressesPreserveHeldControlsAndThrottleTaps() {
        int held = CUTOFF | PITCH_UP;
        FlightInputPackets.send(held, 2, 1, true, 2, packets::add);

        assertEquals(List.of(held | THROTTLE_UP_PRESS | THROTTLE_DOWN_PRESS, held | THROTTLE_UP_PRESS,
                held | STAGE, held, held | STAGE, held), packets);
        packets.clear();

        FlightInputPackets.send(held, 0, 0, false, 0, packets::add);

        assertEquals(List.of(held), packets);
    }
}
