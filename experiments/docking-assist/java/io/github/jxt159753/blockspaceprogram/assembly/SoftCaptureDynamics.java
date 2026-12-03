package io.github.jxt159753.blockspaceprogram.assembly;

import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Spring and damper impulses in world coordinates. */
final class SoftCaptureDynamics {
    private static final double FREQUENCY = 3;
    private static final double SPRING = FREQUENCY * FREQUENCY;
    private static final double DAMPING = 2 * FREQUENCY;

    private SoftCaptureDynamics() {}

    record Body(Vector3dc center, Vector3dc port, Vector3dc portVelocity, Quaterniondc orientation,
                Vector3dc spin, double inverseMass, Matrix3dc inverseInertia) {
        Matrix3d worldInverseInertia() {
            var rotation = new Matrix3d().rotation(orientation);
            return rotation.mul(inverseInertia, new Matrix3d()).mul(rotation.transpose());
        }
    }

    record Impulse(Vector3d linear, Vector3d angular) {}

    record Pull(Impulse first, Impulse second) {}

    static Pull pull(Body first, Body second, Quaterniondc aligned, double seconds) {
        var offset = second.port.sub(first.port, new Vector3d());
        var relativeVelocity = second.portVelocity.sub(first.portVelocity, new Vector3d());
        var linear = new Vector3d(offset).mul(SPRING).fma(DAMPING, relativeVelocity)
                .mul(seconds / (first.inverseMass + second.inverseMass));

        // Apply the equal and opposite impulses at a common point to conserve total angular momentum.
        var midpoint = new Vector3d(first.port).fma(0.5, offset);
        var firstMoment = midpoint.sub(first.center, new Vector3d()).cross(linear);
        var secondMoment = second.center.sub(midpoint, new Vector3d()).cross(linear);
        var firstInertia = first.worldInverseInertia();
        var secondInertia = second.worldInverseInertia();
        var inducedSpin = secondInertia.transform(secondMoment, new Vector3d())
                .sub(firstInertia.transform(firstMoment, new Vector3d()));

        var target = first.orientation.mul(aligned, new Quaterniond());
        var error = second.orientation.conjugate(new Quaterniond()).premul(target).normalize();
        var relativeSpin = second.spin.sub(first.spin, new Vector3d());
        var spinChange = rotationVector(error).mul(SPRING).fma(-DAMPING, relativeSpin).mul(seconds);
        var correction = firstInertia.add(secondInertia).invert().transform(spinChange.sub(inducedSpin));
        return new Pull(new Impulse(linear, firstMoment.sub(correction)),
                new Impulse(linear.negate(new Vector3d()), secondMoment.add(correction)));
    }

    private static Vector3d rotationVector(Quaterniondc error) {
        var axis = new Vector3d(error.x(), error.y(), error.z());
        double sinHalfAngle = axis.length();
        double scale = sinHalfAngle < 1e-9 ? 2 : 2 * Math.atan2(sinHalfAngle, Math.abs(error.w())) / sinHalfAngle;
        return axis.mul(Math.copySign(scale, error.w()));
    }
}
