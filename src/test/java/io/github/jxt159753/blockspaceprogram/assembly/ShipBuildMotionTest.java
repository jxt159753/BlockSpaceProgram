package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;

import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight.Motion;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.Test;

public class ShipBuildMotionTest {
    @Test
    public void heldBodyAdvancesWithConstantWorldLinearAndAngularVelocity() {
        var start = new Motion(new Vec3(10, 50, 100), new Vec3(5, -4, 3),
                new Quaterniond().rotateX(.7), new Vec3(0, Math.PI / 4, 0));
        var advanced = start.advance(2);
        assertEquals(new Vec3(20, 42, 106), advanced.center());
        assertEquals(start.velocity(), advanced.velocity());
        assertEquals(start.angularVelocity(), advanced.angularVelocity());
        assertEquals(1, advanced.orientation().dot(new Quaterniond().rotateY(Math.PI / 2).rotateX(.7)), 1e-12);
        assertEquals(1, start.orientation().dot(new Quaterniond().rotateX(.7)), 1e-12);
        assertEquals(1, advanced.orientation().dot(start.advance(.75).advance(1.25).orientation()), 1e-12);
    }
}
