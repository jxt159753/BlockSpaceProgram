package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping.XAxis;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalSystem;
import io.github.jxt159753.blockspaceprogram.orbit.PlanetFrame;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

public class WorldWrappingTest {
    private static final int WIDTH = 377_088;
    private static final int HALF = WIDTH / 2;
    private static final double EXPECTED = PlanetFrame.worldWidth(OrbitalSystem.legacy().body(OrbitalSystem.MOTHER_PLANET));

    @Test
    public void requiresTheCenteredPlanetWidthWithoutZWrapping() {
        assertEquals(WIDTH, XAxis.matching(EXPECTED, -HALF, WIDTH, false).width());
        assertSame(XAxis.NONE, XAxis.matching(EXPECTED, -HALF / 2, WIDTH / 2, false));
        assertSame(XAxis.NONE, XAxis.matching(EXPECTED, -HALF + 16, WIDTH, false));
        assertSame(XAxis.NONE, XAxis.matching(EXPECTED, -HALF, WIDTH, true));
        assertSame(XAxis.NONE, XAxis.matching(EXPECTED, 0, 0, false));
    }

    @Test
    public void foldsPositionsIntoTheHalfOpenWorldRange() {
        var wrapping = XAxis.matching(EXPECTED, -HALF, WIDTH, false);
        assertEquals(new Vec3(-HALF, 60, 1), wrapping.fold(new Vec3(HALF, 60, 1)));
        assertEquals(new Vec3(HALF - 0.25, 60, 1), wrapping.fold(new Vec3(-HALF - 0.25, 60, 1)));
        assertEquals(new BlockPos(-HALF, 60, 1), wrapping.fold(new BlockPos(HALF, 60, 1)));
        assertEquals(new BlockPos(HALF - 1, 60, 1), wrapping.fold(new BlockPos(-HALF - 1, 60, 1)));
    }

    @Test
    public void comparesTheClosestCopyAcrossTheSeam() {
        var wrapping = XAxis.matching(EXPECTED, -HALF, WIDTH, false);
        var west = new Vec3(-HALF + 2, 63, 1);
        var east = new Vec3(HALF - 3, 65, 2);
        assertEquals(new Vec3(-5, 2, 1), wrapping.delta(west, east));
        assertEquals(new Vec3(5, -2, -1), wrapping.delta(east, west));
        var bounds = new AABB(east, east.add(1, 1, 1));
        assertEquals(bounds.move(-WIDTH, 0, 0), wrapping.nearestCopy(west, bounds));
        assertSame(bounds, XAxis.NONE.nearestCopy(west, bounds));
        assertSame(east, XAxis.NONE.fold(east));
    }
}
