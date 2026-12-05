package io.github.jxt159753.blockspaceprogram.client;

import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class VelocityFitTest {
    @Test
    public void fitsTheLastFiveSamplesAtTheLatestTick() {
        var fit = new VelocityFit();
        double start = 1_000_000;
        fit.add(start, new Vector3d(100));
        for (double time : new double[] {0.5, 1.8, 2.4, 4.0, 4.5}) {
            fit.add(start + time, new Vector3d(1 + time * 2, -time, 0.5));
        }

        assertVelocity(fit.velocity(), 10, -4.5, 0.5);
        assertVelocity(fit.acceleration(), 2, -1, 0);
    }

    @Test
    public void cancellingNoiseAroundRestFitsAZeroVector() {
        var fit = new VelocityFit();
        int tick = 0;
        for (double noise : new double[] {-1, 1, 0, 1, -1}) {
            fit.add(tick++, new Vector3d(noise, -noise, 0));
        }

        assertVelocity(fit.velocity(), 0, 0, 0);
        assertVelocity(fit.acceleration(), 0, 0, 0);
    }

    @Test
    public void clearingOrRewindingTheClockDropsOldSamples() {
        var fit = new VelocityFit();
        fit.add(3, new Vector3d(1));
        fit.add(4, new Vector3d(2));
        fit.add(1, new Vector3d(0, 3, 0));
        assertVelocity(fit.velocity(), 0, 3, 0);
        assertNull(fit.acceleration());

        fit.clear();

        assertNull(fit.velocity());
        fit.add(5, new Vector3d(0, 0, 4));
        assertVelocity(fit.velocity(), 0, 0, 4);
    }

    private static void assertVelocity(Vector3dc actual, double x, double y, double z) {
        assertNotNull(actual);
        assertEquals(x, actual.x(), 1e-9);
        assertEquals(y, actual.y(), 1e-9);
        assertEquals(z, actual.z(), 1e-9);
    }
}
