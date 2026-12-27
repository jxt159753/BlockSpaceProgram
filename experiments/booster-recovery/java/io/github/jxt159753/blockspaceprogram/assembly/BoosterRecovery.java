package io.github.jxt159753.blockspaceprogram.assembly;

/** Planar guidance for the opt-in recovery experiment. Angles are from up towards east, in radians. */
final class BoosterRecovery {
    static final double DRY_MASS = 3340;
    static final double RESERVE = 1100;
    static final double THRUST = 160000;

    // The two extra planks on the tower variant act as passive catches.
    record Stage(boolean fork) {
        double mass(double fuel) {
            return DRY_MASS + (fork ? 80 : 0) + fuel;
        }

        double area(double vx, double vy, double angle) {
            double speed = Math.hypot(vx, vy);
            if (speed == 0) return fork ? 11 : 9;
            double s = Math.sin(angle), c = Math.cos(angle);
            return ((fork ? 11 : 9) * Math.abs(vx * s + vy * c)
                    + (fork ? 20 : 18) * Math.abs(vx * c - vy * s)) / speed;
        }

        // Midpoint of the coast trim range, evaluated independently of the current turn.
        double coastArea() {
            return area(0, -1, Math.toRadians(3));
        }

        double contactHeight() {
            return fork ? 19 : 5;
        }
    }

    enum Phase { SEPARATE, RETURN, COAST, ENTRY, LAND, LANDED, ABORTED }

    record Observation(double elapsed, double east, double height, double speed, double vertical, double tilt,
                       double gravity, double pressure, double acceleration, double fuel, double impact,
                       double seconds, double alignedImpact, boolean supported, boolean interrupted) {}

    record Command(Phase phase, double tilt, double throttle, boolean legs) {}

    private final double target;
    private final double reserve;
    private Phase phase = Phase.SEPARATE;
    private boolean entryComplete;
    private boolean trimmed;
    private boolean legs;

    BoosterRecovery(double target, double reserve) {
        this.target = target;
        this.reserve = reserve;
    }

    Command command(Observation s) {
        if (phase == Phase.ABORTED || phase == Phase.LANDED) return off();
        if (s.interrupted || s.fuel <= 0 || !Double.isFinite(target) || s.acceleration <= 0 && s.elapsed >= 2) {
            phase = Phase.ABORTED;
            return off();
        }
        if (s.supported) {
            phase = Phase.LANDED;
            return off();
        }
        if (s.elapsed < 2) return new Command(phase, s.tilt, 0, false);
        double error = target - (trimmed ? s.alignedImpact : s.impact);
        double braking = s.acceleration - s.gravity;
        double ignition = braking > 0 ? s.vertical * s.vertical / (2 * braking) : Double.POSITIVE_INFINITY;
        if (s.vertical < 0 && s.height <= 100) legs = true;
        if (s.vertical < 0 && s.height <= ignition * 1.1) phase = Phase.LAND;
        if (phase == Phase.SEPARATE) phase = Phase.RETURN;
        // Re-evaluate at apogee using the projected area after the turn. A broadside
        // prediction during the turn biases the downrange correction by hundreds of metres.
        if (phase == Phase.COAST && !trimmed && s.vertical < 0) {
            trimmed = true;
            error = target - s.alignedImpact;
            if (Math.abs(error) > 30) phase = Phase.RETURN;
        }
        if (phase == Phase.RETURN) {
            if (Math.abs(error) > (trimmed ? 15 : 50) && s.fuel > 0.7 * reserve && s.height > 200) {
                double tilt = Math.copySign(Math.toRadians(80), error);
                double throttle = Math.abs(tilt - s.tilt) > Math.toRadians(5) ? 0
                        : Math.clamp(Math.abs(error) / (Math.max(1, s.seconds) * s.acceleration), 0.1, 1);
                return new Command(phase, tilt, throttle, false);
            }
            phase = Phase.COAST;
        }
        if (phase == Phase.LAND) {
            // Reserve the last few metres for a smooth transition to the touchdown speed.
            double height = Math.max(0, s.height);
            double budget = Math.max(0, braking * 0.91);
            double approach = Math.sqrt(1 + 2 * budget * height);
            double targetSpeed = Math.min(approach, 1 + height * 1.4);
            double time = Math.max(0.6, 2 * height / (Math.abs(s.vertical) + 1));
            double correction = 4 * (target - s.east) / (time * time) - 3 * s.speed / time;
            if (height < 15) correction = -2 * s.speed;
            double up = s.gravity + (-targetSpeed - s.vertical) * 4
                    + (approach <= targetSpeed ? budget : Math.min(budget, 1.4 * -s.vertical));
            double limit = Math.toRadians(15);
            double retrograde = Math.atan2(-s.speed, Math.max(0.1, -s.vertical));
            double tilt = Math.clamp(Math.atan2(correction, Math.max(1, up)), retrograde - limit, retrograde + limit)
                    * Math.min(1, height / 7);
            tilt = Math.clamp(tilt, -Math.PI / 3, Math.PI / 3);
            return new Command(phase, tilt, Math.clamp(up / (s.acceleration * Math.cos(tilt)), 0, 1), legs);
        }
        if (phase == Phase.COAST && !entryComplete && s.pressure > 20000 && s.vertical < 0) phase = Phase.ENTRY;
        if (phase == Phase.ENTRY && (s.pressure <= 10000 || s.fuel <= reserve * 0.35)) {
            entryComplete = true;
            phase = Phase.COAST;
        }
        double retrograde = Math.atan2(-s.speed, Math.max(0.1, -s.vertical));
        double trim = Math.clamp(error / 50, -1, 1) * Math.toRadians(5);
        return new Command(phase, retrograde + trim, phase == Phase.ENTRY ? 1 : 0, legs);
    }

    private Command off() {
        return new Command(phase, 0, 0, legs);
    }
}
