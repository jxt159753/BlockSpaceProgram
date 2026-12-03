package io.github.jxt159753.blockspaceprogram.assembly;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class SoftCaptureDynamicsTest {
    private static final double EPSILON = 1e-12;
    private static final double STEP = 0.025;

    @Test
    public void conservesMomentumAndCorrectsRelativeSpinAtBothMassRatios() {
        for (int mass : new int[]{1, 20}) {
            var first = body(mass, new Vector3d(1, 2, 1), new Vector3d(2, 2, 1), new Quaterniond());
            var second = body(1, new Vector3d(4, 1, 2), new Vector3d(3, 2, 1), new Quaterniond().rotationZ(0.2));
            var pull = SoftCaptureDynamics.pull(first, second, new Quaterniond(), STEP);
            assertEquals(0, pull.first().linear().add(pull.second().linear(), new Vector3d()).length(), EPSILON);
            var totalMoment = first.center().cross(pull.first().linear(), new Vector3d())
                    .add(second.center().cross(pull.second().linear(), new Vector3d()))
                    .add(pull.first().angular()).add(pull.second().angular());
            assertEquals(0, totalMoment.length(), EPSILON);
            assertTrue(pull.first().linear().x > 0);
            var spinChange = second.worldInverseInertia().transform(pull.second().angular(), new Vector3d())
                    .sub(first.worldInverseInertia().transform(pull.first().angular(), new Vector3d()));
            assertEquals(0, spinChange.distance(0, 0, -9 * 0.2 * STEP), EPSILON);
        }
    }

    @Test
    public void brakesClosingAndUsesTheSameShortArcForEitherQuaternionSign() {
        var first = body(1, new Vector3d(), new Vector3d(1, 0, 0), new Quaterniond());
        var rotation = new Quaterniond().rotationZ(0.1);
        var second = body(1, new Vector3d(2, 0, 0), new Vector3d(1.2, 0, 0), rotation);
        var closing = new SoftCaptureDynamics.Body(second.center(), second.port(), new Vector3d(-0.9, 0, 0),
                rotation, new Vector3d(), second.inverseMass(), second.inverseInertia());
        var pull = SoftCaptureDynamics.pull(first, closing, new Quaterniond(), STEP);
        assertTrue(pull.second().linear().x > 0);
        var oppositeSign = new SoftCaptureDynamics.Body(closing.center(), closing.port(), closing.portVelocity(),
                new Quaterniond(rotation).mul(-1), closing.spin(), closing.inverseMass(), closing.inverseInertia());
        var otherPull = SoftCaptureDynamics.pull(first, oppositeSign, new Quaterniond(), STEP);
        assertEquals(0, pull.second().angular().distance(otherPull.second().angular()), EPSILON);
    }

    private static SoftCaptureDynamics.Body body(int mass, Vector3d center, Vector3d port, Quaterniond orientation) {
        return new SoftCaptureDynamics.Body(center, port, new Vector3d(), orientation, new Vector3d(), 1.0 / mass,
                new Matrix3d().scaling(1.0 / mass, 2.0 / mass, 3.0 / mass));
    }
}
