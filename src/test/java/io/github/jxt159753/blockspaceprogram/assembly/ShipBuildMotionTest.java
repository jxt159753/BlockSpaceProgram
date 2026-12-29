package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;

import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight.HeldMotion;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight.Motion;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.Test;

public class ShipBuildMotionTest {
    @Test
    public void heldSegmentsKeepTheirInertialMotionThroughRebaseAndRegionMerge() {
        var root = new Motion(new Vec3(80, 4096, 4), new Vec3(20, 3, -1),
                new Quaterniond().rotateX(.5), new Vec3(0, .5, 0));
        var child = new Motion(new Vec3(83, 4094, 6), new Vec3(22, -1, 2),
                new Quaterniond().rotateZ(.25), new Vec3(1, 0, -.25));
        var rebase = new Vec3(-110, -4.5, -2.5);
        var boost = root.velocity().reverse();
        var merge = new Vec3(16384, -8, -16);
        var relative = new Vec3(3, 5, -2);
        for (var start : List.of(root, child)) {
            var held = new HeldMotion(start);
            held.advance(1);
            var before = held.advance(.5);
            var shifted = held.shift(rebase, boost);
            assertEquals(before.center().add(rebase), shifted.center());
            assertEquals(before.velocity().add(boost), shifted.velocity());
            assertEquals(1, before.orientation().dot(shifted.orientation()), 1e-12);

            var next = held.advance(.025);
            assertEquals(0, next.center().distanceTo(shifted.center().add(shifted.velocity().scale(.025))), 1e-10);
            var merged = held.shift(merge, relative);
            assertEquals(next.center().add(merge), merged.center());
            var published = held.advance(.2);
            var unshifted = start.advance(1.725);
            var offset = rebase.add(merge).add(boost.scale(.225)).add(relative.scale(.2));
            assertEquals(0, published.center().subtract(offset).distanceTo(unshifted.center()), 1e-10);
            assertEquals(unshifted.velocity(), published.velocity().subtract(boost).subtract(relative));
            assertEquals(1, unshifted.orientation().dot(published.orientation()), 1e-12);
            assertEquals(unshifted.angularVelocity(), published.angularVelocity());
        }
    }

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
