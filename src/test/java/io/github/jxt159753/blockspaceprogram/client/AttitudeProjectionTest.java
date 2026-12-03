package io.github.jxt159753.blockspaceprogram.client;

import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class AttitudeProjectionTest {
    private static final double RADIUS = 40;

    @Test
    public void projectsSeatForwardAndBackToTheTopAndBottom() {
        assertProjection(new Vector3d(0, 0, -5), 0, -20, Math.PI / 2);
        assertProjection(new Vector3d(0, 0, 5), 0, 20, Math.PI / 2);
    }

    @Test
    public void projectsSeatRightAndLeftToTheHalfRadiusRing() {
        assertProjection(new Vector3d(1, 0, 0), 20, 0, Math.PI / 2);
        assertProjection(new Vector3d(-1, 0, 0), -20, 0, Math.PI / 2);
    }

    @Test
    public void projectsTheNoseToTheCenterAndItsOppositeToTheRim() {
        assertProjection(new Vector3d(0, 1, 0), 0, 0, 0);
        assertProjection(new Vector3d(0, -1, 0), 0, 40, Math.PI);
    }

    @Test
    public void movingTheNoseTowardSeatForwardMovesTheMarkerInward() {
        assertProjection(new Vector3d(0, 1, -1), 0, -10, Math.PI / 4);
    }

    private static void assertProjection(Vector3d direction, double x, double y, double angle) {
        var point = AttitudeProjection.project(direction, RADIUS);
        assertEquals(x, point.x(), 1e-9);
        assertEquals(y, point.y(), 1e-9);
        assertEquals(angle, point.angle(), 1e-9);
    }
}
