package io.github.jxt159753.blockspaceprogram.assembly;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Pure setpoint calculations. Angles in the program are in degrees, dynamic pressure in kPa. */
public final class ComputerControl {
    private ComputerControl() {}

    public static double heading(double latitude, double inclination) {
        double lower = Math.abs(latitude);
        double reachable = Math.clamp(inclination, lower, 180 - lower);
        return Math.toDegrees(Math.asin(Math.clamp(Math.cos(Math.toRadians(reachable))
                / Math.cos(Math.toRadians(lower)), -1, 1)));
    }

    public static Quaterniond horizon(Quaterniondc frame, double heading, double pitch, double roll) {
        return new Quaterniond(frame).rotateY(-Math.toRadians(heading)).rotateX(Math.toRadians(pitch - 90))
                .rotateY(Math.toRadians(roll)).normalize();
    }

    public static Quaterniond align(Quaterniondc current, Vector3dc direction) {
        var nose = current.transformPositiveY(new Vector3d());
        return new Quaterniond().rotationTo(nose, direction).mul(current).normalize();
    }

    public static double limit(double throttle, double acceleration, double maxG, double pressure, double maxQ) {
        double result = Math.clamp(throttle, 0, 1);
        if (maxG > 0 && acceleration > 0) result = Math.min(result, maxG * 9.80665 / acceleration);
        if (maxQ > 0) result *= Math.clamp(10 * (1 - pressure / maxQ), 0, 1);
        return result;
    }

    public static boolean canSeparate(boolean hasChute, boolean hasLaterEngine, boolean firing, double throttle,
            int detached, int spent) {
        return !hasChute && (throttle > 0 && !firing && hasLaterEngine || detached > 0 && spent == detached);
    }

    /** The caller integrates real impulse, including partial final physics steps. */
    public static final class Burn {
        private final double node;
        private final double start;
        private final double deltaV;
        private boolean burning;
        private ManeuverThrottle.Phase phase = ManeuverThrottle.Phase.WAITING;

        public Burn(double node, double deltaV, double acceleration) {
            this.node = node;
            this.deltaV = deltaV;
            start = node - deltaV / acceleration / 2;
        }

        public double step(double now, double angle, double acceleration, double ceiling, double impulse,
                double ignitionLimit, double burnLimit) {
            if (!burning) {
                phase = ManeuverThrottle.ignitionPhase(node, start, now, false, true, true,
                        angle, ignitionLimit, acceleration > 0);
                if (phase != ManeuverThrottle.Phase.BURNING) return 0;
                burning = true;
            }
            if (angle > burnLimit) {
                phase = ManeuverThrottle.Phase.ALIGNING;
                return 0;
            }
            var command = ManeuverThrottle.burnThrottle(deltaV - impulse, deltaV, acceleration, ceiling);
            phase = command.phase();
            return command.throttle();
        }

        public String status() {
            return phase.id();
        }
    }
}
