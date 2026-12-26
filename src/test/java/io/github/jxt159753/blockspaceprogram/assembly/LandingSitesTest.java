package io.github.jxt159753.blockspaceprogram.assembly;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping.XAxis.NONE;
import static org.junit.Assert.*;

public class LandingSitesTest {
    @Test
    public void nearestSiteSurvivesSaveAndRemovalAcrossTheRangeBoundary() {
        var sites = new LandingSites();
        var pad = new BlockPos(0, 63, 0);
        var marker = pad.east(1000);
        sites.update(pad, true, true);
        sites.update(marker, false, true);
        var loaded = LandingSites.load(sites.save(new CompoundTag(), null), null);
        var point = new Vec3(900.5, 200, 0.5);
        assertEquals(new Vec3(1000.5, 64, 0.5), loaded.nearest(point, 100, NONE));
        assertNull(loaded.nearest(point, 99.9, NONE));
        loaded.update(marker, false, false);
        assertEquals(new Vec3(0.5, 64, 0.5), loaded.nearest(point, 2000, NONE));
        assertNull(LandingSites.load(loaded.save(new CompoundTag(), null), null).nearest(point, 200, NONE));
    }

    @Test
    public void recoverySearchIgnoresPadsAtTheImpactAndIncludesMarkersExactlyAtTheLimit() {
        var sites = new LandingSites();
        var pad = new BlockPos(450, 63, 0);
        sites.update(pad, true, true);
        var point = Vec3.atBottomCenterOf(pad.above());
        assertNull(sites.nearestMarker(point, 1_000, NONE));
        sites.update(pad.east(1000), false, true);
        assertEquals(point.add(1_000, 0, 0), sites.nearestMarker(point, 1_000, NONE));
        var wrapping = new WorldWrapping.XAxis(1000);
        sites.update(new BlockPos(-499, 63, 0), false, true);
        sites.update(pad.east(1000), false, false);
        assertEquals(new Vec3(-498.5, 64, 0.5), sites.nearestMarker(point, 51, wrapping));
        assertNull(sites.nearestMarker(point, 50, wrapping));
    }

    @Test
    public void removingTheBridgeRecomputesTwoPadCenters() {
        var sites = new LandingSites();
        for (int x = 0; x < 5; x++) sites.update(new BlockPos(x, 63, 0), true, true);
        var point = new Vec3(0, 64, 0);
        assertEquals(new Vec3(2.5, 64, 0.5), sites.nearest(point, 5, NONE));
        sites.update(new BlockPos(2, 63, 0), true, false);
        assertEquals(new Vec3(1, 64, 0.5), sites.nearest(point, 5, NONE));
        assertEquals(new Vec3(4, 64, 0.5), sites.nearest(point.add(5, 0, 0), 5, NONE));
    }

    @Test
    public void padLimitDoesNotCreateASecondTarget() {
        var sites = new LandingSites();
        for (int x = 1030; x >= 0; x--) sites.update(new BlockPos(x, 63, 0), true, true);
        var point = new Vec3(1030, 64, 0);
        assertEquals(new Vec3(512, 64, 0.5), sites.nearest(point, 2000, NONE));
        assertNull(sites.nearest(point, 20, NONE));
    }

    @Test
    public void padsAndImpactsCanStraddleTheWorldSeam() {
        var sites = new LandingSites();
        var wrapping = new WorldWrapping.XAxis(1000);
        sites.update(new BlockPos(499, 20, 0), true, true);
        sites.update(new BlockPos(-500, 20, 0), true, true);
        var point = new Vec3(498, 21, 0.5);
        assertEquals(new Vec3(-500, 21, 0.5), sites.nearest(point, 2, wrapping));
        assertEquals(new Vec3(499.5, 21, 0.5), sites.nearest(point, 2, NONE));
    }

    @Test
    public void synchronizedReportRoundTripsAndClampsCountdown() {
        var report = new LandingReport(new Vec3(-3.25, 45, 0.3), 10.5, true, Vec3.ZERO, 300);
        assertEquals(report, LandingReport.decode(report.encode()));
        assertEquals(10.5, report.remaining(290), 0);
        assertEquals(10, report.remaining(310), 0);
        assertEquals(0, report.remaining(600), 0);
        var empty = new LandingReport(Vec3.ZERO, 0.5, false, null, 42);
        assertEquals(empty, LandingReport.decode(empty.encode()));
        assertNull(LandingReport.decode(new CompoundTag()));
    }
}
