package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.PortKey;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDocking.PortPair;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.ThrottleMode;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightModeSelect.Category;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.Test;

import static org.junit.Assert.*;

public class ShipFlightModeSelectTest {
    @Test
    public void roundTripsAllModeIdsAndTargetPortPair() {
        var target = UUID.randomUUID();
        var ports = new PortPair(new PortKey(2, 7), new PortKey(1, 0));
        for (var mode : AttitudeMode.values()) {
            var payload = new ShipFlightModeSelect(1200, Category.ATTITUDE, mode.id(),
                    mode.needsTarget() ? target : null, mode.needsTarget() ? ports : null);
            assertEquals(mode, roundTrip(payload).attitudeMode());
        }
        for (var mode : ThrottleMode.values()) {
            var payload = new ShipFlightModeSelect(1200, Category.THROTTLE, mode.id(), null, null);
            assertEquals(mode, roundTrip(payload).throttleMode());
        }
    }

    @Test
    public void handlesMissingTargetsAndUnknownModesForServerValidation() {
        var noTarget = roundTrip(new ShipFlightModeSelect(10, Category.ATTITUDE, AttitudeMode.POINT_AT_TARGET.id(), null, null));
        assertNull(noTarget.target());
        assertNull(roundTrip(new ShipFlightModeSelect(10, Category.ATTITUDE, "vertical_speed", null, null)).attitudeMode());
        assertNull(roundTrip(new ShipFlightModeSelect(10, Category.THROTTLE, "radial_in", null, null)).throttleMode());
    }

    private static ShipFlightModeSelect roundTrip(ShipFlightModeSelect payload) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ShipFlightModeSelect.CODEC.encode(buffer, payload);
            var decoded = ShipFlightModeSelect.CODEC.decode(buffer);
            assertEquals(payload, decoded);
            assertEquals(0, buffer.readableBytes());
            return decoded;
        } finally {
            buffer.release();
        }
    }
}
