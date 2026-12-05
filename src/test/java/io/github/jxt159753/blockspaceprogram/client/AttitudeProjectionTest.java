package io.github.jxt159753.blockspaceprogram.client;

import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class AttitudeProjectionTest {
    private static final double RADIUS = 40;

    @Test
    public void projectsSeatForwardAndBackToTheTopAndBottom() {
        assertProjection(new Vector3d(0, 0, -5), 0, -40, 0, true);
        assertProjection(new Vector3d(0, 0, 5), 0, 40, 0, true);
    }

    @Test
    public void projectsSeatRightAndLeftToTheLimb() {
        assertProjection(new Vector3d(1, 0, 0), 40, 0, 0, true);
        assertProjection(new Vector3d(-1, 0, 0), -40, 0, 0, true);
    }

    @Test
    public void projectsTheNoseToTheCenterAndItsOppositeToTheRim() {
        assertProjection(new Vector3d(0, 1, 0), 0, 0, 1, true);
        assertProjection(new Vector3d(0, -1, 0), 0, 40, -1, false);
    }

    @Test
    public void projectsVisibleMarkersOrthographicallyAndRearArrowsToTheNearestRim() {
        double diagonal = 1 / Math.sqrt(2);
        assertProjection(new Vector3d(0, 1, -1), 0, -40 * diagonal, diagonal, true);
        assertProjection(new Vector3d(0, -1, -1), 0, -40, -diagonal, false);
    }

    private static void assertProjection(Vector3d direction, double x, double y, double depth, boolean visible) {
        var point = AttitudeProjection.project(direction, RADIUS);
        assertEquals(x, point.x(), 1e-9);
        assertEquals(y, point.y(), 1e-9);
        assertEquals(depth, point.depth(), 1e-9);
        assertEquals(visible, point.visible());
    }
}
