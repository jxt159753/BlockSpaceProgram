package io.github.jxt159753.blockspaceprogram.assembly;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Damped translation and attitude commands, in world axes. */
final class ShipCarryMotion {
    private static final double POSITION_GAIN = 4;
    private static final double VELOCITY_GAIN = 8;
    private static final double ANGLE_GAIN = 5;
    private static final double MAX_ANGULAR_SPEED = 3;
    private static final double MAX_ANGULAR_ACCELERATION = 18;
    static final double LOWER_SPEED = 2;

    private ShipCarryMotion() {}

    static Vector3d follow(Vector3dc error, Vector3dc arm, Vector3dc spin, double maxSpeed) {
        // Compensate for the grab point moving around the center as the body turns.
        return limit(error.mul(POSITION_GAIN, new Vector3d()).sub(spin.cross(arm, new Vector3d())), maxSpeed);
    }

    static Vector3d lower(Vector3dc velocity) {
        // Brake motion inherited from carrying before starting the descent.
        return velocity.lengthSquared() > LOWER_SPEED * LOWER_SPEED + 1e-6
                ? new Vector3d() : new Vector3d(0, -LOWER_SPEED, 0);
    }

    static Vector3d acceleration(Vector3dc current, Vector3dc target, double limit, double seconds) {
        return limit(target.sub(current, new Vector3d()).mul(Math.min(VELOCITY_GAIN, 1 / seconds)), limit);
    }

    static double heading(Quaterniondc orientation) {
        var forward = orientation.transform(0, 0, 1, new Vector3d());
        if (Math.hypot(forward.x, forward.z) > 1e-3) {
            return Math.atan2(forward.x, forward.z);
        }
        var right = orientation.transform(1, 0, 0, new Vector3d());
        return Math.atan2(-right.z, right.x);
    }

    static Vector3d angularAcceleration(Quaterniondc orientation, Quaterniondc target, Vector3dc spin, double seconds) {
        var error = new Quaterniond(target).mul(new Quaterniond(orientation).conjugate());
        var axis = new Vector3d(error.x, error.y, error.z);
        double sine = axis.length();
        if (sine > 1e-9) {
            double angle = 2 * Math.atan2(sine, Math.abs(error.w));
            axis.mul(Math.copySign(angle * ANGLE_GAIN / sine, error.w));
        }
        return acceleration(spin, limit(axis, MAX_ANGULAR_SPEED), MAX_ANGULAR_ACCELERATION, seconds);
    }

    private static Vector3d limit(Vector3d vector, double maxLength) {
        double length = vector.length();
        if (length > maxLength) {
            vector.mul(maxLength / length);
        }
        return vector;
    }
}
