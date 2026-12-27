package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.List;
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

        JetTorque withSymmetric(Vector3dc limits) {
            return new JetTorque(positive.add(limits, new Vector3d()), negative.add(limits, new Vector3d()));
        }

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

    /** Torque from two signed inputs sharing a circular limit. The second may be zero. */
    record SteeringTorque(Vector3dc first, Vector3dc second) {
        double along(Vector3dc axis) {
            return Math.hypot(first.dot(axis), second.dot(axis));
        }
    }

    record Authority(Matrix3dc inertia, Quaterniondc pilotToShipRotation, double wheelTorque, JetTorque jets,
                     double wheelScale, List<SteeringTorque> steering) {
        Authority(Matrix3dc inertia, Quaterniondc pilotToShipRotation, double wheelTorque, JetTorque jets) {
            this(inertia, pilotToShipRotation, wheelTorque, jets, 1);
        }

        Authority(Matrix3dc inertia, Quaterniondc pilotToShipRotation, double wheelTorque, JetTorque jets, double wheelScale) {
            this(inertia, pilotToShipRotation, wheelTorque, jets, wheelScale, List.of());
        }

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
            double wheel = Math.min(wheelTorque, required * MAX_ACCELERATION) * wheelScale;
            double available = wheel + jets.along(torque.div(required));
            // Each disk contributes its projection, independently of tiny errors on an unsteerable axis.
            for (var actuator : steering) available += actuator.along(torque);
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

    /** The operational torque per axis includes the flight controller's acceleration cap. */
    record WheelUsage(double watts, Matrix3dc inverseInertia, Quaterniondc pilotToShip, Vector3dc axisLimits) {
        WheelUsage(double watts, Matrix3dc inverseInertia, Authority authority) {
            this(watts, inverseInertia, authority.pilotToShipRotation(), wheelLimits(authority));
        }

        private static Vector3d wheelLimits(Authority authority) {
            var wheel = new Authority(authority.inertia(), authority.pilotToShipRotation(), authority.wheelTorque(), JetTorque.NONE);
            return new Vector3d(wheel.axis(0, 1), wheel.axis(1, 1), wheel.axis(2, 1));
        }

        double demand(Vector3dc torque) {
            return watts * Math.min(1, usage(torque));
        }

        Vector3d limitDraw(Vector3d torque, double budget) {
            double draw = watts * usage(torque);
            return draw > budget ? torque.mul(budget / draw) : torque;
        }

        private double usage(Vector3dc torque) {
            if (watts == 0 || torque.lengthSquared() == 0 || axisLimits.x() == 0 || axisLimits.y() == 0 || axisLimits.z() == 0) {
                return 0;
            }
            var axes = pilotToShip.transformInverse(inverseInertia.transform(torque, new Vector3d()));
            return Math.max(Math.abs(axes.x / axisLimits.x()),
                    Math.max(Math.abs(axes.y / axisLimits.y()), Math.abs(axes.z / axisLimits.z())));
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
