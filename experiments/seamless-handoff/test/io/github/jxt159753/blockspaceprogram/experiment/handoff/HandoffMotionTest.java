package io.github.jxt159753.blockspaceprogram.experiment.handoff;

import static org.junit.Assert.assertEquals;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.Test;

public class HandoffMotionTest {
    @Test
    public void angularVelocityIsRadiansPerSecondInWorldAxes() {
        var step = HandoffMotion.angularStep(new Vector3d(0, Math.PI, 0), 0.5);
        var point = step.transform(new Vector3d(1, 0, 0));
        assertEquals(0, point.x, 1e-12);
        assertEquals(-1, point.z, 1e-12);
        assertEquals(90, HandoffMotion.angleDegrees(new Quaterniond(), step), 1e-12);
    }

    @Test
    public void oppositeQuaternionsEncodeTheSamePose() {
        var identity = HandoffMotion.angularStep(new Vector3d(), 1);
        assertEquals(0, HandoffMotion.angleDegrees(identity, new Quaterniond(0, 0, 0, -1)), 1e-12);
    }
}
