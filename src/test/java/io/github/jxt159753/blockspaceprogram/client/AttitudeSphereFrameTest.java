package io.github.jxt159753.blockspaceprogram.client;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class AttitudeSphereFrameTest {
    private static final Vector3d SURFACE_UP = new Vector3d(0, 1, 0);
    private static final Vector3d SURFACE_NORTH = new Vector3d(0, 0, -1);

    @Test
    public void verticalHeadingUsesTheSeatFront() {
        assertAngles(AttitudeSphereFrame.from(SURFACE_UP, SURFACE_NORTH, new Quaterniond()), 0, 90, 0);
        var east = new Quaterniond().rotationAxis(-Math.PI / 2, 0, 1, 0);
        assertAngles(AttitudeSphereFrame.from(SURFACE_UP, SURFACE_NORTH, east), 90, 90, 0);
        var almostVertical = new Quaterniond(east).rotateAxis(Math.toRadians(0.5), 0, 0, -1);
        assertEquals(90, AttitudeSphereFrame.from(SURFACE_UP, SURFACE_NORTH, almostVertical).angles().heading(), 1e-9);
    }

    @Test
    public void eastwardTiltAndRightRollUsePilotAxes() {
        var tiltedEast = new Quaterniond().rotationAxis(Math.toRadians(-10), 0, 0, 1);
        assertAngles(AttitudeSphereFrame.from(SURFACE_UP, SURFACE_NORTH, tiltedEast), 90, 80, 90);

        var north = new Quaterniond().rotationAxis(-Math.PI / 2, 1, 0, 0).rotateAxis(Math.PI, 0, 1, 0);
        var levelNorth = AttitudeSphereFrame.from(SURFACE_UP, SURFACE_NORTH, north);
        assertAngles(levelNorth, 0, 0, 0);
        assertEquals(1, levelNorth.direction(0, 0).y, 1e-9);
        var rolled = new Quaterniond(north).rotateAxis(-Math.PI / 6, 0, 1, 0);
        assertAngles(AttitudeSphereFrame.from(SURFACE_UP, SURFACE_NORTH, rolled), 0, 0, 30);
    }

    @Test
    public void progradeAlongTheOrbitalEquatorReadsEast() {
        var radial = new Vector3d(80000, 0, 0);
        var prograde = new Quaterniond().rotationAxis(-Math.PI / 2, 1, 0, 0);
        var frame = AttitudeSphereFrame.from(radial, new Vector3d(0, 1, 0), prograde);
        assertEquals(90, frame.angles().heading(), 1e-9);
        assertEquals(0, frame.angles().pitch(), 1e-9);

        var polar = AttitudeSphereFrame.from(SURFACE_UP, SURFACE_UP, prograde);
        assertEquals(1, polar.north().length(), 1e-9);
        assertNull(AttitudeSphereFrame.from(new Vector3d(), SURFACE_UP, prograde));
    }

    private static void assertAngles(AttitudeSphereFrame frame, double heading, double pitch, double roll) {
        var angles = frame.angles();
        assertEquals(heading, angles.heading(), 1e-9);
        assertEquals(pitch, angles.pitch(), 1e-6);
        assertEquals(roll, angles.roll(), 1e-9);
    }
}
