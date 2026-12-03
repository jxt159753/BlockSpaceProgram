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
    private static final double DAMPING_RATIO = 1;
    private static final double SPRING = FREQUENCY * FREQUENCY;
    private static final double DAMPING = 2 * DAMPING_RATIO * FREQUENCY;
    private static final double SPEED_ROUNDING_MARGIN = 1e-5;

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

    static Pull pull(Body first, Body second, Quaterniondc aligned, double seconds, double maxSpeed) {
        var offset = second.port.sub(first.port, new Vector3d());
        var relativeVelocity = second.portVelocity.sub(first.portVelocity, new Vector3d());
        var linear = new Vector3d(offset).mul(SPRING).fma(DAMPING, relativeVelocity)
                .mul(seconds / (first.inverseMass + second.inverseMass));
        var target = first.orientation.mul(aligned, new Quaterniond());
        var error = second.orientation.conjugate(new Quaterniond()).premul(target).normalize();
        var relativeSpin = second.spin.sub(first.spin, new Vector3d());
        var spinChange = rotationVector(error).mul(SPRING).fma(-DAMPING, relativeSpin).mul(seconds);
        return new PortResponse(first, second).limitedPull(linear, spinChange, relativeVelocity, maxSpeed);
    }

    static Pull limitSpeed(Body first, Body second, double maxSpeed) {
        var relativeVelocity = second.portVelocity.sub(first.portVelocity, new Vector3d());
        return new PortResponse(first, second).limitedPull(new Vector3d(), new Vector3d(), relativeVelocity, maxSpeed);
    }

    private static final class PortResponse {
        private final Vector3d firstArm;
        private final Vector3d secondArm;
        private final Vector3d firstMidpointArm;
        private final Vector3d secondMidpointArm;
        private final Matrix3d firstInertia;
        private final Matrix3d secondInertia;
        private final Matrix3d spinResponse;
        private final double inverseMass;

        PortResponse(Body first, Body second) {
            inverseMass = first.inverseMass + second.inverseMass;
            firstArm = first.port.sub(first.center, new Vector3d());
            secondArm = second.port.sub(second.center, new Vector3d());
            var halfGap = second.port.sub(first.port, new Vector3d()).mul(0.5);
            firstMidpointArm = firstArm.add(halfGap, new Vector3d());
            secondMidpointArm = secondArm.sub(halfGap, new Vector3d()).negate();
            firstInertia = first.worldInverseInertia();
            secondInertia = second.worldInverseInertia();
            spinResponse = firstInertia.add(secondInertia, new Matrix3d()).invert();
        }

        Pull limitedPull(Vector3d linear, Vector3dc spinChange, Vector3dc relativeVelocity, double maxSpeed) {
            var pull = forImpulse(linear, spinChange);
            var predicted = velocityChange(pull).add(relativeVelocity);
            double speed = predicted.length();
            if (speed <= maxSpeed) {
                return pull;
            }

            // Allow for rounding as the solver combines linear and angular velocity at the port.
            var change = predicted.mul(maxSpeed * (1 - SPEED_ROUNDING_MARGIN) / speed - 1, new Vector3d());
            var zeroSpin = new Vector3d();
            // Compensate for the motion of both ports about their centers while retaining the angular correction.
            var response = new Matrix3d()
                    .setColumn(0, velocityChange(forImpulse(new Vector3d(1, 0, 0), zeroSpin)))
                    .setColumn(1, velocityChange(forImpulse(new Vector3d(0, 1, 0), zeroSpin)))
                    .setColumn(2, velocityChange(forImpulse(new Vector3d(0, 0, 1), zeroSpin)));
            if (Math.abs(response.determinant()) > 1e-9 * inverseMass * inverseMass * inverseMass) {
                var limited = forImpulse(linear.add(response.invert().transform(change, new Vector3d()), new Vector3d()),
                        spinChange);
                if (velocityChange(limited).add(relativeVelocity).lengthSquared() <= maxSpeed * maxSpeed) {
                    return limited;
                }
            }
            // If the port response is singular, use equal and opposite center impulses to enforce the speed limit.
            linear.fma(-1 / inverseMass, change);
            return new Pull(new Impulse(linear, pull.first.angular),
                    new Impulse(linear.negate(new Vector3d()), pull.second.angular));
        }

        private Pull forImpulse(Vector3d linear, Vector3dc spinChange) {
            // Acting through the same point preserves the total angular momentum of the two ships.
            var firstMoment = firstMidpointArm.cross(linear, new Vector3d());
            var secondMoment = secondMidpointArm.cross(linear, new Vector3d());
            var inducedSpin = secondInertia.transform(secondMoment, new Vector3d())
                    .sub(firstInertia.transform(firstMoment, new Vector3d()));
            var correction = spinResponse.transform(spinChange.sub(inducedSpin, new Vector3d()));
            return new Pull(new Impulse(linear, firstMoment.sub(correction)),
                    new Impulse(linear.negate(new Vector3d()), secondMoment.add(correction)));
        }

        private Vector3d velocityChange(Pull pull) {
            return secondInertia.transform(pull.second.angular, new Vector3d()).cross(secondArm)
                    .sub(firstInertia.transform(pull.first.angular, new Vector3d()).cross(firstArm))
                    .fma(-inverseMass, pull.first.linear);
        }
    }

    private static Vector3d rotationVector(Quaterniondc error) {
        var axis = new Vector3d(error.x(), error.y(), error.z());
        double sinHalfAngle = axis.length();
        double scale = sinHalfAngle < 1e-9 ? 2 : 2 * Math.atan2(sinHalfAngle, Math.abs(error.w())) / sinHalfAngle;
        return axis.mul(Math.copySign(scale, error.w()));
    }
}
