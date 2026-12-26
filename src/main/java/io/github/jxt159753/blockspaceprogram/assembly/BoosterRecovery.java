package io.github.jxt159753.blockspaceprogram.assembly;

import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Guidance in a local east/up/south frame. All distances and rates are in SI units. */
final class BoosterRecovery {
    enum Phase { SEPARATE, RETURN, COAST, ENTRY, LAND, SETTLE, LANDED, ABORTED }

    record Tuning(double separationSeconds, double returnError, double returnTilt, double ignitionError, double returnReserve,
                  double returnGain, double trimStart, double trimStop, double trimTilt, double entryPressure,
                  double entryCutoff, double entryReserve, double landingMargin, double brakingLimit, double approachHeight,
                  double landingTilt, double legsHeight, double brakeHeight, double levelHeight,
                  double touchdownSpeed, double positionGain, double horizontalGain, double verticalGain,
                  double flareGain, double timeoutSeconds) {
        static final Tuning DEFAULT = new Tuning(2.0, 50.0, 80.0, 5.0, 0.7, 1.2, 30.0, 15.0,
                5.0, 20000.0, 10000.0, 0.35, 1.1, 0.65, 460.0, 15.0,
                100.0, 15.0, 7.0, 1.0, 0.45, 1.1, 4.0, 1.2,
                600.0);
    }

    /** Both offsets point towards the target, from the current position and the predicted impact respectively. */
    record Observation(double elapsed, double height, double x, double z, double vx, double vy, double vz,
                       double errorX, double errorZ, double driftSeconds, Vector3dc thrustAxis,
                       double gravity, double pressure, double acceleration, double fuel,
                       boolean touching, boolean settled, boolean missingPrediction) {}

    record Command(Phase phase, Vector3dc direction, double throttle, boolean legs) {}

    private static final Vector3dc UP = new Vector3d(0, 1, 0);
    private final Tuning tuning;
    private final double reserve;
    private Phase phase = Phase.SEPARATE;
    private boolean trimmed;
    private boolean trimming;
    private boolean entryComplete;
    private boolean legs;

    BoosterRecovery(Tuning tuning, double reserve) {
        this.tuning = tuning;
        this.reserve = reserve;
    }

    Phase phase() {
        return phase;
    }

    Command step(Observation s) {
        if (phase == Phase.ABORTED || phase == Phase.LANDED) return off(phase);
        if (s.fuel <= 0 || s.elapsed >= tuning.timeoutSeconds
                || s.elapsed >= tuning.separationSeconds && !(s.acceleration > 0)) return off(Phase.ABORTED);
        if (s.touching || phase == Phase.SETTLE) {
            return off(s.settled && s.touching ? Phase.LANDED : Phase.SETTLE);
        }
        if (s.elapsed < tuning.separationSeconds) return new Command(phase, s.thrustAxis, 0, false);
        // The first coast needs no prediction. Contact also clears it, even during a small rebound.
        if (s.missingPrediction) return off(Phase.ABORTED);

        double error = Math.hypot(s.errorX, s.errorZ);
        double available = s.acceleration - s.gravity;
        double braking = Math.min(available, tuning.brakingLimit * s.gravity);
        double ignition = available > 0 ? s.vy * s.vy / (2 * available) : Double.POSITIVE_INFINITY;
        // Leave time to guide a high-TWR stage. Above the approach corridor,
        // let the atmosphere and grid fins slow the vehicle along retrograde.
        if (braking > 0) ignition = Math.max(ignition, Math.min(tuning.approachHeight, s.vy * s.vy / (2 * braking)));
        if (s.vy < 0 && s.height <= tuning.legsHeight) legs = true;
        if (s.vy < 0 && s.height <= ignition * tuning.landingMargin) phase = Phase.LAND;
        if (phase == Phase.LAND) return landing(s, Math.max(0, braking));

        if (phase == Phase.SEPARATE) phase = Phase.RETURN;
        // Broadside drag during the turn biases the first prediction. Recheck it at apogee
        // with the projected area for a tail-first descent, before the air gets dense.
        if (phase == Phase.COAST && !trimmed && (s.vy < 0
                || error > tuning.returnError && s.errorX * s.vx + s.errorZ * s.vz > 0)) {
            trimmed = true;
            if (error > tuning.trimStart) phase = Phase.RETURN;
        }
        if (phase == Phase.RETURN) {
            if (error > (trimmed ? tuning.trimStop : tuning.returnError) && s.fuel > tuning.returnReserve * reserve
                    && (s.vy >= 0 || s.height > tuning.legsHeight && s.pressure < tuning.entryPressure)) {
                var direction = tilted(s.errorX, s.errorZ, Math.toRadians(tuning.returnTilt));
                double deltaV = error / Math.max(1, s.driftSeconds);
                double throttle = s.thrustAxis.dot(direction) < Math.cos(Math.toRadians(tuning.ignitionError)) ? 0
                        : Math.min(1, deltaV * tuning.returnGain / s.acceleration);
                return new Command(phase, direction, throttle, legs);
            }
            phase = Phase.COAST;
        }
        if (phase == Phase.COAST && !entryComplete && s.pressure > tuning.entryPressure && s.vy < 0) {
            phase = Phase.ENTRY;
        }
        if (phase == Phase.ENTRY && (s.pressure <= tuning.entryCutoff || s.fuel <= reserve * tuning.entryReserve)) {
            entryComplete = true;
            phase = Phase.COAST;
        }
        var retrograde = new Vector3d(-s.vx, Math.max(0.1, -s.vy), -s.vz).normalize();
        if (error > tuning.trimStart) trimming = true;
        if (error <= tuning.trimStop) trimming = false;
        if (trimming && error > 0) {
            var correction = new Vector3d(s.errorX, 0, s.errorZ).div(error);
            correction.fma(-retrograde.dot(correction), retrograde);
            retrograde.fma(Math.tan(Math.toRadians(tuning.trimTilt)), correction).normalize();
        }
        return new Command(phase, retrograde, phase == Phase.ENTRY ? 1 : 0, legs);
    }

    private Command landing(Observation s, double braking) {
        double h = Math.max(0, s.height);
        double end = tuning.touchdownSpeed;
        double approach = Math.sqrt(end * end + 2 * braking * h);
        double descent = Math.min(approach, end + tuning.flareGain * h);
        // Follow the derivative of the braking curve as well as its speed. The linear
        // flare avoids a singular slope just as the legs start to compress.
        double feedForward = Math.min(braking, (descent == approach ? braking / descent : tuning.flareGain) * -s.vy);
        double up = Math.max(0, s.gravity + feedForward + (-descent - s.vy) * tuning.verticalGain);
        double time = Math.max(1, 2 * h / (Math.abs(s.vy) + end));
        double gain = h < tuning.brakeHeight ? 0 : Math.min(tuning.positionGain, 2 / time);
        // Leave enough time to brake even if the target is beyond the remaining range.
        double lateral = Math.hypot(s.x, s.z);
        double brakingTime = Math.max(0, time - Math.sqrt(2 * tuning.levelHeight / Math.max(0.01, braking)));
        double speedLimit = s.gravity * Math.tan(Math.toRadians(tuning.landingTilt)) * brakingTime;
        if (lateral > 0) gain = Math.min(gain, speedLimit / lateral);
        double ax = (gain * s.x - s.vx) * tuning.horizontalGain;
        double az = (gain * s.z - s.vz) * tuning.horizontalGain;
        double tilt = Math.min(Math.toRadians(tuning.landingTilt), Math.atan2(Math.hypot(ax, az), Math.max(1, up)));
        var direction = h < tuning.levelHeight ? UP : tilted(ax, az, tilt);
        double vertical = s.acceleration * s.thrustAxis.y();
        return new Command(phase, direction, vertical <= 0 ? 0 : Math.min(1, up / vertical), legs);
    }

    private static Vector3dc tilted(double x, double z, double tilt) {
        double length = Math.hypot(x, z);
        if (length == 0) return UP;
        double scale = Math.sin(tilt) / length;
        return new Vector3d(x * scale, Math.cos(tilt), z * scale);
    }

    private Command off(Phase terminal) {
        phase = terminal;
        return new Command(phase, UP, 0, legs);
    }
}
