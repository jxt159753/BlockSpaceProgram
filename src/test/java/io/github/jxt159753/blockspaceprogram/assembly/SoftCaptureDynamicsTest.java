package io.github.jxt159753.blockspaceprogram.assembly;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;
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
            var pull = SoftCaptureDynamics.pull(first, second, new Quaterniond(), STEP, Double.POSITIVE_INFINITY);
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
        var pull = SoftCaptureDynamics.pull(first, closing, new Quaterniond(), STEP, 1);
        assertTrue(pull.second().linear().x > 0);
        var oppositeSign = new SoftCaptureDynamics.Body(closing.center(), closing.port(), closing.portVelocity(),
                new Quaterniond(rotation).mul(-1), closing.spin(), closing.inverseMass(), closing.inverseInertia());
        var otherPull = SoftCaptureDynamics.pull(first, oppositeSign, new Quaterniond(), STEP, 1);
        assertEquals(0, pull.second().angular().distance(otherPull.second().angular()), EPSILON);
    }

    @Test
    public void capsPortSpeedWithOffAxisPortsAndUnequalMasses() {
        var first = body(20, new Vector3d(-2, 1.5, 0), new Vector3d(), new Quaterniond());
        var second = body(1, new Vector3d(2, -1, 0.7), new Vector3d(0.96, 0.12, 0), new Quaterniond().rotateZ(0.23),
                new Vector3d(-0.98, 0, 0));
        var uncapped = SoftCaptureDynamics.pull(first, second, new Quaterniond(), STEP, Double.POSITIVE_INFINITY);
        var pull = SoftCaptureDynamics.pull(first, second, new Quaterniond(), STEP, 1);
        assertTrue(relativePortSpeed(first, second, uncapped) > 1);
        assertSpeedLimited(relativePortSpeed(first, second, pull));
        assertEquals(0, pull.first().linear().add(pull.second().linear(), new Vector3d()).length(), EPSILON);
        var totalMoment = first.center().cross(pull.first().linear(), new Vector3d())
                .add(second.center().cross(pull.second().linear(), new Vector3d()))
                .add(pull.first().angular()).add(pull.second().angular());
        assertEquals(0, totalMoment.length(), EPSILON);
    }

    @Test
    public void brakesExcessPointSpeedAfterTheSolverStep() {
        var first = body(1, new Vector3d(-1, 0, 0), new Vector3d(), new Quaterniond());
        var second = body(20, new Vector3d(2, -1, 0), new Vector3d(0.8, 0.3, 0), new Quaterniond(),
                new Vector3d(1.2, 0.3, -0.1));
        var pull = SoftCaptureDynamics.limitSpeed(first, second, 1);
        assertSpeedLimited(relativePortSpeed(first, second, pull));
        var firstSpin = first.worldInverseInertia().transform(pull.first().angular(), new Vector3d());
        var secondSpin = second.worldInverseInertia().transform(pull.second().angular(), new Vector3d());
        assertEquals(0, firstSpin.distance(secondSpin), EPSILON);
    }

    private static void assertSpeedLimited(double speed) {
        assertTrue("Port speed after limiting: " + speed, speed > 0.9999 && speed <= 1);
    }

    private static double relativePortSpeed(SoftCaptureDynamics.Body first, SoftCaptureDynamics.Body second,
            SoftCaptureDynamics.Pull pull) {
        return portVelocity(first, pull.first()).distance(portVelocity(second, pull.second()));
    }

    private static Vector3d portVelocity(SoftCaptureDynamics.Body body, SoftCaptureDynamics.Impulse impulse) {
        var spinChange = body.worldInverseInertia().transform(impulse.angular(), new Vector3d());
        return spinChange.cross(body.port().sub(body.center(), new Vector3d())).add(body.portVelocity())
                .fma(body.inverseMass(), impulse.linear());
    }

    private static SoftCaptureDynamics.Body body(int mass, Vector3d center, Vector3d port, Quaterniond orientation) {
        return body(mass, center, port, orientation, new Vector3d());
    }

    private static SoftCaptureDynamics.Body body(int mass, Vector3d center, Vector3d port, Quaterniond orientation,
            Vector3dc portVelocity) {
        return new SoftCaptureDynamics.Body(center, port, portVelocity, orientation, new Vector3d(), 1.0 / mass,
                new Matrix3d().scaling(1.0 / mass, 2.0 / mass, 3.0 / mass));
    }
}
