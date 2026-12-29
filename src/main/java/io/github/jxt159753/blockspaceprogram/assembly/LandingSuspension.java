package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Unilateral ray springs and the stroke limits of a level set of mounts. */
final class LandingSuspension {
    private static final double REST_COMPRESSION = 0.45;

    private LandingSuspension() {}

    /** Recovery samples once per tick. Retain a supporting impulse even if the leg rebounds before then. */
    static final class LegContact {
        private boolean grounded;
        private boolean supported;

        void beginStep() {
            grounded = false;
        }

        void record(boolean upright, double impulse, boolean lifting) {
            if (upright && impulse > 0) {
                supported = true;
                grounded |= !lifting;
            }
        }

        boolean grounded() {
            return grounded;
        }

        boolean consumeSupport() {
            boolean result = supported;
            supported = false;
            return result;
        }
    }

    /**
     * A supported Rapier body can report a vertical velocity between gravity and the balancing spring impulse
     * even when its position does not change. Measure translation between successive physics steps while
     * supported. Keep lateral slip and any new vertical impulse observable even before the next step.
     */
    static final class SupportedSpeed {
        private final Vector3d last = new Vector3d();
        private boolean supported;
        private double vertical;
        private double measured;

        double sample(boolean grounded, Vector3dc position, Vector3dc velocity, double seconds) {
            measured = grounded && supported && seconds > 0
                    ? last.distanceSquared(position) / (seconds * seconds) : velocity.lengthSquared();
            supported = grounded;
            if (grounded) {
                last.set(position);
                vertical = velocity.y();
            }
            return current(grounded, velocity.x(), velocity.y(), velocity.z());
        }

        double current(boolean grounded, double x, double y, double z) {
            if (!grounded || !supported) return x * x + y * y + z * z;
            double change = y - vertical;
            return Math.max(measured, x * x + change * change + z * z);
        }
    }

    static double restCompression(double travel) {
        return REST_COMPRESSION * travel;
    }

    static double touchdownExcess(Vector3dc pointVelocity, Vector3dc normal, double limit) {
        return ShipImpact.excess(-pointVelocity.dot(normal), limit);
    }

    static double normalImpulse(double compression, double target, double travel, double touchdownSpeed,
            double mass, double effectiveMass, double gravity, double closingSpeed, double seconds) {
        double weight = mass * gravity;
        double rest = restCompression(travel);
        double compressionRatio = Math.max(0, 1 + (compression - target) / rest);
        // Progressive springs increase the restoring force as the load shifts to the first legs to touch.
        double spring = weight * compressionRatio * compressionRatio;
        double stiffness = 2 * weight / rest;
        double damping = Math.max(2.2 * Math.sqrt(stiffness * mass), 1.4 * mass * touchdownSpeed / travel);
        // Limit the damping response by the velocity change this impulse will cause at the foot.
        double damped = damping * closingSpeed / (1 + damping * seconds / effectiveMass);
        return Math.max(0, spring + damped) * seconds;
    }

    /** Ground height along the local vertical with the leg's level mount offset removed. */
    record Support(double height, double travel) {
        double compressionAt(double levelHeight) {
            return Math.clamp(height + travel - levelHeight, 0, travel);
        }
    }

    static double levelHeight(List<Support> supports) {
        double minimum = Double.NEGATIVE_INFINITY;
        double maximum = Double.POSITIVE_INFINITY;
        double preferred = 0;
        for (Support support : supports) {
            minimum = Math.max(minimum, support.height());
            maximum = Math.min(maximum, support.height() + support.travel());
            preferred += support.height() + support.travel() - restCompression(support.travel());
        }
        return minimum <= maximum ? Math.clamp(preferred / supports.size(), minimum, maximum) : Double.NaN;
    }
}
