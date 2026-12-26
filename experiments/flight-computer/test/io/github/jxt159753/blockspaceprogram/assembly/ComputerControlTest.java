package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.*;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.Test;

public class ComputerControlTest {
    private static final double EPSILON = 1e-8;

    @Test
    public void launchHeadingClampsAnUnreachableInclination() {
        assertEquals(90, ComputerControl.heading(-20, 0), EPSILON);
        assertEquals(0, ComputerControl.heading(0, 90), EPSILON);
        assertEquals(30, ComputerControl.heading(0, 60), EPSILON);
        assertEquals(-30, ComputerControl.heading(0, 120), EPSILON);
    }

    @Test
    public void horizonIsTransportedWithTheFrame() {
        var handoff = new Quaterniond().rotationYXZ(-1.1, 0.3, 2.8);
        var expected = new Vector3d(Math.cos(Math.PI / 6), 0.5, 0);
        var aim = ComputerControl.horizon(handoff, 90, 30, 45);
        var transported = handoff.transform(expected);
        assertEquals(0, transported.distance(aim.transformPositiveY(new Vector3d())), EPSILON);
        var result = ComputerControl.align(aim, new Vector3d(0, 0, 1));
        assertEquals(1, result.transformPositiveY(new Vector3d()).z, EPSILON);
    }

    @Test
    public void pressureAndAccelerationCombineAboveAnyRequestedThrottle() {
        assertEquals(0.9, ComputerControl.limit(0.9, 45, 0, 15, 0), EPSILON);
        assertEquals(0, ComputerControl.limit(1, 45, 0, 12, 12), EPSILON);
        assertEquals(0.25, ComputerControl.limit(1, 39.2266, 2, 11.4, 12), EPSILON);
        assertEquals(0.25, ComputerControl.limit(0.25, 39.2266, 2, 0, 12), EPSILON);
    }

    @Test
    public void serialAndParallelSeparationNeverConsumeTheChuteStage() {
        assertTrue(ComputerControl.canSeparate(false, true, false, 1, 0, 0));
        assertFalse(ComputerControl.canSeparate(false, true, false, 0, 0, 0));
        assertFalse(ComputerControl.canSeparate(false, true, true, 1, 2, 1));
        assertTrue(ComputerControl.canSeparate(false, false, true, 1, 2, 2));
        assertFalse(ComputerControl.canSeparate(true, true, false, 1, 2, 2));
    }

    @Test
    public void ignitionChecksAlignmentAndUsesExistingManeuverTaper() {
        var burn = new ComputerControl.Burn(25, 100, 10);
        assertEquals(0, burn.step(19.9, 0, 20, 0.5, 0, 0.02, 0.05), EPSILON);
        assertEquals(0, burn.step(20, 0.03, 20, 0.5, 0, 0.02, 0.05), EPSILON);
        assertEquals(0.5, burn.step(20.1, 0.01, 20, 0.5, 0, 0.02, 0.05), EPSILON);
        assertEquals(0, burn.step(21, 0.06, 20, 0.5, 9, 0.02, 0.05), EPSILON);
        assertEquals(0.3, burn.step(29.9, 0, 20, 0.5, 98.5, 0.02, 0.05), EPSILON);
        assertEquals(0, burn.step(30, 0, 20, 0.5, 99, 0.02, 0.05), EPSILON);
        assertEquals("complete", burn.status());
    }
}
