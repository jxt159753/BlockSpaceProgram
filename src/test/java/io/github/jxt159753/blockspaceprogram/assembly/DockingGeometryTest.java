package io.github.jxt159753.blockspaceprogram.assembly;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class DockingGeometryTest {
    private static final Vector3d NORMAL = new Vector3d(1, 0, 0);
    private static final Vector3d TANGENT = new Vector3d(0, 1, 0);

    @Test
    public void readsSignedPortOffsetsAndClosingSpeed() {
        var offset = new Vector3d(5, -2, 3);
        var velocity = new Vector3d(-0.4, 0.3, 0);
        var reading = DockingGeometry.measure(offset, velocity, NORMAL, TANGENT, 7);

        assertEquals(-2, reading.lateralU(), 1e-10);
        assertEquals(3, reading.lateralV(), 1e-10);
        assertEquals(5, reading.axial(), 1e-10);
        assertEquals(0.4, reading.closing(), 1e-10);
        assertEquals(0.5, reading.speed(), 1e-10);
        assertEquals(7, reading.angleDegrees(), 1e-10);
    }

    @Test
    public void boundsTheProjectionAndUsesCurrentOffsetsWhenReceding() {
        var offset = new Vector3d(100, -5, 0);
        var approaching = new Vector3d(-1, 0.05, 0);
        var receding = new Vector3d(1, 0.05, 0);

        assertEquals(9, DockingGeometry.projectedMissSquared(offset, approaching, NORMAL), 1e-10);
        assertEquals(25, DockingGeometry.projectedMissSquared(offset, receding, NORMAL), 1e-10);
        assertEquals(9, DockingGeometry.projectedMissSquared(new Vector3d(-100, -5, 0), receding, NORMAL), 1e-10);
    }

    @Test
    public void angleIsIndependentOfQuaternionSign() {
        var actual = new Quaterniond().rotateY(Math.toRadians(35));
        var aligned = new Quaterniond().rotateY(Math.toRadians(27));
        var oppositeSign = new Quaterniond(-aligned.x, -aligned.y, -aligned.z, -aligned.w);

        assertEquals(8, DockingGeometry.angleDegrees(actual, aligned), 1e-10);
        assertEquals(8, DockingGeometry.angleDegrees(actual, oppositeSign), 1e-10);
    }
}
