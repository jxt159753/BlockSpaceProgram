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
    private static final double RCS_CUTOFF_FRACTION = 0.9;

    private final ImpulseHistory history = new ImpulseHistory();
    private final Vector3d direction = new Vector3d();
    private final Vector3d residualVelocity = new Vector3d();
    @Nullable private Guidance guidance;
    private long receivedAt;
    private long previousOrbitTick = -1;
    private double nodeSeconds = Double.NaN;
    private double ignitionDeltaV = Double.NaN;
    private boolean directionLocked;
    private boolean requestedAlignment;
    private boolean usedAutomaticIgnition;
    private boolean automaticBurn;
    private boolean waitingForAlignment;
    private boolean manualRcs;
    @Nullable private Propulsion propulsion;
    private Plan plan = Plan.MAIN_ENGINE;
    private double ignitionSeconds = Double.NaN;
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
            manualRcs = false;
            propulsion = null;
            plan = Plan.MAIN_ENGINE;
            ignitionSeconds = Double.NaN;
            outcome = Phase.NONE;
        }
        if (guidance == null || changed || update.sampleTick() >= guidance.sampleTick()) {
            if (Double.isNaN(ignitionDeltaV) && outcome != Phase.COMPLETE) {
                direction.set(update.direction());
                residualVelocity.set(update.remaining());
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
        if (outcome == Phase.NONE && (usingRcs() || automaticBurn || guidance != null && guidance.automatic())) {
            outcome = Phase.CANCELLED;
            usedAutomaticIgnition = true;
        }
        manualRcs = true;
        if (usingRcs()) {
            propulsion = null;
        }
        takeManualControl();
    }

    void takeTranslationControl() {
        if (usingRcs() && outcome != Phase.COMPLETE) {
            manualRcs = true;
            takeManualControl();
        }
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
        return residualVelocity.length();
    }

    Vector3dc residualVelocity() {
        return residualVelocity;
    }

    Plan plan() {
        return plan;
    }

    double ignitionSeconds() {
        return ignitionSeconds;
    }

    double mainTolerance() {
        return guidance == null ? 0 : tolerance(guidance.nodeDeltaV());
    }

    boolean needsThrustEstimate(boolean selected) {
        return !usingRcs() && (selected && outcome != Phase.COMPLETE || guidance != null && guidance.automatic() && !usedAutomaticIgnition);
    }

    Decision update(long gameTick, long orbitTick, boolean warping, boolean pilotPresent, boolean selected,
            double requested, boolean enginesOn, boolean trackingThrust, Vector3dc thrustAxis, double maxAcceleration,
            double ignitionAngle, double burnAngle, Rcs rcs) {
        double now = orbitTick / (double) TICKS_PER_SECOND;
        boolean jumped = previousOrbitTick >= 0 && orbitTick > previousOrbitTick + 1;
        double previous = previousOrbitTick / (double) TICKS_PER_SECOND;
        previousOrbitTick = orbitTick;
        if (!selected && (automaticBurn || usingRcs())) {
            cancel();
        }

        boolean fresh = pilotPresent && guidance != null && gameTick - receivedAt < TICKS_PER_SECOND
                && orbitTick - guidance.sampleTick() <= TICKS_PER_SECOND;
        boolean pilotRequestsThrust = selected && requested > 0;
        if (selected && (guidance == null || !fresh && (usingRcs() || pilotRequestsThrust && enginesOn
                || automaticBurn || outcome == Phase.INTERRUPTED))) {
            outcome = Phase.INTERRUPTED;
            usedAutomaticIgnition = true;
            propulsion = null;
            takeManualControl();
            return Decision.stop(outcome);
        }
        if (guidance == null) {
            return Decision.coast(outcome);
        }
        if (outcome == Phase.COMPLETE) {
            return selected ? Decision.stop(outcome) : Decision.coast(outcome);
        }

        var residual = history.correct(guidance.sampleTick(), guidance.remaining());
        if (fresh) {
            residualVelocity.set(residual);
            if (!usingRcs() && (!Double.isNaN(ignitionDeltaV) || trackingThrust)) {
                trackDirection(residual);
            }
        }
        if (outcome == Phase.CANCELLED && plan.method() == Method.RCS) {
            return Decision.coast(outcome);
        }

        boolean canCorrect = rcs.enabled() && rcs.available() && !manualRcs;
        if (propulsion == null) {
            double acceleration = canCorrect && rcs.maxSeconds() > 0 ? rcs.acceleration().along(guidance.direction(), true) : 0;
            plan = plan(guidance.nodeDeltaV(), acceleration, rcs.maxSeconds(), canCorrect);
        } else if (propulsion == Propulsion.MAIN_ENGINE) {
            plan = canCorrect ? Plan.MAIN_ENGINE_RCS : Plan.MAIN_ENGINE;
        }
        boolean pureRcs = plan.method() == Method.RCS;
        ignitionSeconds = pureRcs ? guidance.nodeSeconds() - plan.rcsSeconds() / 2 : guidance.ignitionSeconds();
        boolean tinyNode = guidance.nodeDeltaV() <= mainTolerance();
        boolean autoPending = guidance.automatic() && !usedAutomaticIgnition;
        if (tinyNode && !usingRcs() && !manualRcs && (selected || autoPending && now < guidance.nodeSeconds()) && !canCorrect) {
            return Decision.coast(rcs.enabled() ? Phase.NO_THRUST : Phase.NEEDS_RCS);
        }
        if (usingRcs()) {
            return warping || !fresh ? Decision.coast(Phase.WAITING) : translate(rcs, residual, false);
        }

        boolean rcsOnlyAtCutoff = tinyNode && canCorrect;
        boolean translating = pureRcs || rcsOnlyAtCutoff;
        boolean manualRequest = pilotRequestsThrust && (enginesOn || translating);
        double angle = Math.acos(Math.clamp(thrustAxis.dot(direction), -1, 1));
        Phase phase = outcome;
        boolean align = false;
        boolean ignite = false;
        if (autoPending && !manualRequest) {
            boolean crossedInWarp = warping || jumped && previous < ignitionSeconds;
            phase = ignitionPhase(guidance.nodeSeconds(), ignitionSeconds, now, crossedInWarp, fresh, translating || enginesOn,
                    translating ? 0 : angle, ignitionAngle, translating || maxAcceleration > 0);
            if (phase == Phase.MISSED) {
                outcome = phase;
                usedAutomaticIgnition = true;
            } else if (fresh && !requestedAlignment && now >= ignitionSeconds - ALIGN_BEFORE_SECONDS) {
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
        if (!selected || warping || requested <= 0 || !enginesOn && !translating || !fresh) {
            if (phase == Phase.NONE && selected) {
                phase = translating ? Phase.READY : !enginesOn ? Phase.ENGINES_OFF
                        : maxAcceleration > 0 ? Phase.READY : Phase.NO_THRUST;
            }
            if (automaticBurn && !enginesOn) {
                phase = Phase.ENGINES_OFF;
            }
            return new Decision(phase, selected && !enginesOn && !translating ? requested : 0, align, false, false);
        }

        usedAutomaticIgnition = true;
        outcome = Phase.NONE;
        if (translating) {
            propulsion = pureRcs ? Propulsion.PURE_RCS : Propulsion.RCS_CORRECTION;
            return translate(rcs, residual, ignite).withAlignment(align);
        }
        if (maxAcceleration > 0 && Double.isNaN(ignitionDeltaV)) {
            // Keep the planned direction for the initial thrust tick, then steer by the measured residual.
            ignitionDeltaV = residual.length();
        }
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
            if (canCorrect) {
                propulsion = Propulsion.RCS_CORRECTION;
                return translate(rcs, residual, ignite).withAlignment(align);
            }
            return finish(align, ignite);
        }
        if (burn.throttle() > 0) {
            propulsion = Propulsion.MAIN_ENGINE;
        }
        return new Decision(burn.phase(), burn.throttle(), align, ignite, false);
    }

    private boolean usingRcs() {
        return propulsion == Propulsion.PURE_RCS || propulsion == Propulsion.RCS_CORRECTION;
    }

    private Decision translate(Rcs rcs, Vector3d residual, boolean ignite) {
        if (rcs.manualTranslation()) {
            takeTranslationControl();
        }
        double remaining = residual.length();
        // Leave margin for orbit-sample jitter as the last impulse settles.
        double cutoff = rcs.tolerance() * (manualRcs ? 1 : RCS_CUTOFF_FRACTION);
        if (remaining <= cutoff) {
            return finish(false, ignite);
        }
        if (manualRcs) {
            return Decision.stop(Phase.MANUAL_RCS);
        }
        if (!rcs.enabled()) {
            Phase unavailable = mainTolerance() >= guidance.nodeDeltaV() ? Phase.NEEDS_RCS : Phase.WAITING;
            return new Decision(unavailable, 0, false, ignite, true);
        }
        var unit = residual.div(remaining, new Vector3d());
        var burn = taper(remaining, cutoff, rcs.acceleration().along(unit, false), 1);
        return new Decision(burn.phase(), 0, false, ignite, true, unit.mul(burn.throttle()));
    }

    private Decision finish(boolean align, boolean ignite) {
        outcome = Phase.COMPLETE;
        automaticBurn = false;
        return new Decision(outcome, 0, align, ignite, true);
    }

    private void trackDirection(Vector3dc residual) {
        double remaining = residual.length();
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

    static Phase ignitionPhase(double nodeSeconds, double ignitionSeconds, double now, boolean crossedInWarp, boolean fresh,
            boolean enginesOn, double angle, double ignitionAngle, boolean thrustAvailable) {
        if (now >= nodeSeconds || crossedInWarp && now >= ignitionSeconds) {
            return Phase.MISSED;
        }
        if (fresh && enginesOn && !thrustAvailable) {
            return Phase.NO_THRUST;
        }
        if (!(now >= ignitionSeconds) || !fresh) {
            return Phase.WAITING;
        }
        if (!enginesOn) {
            return Phase.ENGINES_OFF;
        }
        return angle <= ignitionAngle ? Phase.BURNING : Phase.ALIGNING;
    }

    static Burn burnThrottle(double axialDeltaV, double nodeDeltaV, double maxAcceleration, double requested) {
        return taper(axialDeltaV, tolerance(nodeDeltaV), maxAcceleration, requested);
    }

    private static Burn taper(double axialDeltaV, double tolerance, double maxAcceleration, double requested) {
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

    public static Plan plan(double nodeDeltaV, double rcsAcceleration, double maxSeconds, boolean canCorrect) {
        if (canCorrect && nodeDeltaV > 0 && rcsAcceleration > 0 && nodeDeltaV <= rcsAcceleration * maxSeconds) {
            return new Plan(Method.RCS, nodeDeltaV / rcsAcceleration);
        }
        return canCorrect ? Plan.MAIN_ENGINE_RCS : Plan.MAIN_ENGINE;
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
        NO_THRUST, NEEDS_RCS, MANUAL_RCS;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private enum Propulsion { MAIN_ENGINE, PURE_RCS, RCS_CORRECTION }

    public enum Method {
        MAIN_ENGINE, RCS, MAIN_ENGINE_RCS;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public record Plan(Method method, double rcsSeconds) {
        public static final Plan MAIN_ENGINE = new Plan(Method.MAIN_ENGINE, 0);
        private static final Plan MAIN_ENGINE_RCS = new Plan(Method.MAIN_ENGINE_RCS, 0);
    }

    @FunctionalInterface
    interface TranslationAcceleration {
        double along(Vector3dc direction, boolean pure);
    }

    record Rcs(boolean enabled, boolean available, double maxSeconds, double tolerance, boolean manualTranslation,
               TranslationAcceleration acceleration) {}

    record Burn(double throttle, Phase phase) {}

    record Decision(Phase phase, double throttle, boolean align, boolean ignite, boolean clearThrottle, Vector3dc translation) {
        private static final Vector3dc ZERO = new Vector3d();

        Decision(Phase phase, double throttle, boolean align, boolean ignite, boolean clearThrottle) {
            this(phase, throttle, align, ignite, clearThrottle, ZERO);
        }

        Decision withAlignment(boolean align) {
            return align ? new Decision(phase, throttle, true, ignite, clearThrottle, translation) : this;
        }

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
