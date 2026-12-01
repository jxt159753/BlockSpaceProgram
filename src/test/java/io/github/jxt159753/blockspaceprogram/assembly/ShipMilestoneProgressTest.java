package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipMilestoneEvent.Stage;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.Test;

import static org.junit.Assert.*;

public class ShipMilestoneProgressTest {
    private static final ResourceLocation HOME = ResourceLocation.withDefaultNamespace("overworld");
    private static final ResourceLocation MOON = ResourceLocation.fromNamespaceAndPath("blockspaceprogram", "moon");

    @Test
    public void snapshotKeepsReportedMilestonesAndInProgressPeak() {
        var progress = ShipMilestoneProgress.read(new CompoundTag());
        assertFalse(progress.liftoff(true, 10));
        progress.onGround();
        assertTrue(progress.liftoff(true, 10));
        assertTrue(progress.cross(HOME, Stage.KARMAN_LINE, 2_950, 3_050, 3_000));
        progress.markOrbit(HOME);
        assertTrue(progress.enterSoi(MOON));
        progress.samplePressure(HOME, 6_000, true, 0.05);
        progress.samplePressure(HOME, 0, false, 0.75);

        var snapshot = new CompoundTag();
        progress.write(snapshot);
        var restored = ShipMilestoneProgress.read(snapshot);
        assertFalse(restored.liftoff(true, 10));
        assertFalse(restored.cross(HOME, Stage.KARMAN_LINE, 2_950, 3_050, 3_000));
        assertTrue(restored.hasOrbit(HOME));
        assertFalse(restored.hasOrbit(MOON));
        assertFalse(restored.enterSoi(MOON));
        assertTrue(restored.enterSoi(HOME));
        assertTrue(restored.enterSoi(MOON));
        assertEquals(0, restored.takeMaxQ(HOME), 0);
        restored.samplePressure(HOME, 0, false, 0.25);
        assertEquals(6_000, restored.takeMaxQ(HOME), 0);
    }

    @Test
    public void dockingRetainsMilestonesFromEitherShipAndLandingRearmsOneShots() {
        var primary = new ShipMilestoneProgress();
        primary.markOrbit(HOME);
        var incoming = new ShipMilestoneProgress();
        incoming.onGround();
        assertTrue(incoming.liftoff(true, 2));
        incoming.markOrbit(MOON);
        assertTrue(incoming.cross(HOME, Stage.LEFT_ATMOSPHERE, 3_950, 4_050, 4_000));
        incoming.samplePressure(HOME, 6_000, true, 0.05);
        incoming.samplePressure(HOME, 0, false, 1);
        assertEquals(6_000, incoming.takeMaxQ(HOME), 0);
        primary.merge(incoming);

        assertTrue(primary.hasOrbit(HOME));
        assertTrue(primary.hasOrbit(MOON));
        assertFalse(primary.liftoff(true, 2));
        assertFalse(primary.cross(HOME, Stage.LEFT_ATMOSPHERE, 3_950, 4_050, 4_000));
        primary.samplePressure(HOME, 7_000, true, 0.05);
        primary.samplePressure(HOME, 0, false, 1);
        assertEquals(0, primary.takeMaxQ(HOME), 0);

        primary.landed();
        assertTrue(primary.liftoff(true, 2));
        assertFalse(primary.hasOrbit(HOME));
        primary.samplePressure(HOME, 7_000, true, 0.05);
        primary.samplePressure(HOME, 0, false, 1);
        assertEquals(7_000, primary.takeMaxQ(HOME), 0);
    }
}
