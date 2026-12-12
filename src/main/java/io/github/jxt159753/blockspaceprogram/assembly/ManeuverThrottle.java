package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.ArrayDeque;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Per-pilot maneuver control in world axes and absolute orbit ticks. */
public final class ManeuverThrottle {
    private static final int TICKS_PER_SECOND = 20;
    private static final int HISTORY_TICKS = 2 * TICKS_PER_SECOND;
    private static final double ALIGN_BEFORE_SECONDS = 60;
    private static final double TAPER_SECONDS = 0.25;

    private final ImpulseHistory history = new ImpulseHistory();
    private final Vector3d direction = new Vector3d();
    @Nullable private Guidance guidance;
    private long receivedAt;
    private long previousOrbitTick = -1;
    private double nodeSeconds = Double.NaN;
    private double remaining;
    private double ignitionDeltaV = Double.NaN;
    private boolean directionLocked;
    private boolean requestedAlignment;
    private boolean usedAutomaticIgnition;
    private boolean automaticBurn;
    private boolean waitingForAlignment;
    private Phase outcome = Phase.NONE;

    /** Returns whether the new sample replaces the maneuver currently being tracked. */
    boolean accept(Guidance update, long gameTick) {
        boolean changed = nodeSeconds != update.nodeSeconds();
        if (changed) {
            nodeSeconds = update.nodeSeconds();
            ignitionDeltaV = Double.NaN;
            directionLocked = false;
            requestedAlignment = false;
            usedAutomaticIgnition = false;
            automaticBurn = false;
            waitingForAlignment = false;
            outcome = Phase.NONE;
        }
        if (guidance == null || changed || update.sampleTick() >= guidance.sampleTick()) {
            if (Double.isNaN(ignitionDeltaV)) {
                direction.set(update.direction());
                remaining = update.nodeDeltaV();
            }
            guidance = update;
            receivedAt = gameTick;
        }
        return changed;
    }

    void clearGuidance() {
        guidance = null;
        takeManualControl();
    }

    void forgetNode() {
        nodeSeconds = Double.NaN;
    }

    void cancel() {
        if (automaticBurn || guidance != null && guidance.automatic() && outcome == Phase.NONE) {
            outcome = Phase.CANCELLED;
            usedAutomaticIgnition = true;
        }
        takeManualControl();
    }

    void takeManualControl() {
        automaticBurn = false;
        waitingForAlignment = false;
    }

    boolean cancelAutomaticBurn() {
        if (!automaticBurn) {
            return false;
        }
        cancel();
        return true;
    }

    void record(long endTick, Vector3dc deltaV) {
        history.record(endTick, deltaV);
    }

    @Nullable Vector3dc direction() {
        return guidance == null ? null : direction;
    }

    double nodeSeconds() {
        return nodeSeconds;
    }

    double remaining() {
        return remaining;
    }

    boolean needsThrustEstimate(boolean selected) {
        return selected && outcome != Phase.COMPLETE || guidance != null && guidance.automatic() && !usedAutomaticIgnition;
    }

    Decision update(long gameTick, long orbitTick, boolean warping, boolean pilotPresent, boolean selected,
            double requested, boolean enginesOn, boolean trackingThrust, Vector3dc thrustAxis, double maxAcceleration,
            double ignitionAngle, double burnAngle) {
        double now = orbitTick / (double) TICKS_PER_SECOND;
        boolean jumped = previousOrbitTick >= 0 && orbitTick > previousOrbitTick + 1;
        double previous = previousOrbitTick / (double) TICKS_PER_SECOND;
        previousOrbitTick = orbitTick;
        if (automaticBurn && !selected) {
            cancel();
        }

        boolean fresh = pilotPresent && guidance != null && gameTick - receivedAt < TICKS_PER_SECOND
                && orbitTick - guidance.sampleTick() <= TICKS_PER_SECOND;
        boolean manualRequest = selected && requested > 0 && enginesOn;
        if (selected && (guidance == null || !fresh && (manualRequest || automaticBurn || outcome == Phase.INTERRUPTED))) {
            outcome = Phase.INTERRUPTED;
            usedAutomaticIgnition = true;
            takeManualControl();
            return Decision.stop(outcome);
        }
        if (guidance == null) {
            return Decision.coast(outcome);
        }
        if (selected && outcome == Phase.COMPLETE) {
            return Decision.stop(outcome);
        }

        var residual = history.correct(guidance.sampleTick(), guidance.remaining());
        if (fresh && outcome != Phase.COMPLETE && (!Double.isNaN(ignitionDeltaV) || trackingThrust)) {
            trackRemaining(residual);
        }
        double angle = Math.acos(Math.clamp(thrustAxis.dot(direction), -1, 1));
        Phase phase = outcome;
        boolean align = false;
        boolean ignite = false;
        if (guidance.automatic() && !usedAutomaticIgnition && !manualRequest) {
            boolean crossedInWarp = warping || jumped && previous < guidance.ignitionSeconds();
            phase = ignitionPhase(guidance, now, crossedInWarp, fresh, enginesOn, angle, ignitionAngle, maxAcceleration);
            if (phase == Phase.MISSED) {
                outcome = phase;
                usedAutomaticIgnition = true;
            } else if (fresh && !requestedAlignment && now >= guidance.ignitionSeconds() - ALIGN_BEFORE_SECONDS) {
                requestedAlignment = true;
                align = true;
            }
            if (phase == Phase.BURNING) {
                automaticBurn = true;
                ignite = true;
                selected = true;
                requested = 1;
            }
        }
        if (!selected || warping || requested <= 0 || !enginesOn || !fresh) {
            if (phase == Phase.NONE && selected) {
                phase = !enginesOn ? Phase.ENGINES_OFF : maxAcceleration > 0 ? Phase.READY : Phase.NO_THRUST;
            }
            if (automaticBurn && !enginesOn) {
                phase = Phase.ENGINES_OFF;
            }
            return new Decision(phase, selected && !enginesOn ? requested : 0, align, false, false);
        }

        usedAutomaticIgnition = true;
        if (maxAcceleration > 0 && Double.isNaN(ignitionDeltaV)) {
            // Keep the planned direction for the initial thrust tick, then steer by the measured residual.
            ignitionDeltaV = residual.length();
            remaining = ignitionDeltaV;
        }
        outcome = Phase.NONE;
        if (automaticBurn && residual.length() > tolerance(guidance.nodeDeltaV())) {
            if (!(maxAcceleration > 0)) {
                return Decision.coast(Phase.NO_THRUST);
            }
            waitingForAlignment = angle > (waitingForAlignment ? ignitionAngle : burnAngle);
            if (waitingForAlignment) {
                return Decision.coast(Phase.ALIGNING);
            }
        }
        var burn = burnThrottle(residual.dot(thrustAxis), guidance.nodeDeltaV(), maxAcceleration, requested);
        if (burn.phase() == Phase.COMPLETE) {
            outcome = burn.phase();
            remaining = residual.length();
            automaticBurn = false;
            return new Decision(outcome, 0, align, ignite, true);
        }
        return new Decision(burn.phase(), burn.throttle(), align, ignite, false);
    }

    private void trackRemaining(Vector3dc residual) {
        remaining = residual.length();
        if (Double.isNaN(ignitionDeltaV)) {
            ignitionDeltaV = remaining;
        }
        if (!directionLocked) {
            if (remaining <= Math.max(1, ignitionDeltaV * 0.1)) {
                directionLocked = true;
            } else {
                residual.normalize(direction);
            }
        }
    }

    static Phase ignitionPhase(Guidance guidance, double now, boolean crossedInWarp, boolean fresh, boolean enginesOn,
            double angle, double ignitionAngle, double maxAcceleration) {
        if (now >= guidance.nodeSeconds() || crossedInWarp && now >= guidance.ignitionSeconds()) {
            return Phase.MISSED;
        }
        if (fresh && enginesOn && !(maxAcceleration > 0)) {
            return Phase.NO_THRUST;
        }
        if (!(now >= guidance.ignitionSeconds()) || !fresh) {
            return Phase.WAITING;
        }
        if (!enginesOn) {
            return Phase.ENGINES_OFF;
        }
        return angle <= ignitionAngle ? Phase.BURNING : Phase.ALIGNING;
    }

    static Burn burnThrottle(double axialDeltaV, double nodeDeltaV, double maxAcceleration, double requested) {
        double tolerance = tolerance(nodeDeltaV);
        if (axialDeltaV <= tolerance) {
            return new Burn(0, Phase.COMPLETE);
        }
        if (!(maxAcceleration > 0)) {
            return new Burn(0, Phase.NO_THRUST);
        }
        double taperDeltaV = maxAcceleration * TAPER_SECONDS;
        // Aim below the cutoff so the throttle reaches it instead of approaching it asymptotically.
        double target = Math.max(0, tolerance - 0.5 * requested * taperDeltaV);
        double throttle = Math.min(requested, (axialDeltaV - target) / taperDeltaV);
        return new Burn(throttle, throttle < requested ? Phase.TAPERING : Phase.BURNING);
    }

    public static double tolerance(double nodeDeltaV) {
        return Math.max(0.2, nodeDeltaV * 0.01);
    }

    public record Guidance(Vector3dc direction, Vector3dc remaining, long sampleTick, double ignitionSeconds,
                           double nodeSeconds, double nodeDeltaV, boolean automatic) {
        boolean valid() {
            return Math.abs(direction.lengthSquared() - 1) <= 1e-6 && Double.isFinite(remaining.lengthSquared())
                    && sampleTick >= 0 && Double.isFinite(nodeSeconds) && nodeSeconds >= 0
                    && (Double.isNaN(ignitionSeconds) || Double.isFinite(ignitionSeconds) && ignitionSeconds <= nodeSeconds)
                    && Double.isFinite(nodeDeltaV) && nodeDeltaV > 0;
        }
    }

    public enum Phase {
        NONE, READY, WAITING, ALIGNING, ENGINES_OFF, BURNING, TAPERING, COMPLETE, INTERRUPTED, MISSED, CANCELLED,
        NO_THRUST;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    record Burn(double throttle, Phase phase) {}

    record Decision(Phase phase, double throttle, boolean align, boolean ignite, boolean clearThrottle) {
        static Decision coast(Phase phase) {
            return new Decision(phase, 0, false, false, false);
        }

        static Decision stop(Phase phase) {
            return new Decision(phase, 0, false, false, true);
        }
    }

    static final class ImpulseHistory {
        private final ArrayDeque<Impulse> impulses = new ArrayDeque<>();

        void record(long endTick, Vector3dc deltaV) {
            while (!impulses.isEmpty() && impulses.getFirst().endTick() <= endTick - HISTORY_TICKS) {
                impulses.removeFirst();
            }
            if (!impulses.isEmpty() && impulses.getLast().endTick() == endTick) {
                impulses.getLast().deltaV().add(deltaV);
            } else {
                impulses.addLast(new Impulse(endTick, new Vector3d(deltaV)));
            }
        }

        Vector3d correct(long sampleTick, Vector3dc measured) {
            var residual = new Vector3d(measured);
            for (var impulse : impulses.reversed()) {
                if (impulse.endTick() <= sampleTick) {
                    break;
                }
                residual.sub(impulse.deltaV());
            }
            return residual;
        }

        private record Impulse(long endTick, Vector3d deltaV) {}
    }
}
