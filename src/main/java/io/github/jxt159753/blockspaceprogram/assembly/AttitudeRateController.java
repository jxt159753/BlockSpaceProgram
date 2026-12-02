package io.github.jxt159753.blockspaceprogram.assembly;

import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Plans rotation in the pilot's axes using the torque available in the ship's axes. */
final class AttitudeRateController {
    static final double MAX_ACCELERATION = 1.5;
    private static final double HEADING_BRAKING_FACTOR = 0.8;
    private static final double HEADING_GAIN = 3;

    record Limits(double stopAngle, double rateCap) {}

    record JetTorque(Vector3dc positive, Vector3dc negative) {
        static final JetTorque NONE = new JetTorque(new Vector3d(), new Vector3d());

        // Intersect the requested ray with the convex hull of the six attainable pure torques.
        double along(Vector3dc direction) {
            double inverse = 0;
            for (int axis = 0; axis < 3; axis++) {
                double component = direction.get(axis);
                if (Math.abs(component) > 1e-9) {
                    double capacity = (component < 0 ? negative : positive).get(axis);
                    if (capacity == 0) {
                        return 0;
                    }
                    inverse += Math.abs(component) / capacity;
                }
            }
            return inverse > 0 ? 1 / inverse : 0;
        }
    }

    record Authority(Matrix3dc inertia, Quaterniondc pilotToShipRotation, double wheelTorque, JetTorque jets) {
        double along(Vector3dc pilotDirection) {
            if (pilotDirection.lengthSquared() == 0) {
                return 0;
            }
            var torque = pilotToShipRotation.transform(pilotDirection.normalize(new Vector3d()));
            inertia.transform(torque);
            double required = torque.length();
            if (required == 0) {
                return 0;
            }
            double available = wheelTorque + jets.along(torque.div(required));
            return Math.min(MAX_ACCELERATION, available / required);
        }

        double axis(int axis, double sign) {
            return along(new Vector3d().setComponent(axis, Math.copySign(1, sign)));
        }

        Vector3d limit(Vector3d requested) {
            double available = along(requested);
            return requested.lengthSquared() > available * available ? requested.normalize(available) : requested;
        }

        Vector3d direct(Vector3dc input) {
            var acceleration = new Vector3d();
            for (int axis = 0; axis < 3; axis++) {
                double component = input.get(axis);
                if (component != 0) {
                    acceleration.setComponent(axis, component * axis(axis, component));
                }
            }
            return limit(acceleration);
        }
    }

    private AttitudeRateController() {}

    static Vector3d rotationError(Quaterniondc from, Quaterniondc to) {
        var relative = from.conjugate(new Quaterniond()).mul(to);
        var error = new Vector3d(relative.x, relative.y, relative.z);
        double sine = error.length();
        if (sine > 0) {
            double angle = 2 * Math.atan2(sine, Math.abs(relative.w));
            error.mul(Math.copySign(angle / sine, relative.w));
        }
        return error;
    }

    static Vector3d headingRate(Vector3d error, Authority authority) {
        double angle = error.length();
        if (angle == 0) {
            return error;
        }
        double braking = authority.along(error.negate(new Vector3d()));
        double speed = Math.min(HEADING_GAIN * angle, HEADING_BRAKING_FACTOR * stoppingSpeed(braking, angle));
        return error.mul(speed / angle);
    }

    static Vector3d pilotRate(Vector3dc input, Limits limits, Authority authority) {
        var target = new Vector3d();
        for (int axis = 0; axis < 3; axis++) {
            double component = input.get(axis);
            if (component != 0) {
                double braking = authority.axis(axis, -component);
                double maxRate = Math.min(limits.rateCap(), stoppingSpeed(braking, limits.stopAngle()));
                target.setComponent(axis, component * maxRate);
            }
        }
        // All axes share the actuators when braking the combined rate after release.
        double braking = authority.along(target.negate(new Vector3d()));
        double combined = Math.min(limits.rateCap(), stoppingSpeed(braking, limits.stopAngle()));
        return target.lengthSquared() > combined * combined ? target.normalize(combined) : target;
    }

    private static double stoppingSpeed(double acceleration, double angle) {
        return Math.sqrt(2 * acceleration * angle);
    }
}
