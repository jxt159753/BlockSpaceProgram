package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.function.BooleanSupplier;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.*;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightInput.*;

/** Arbitrates pilot and automation inputs for thrust, translation and attitude. */
public final class ShipFlightControls {
    public static final double MIN_TRACKING_SPEED_SQUARED = 0.01;
    private static final double VERTICAL_SPEED_GAIN = 1.5;
    private static final double RATE_RESPONSE_SECONDS = 0.05;
    private static final double CAPTURE_RATE = 0.001;
    private static final double BRAKING_PROGRESS = 1e-5;
    private static final double BRAKING_SETTLE_SECONDS = 0.25;

    private final Vector3d axes = new Vector3d();
    private final Vector3d directAxes = new Vector3d();
    private final Vector3d directTranslation = new Vector3d();
    // Keep the target ship pose when a different seat takes control.
    private final Quaterniond shipHeading = new Quaterniond();
    @Nullable private Vector3dc maneuverDirection;
    private boolean maneuverHoldsHeading;
    @Nullable private Vector3dc targetDirection;
    @Nullable private Quaterniondc dockingHeading;
    private boolean computerAttitude;
    private boolean steeringHeading;
    private double lowestBrakingRate;
    private double brakingSettleSeconds;
    private AttitudeMode attitudeMode = AttitudeMode.MANUAL;
    private ThrottleMode throttleMode = ThrottleMode.MANUAL;
    private double throttleTarget;
    private double pilotThrottle;
    private double throttle;
    private int throttleDirection;
    private double throttleHeldSeconds;
    private boolean pilotThrottleOverride;
    private boolean enginesOn = true;
    private boolean rcsEnabled;
    @Nullable
    private BooleanSupplier remote;

    ShipFlightControls() {}

    public AttitudeMode attitudeMode() {
        return attitudeMode;
    }

    AttitudeMode effectiveAttitudeMode(boolean damp) {
        return damp ? AttitudeMode.KILL_ROTATION : attitudeMode;
    }

    void setManeuverHoldsHeading(boolean hold, Quaterniondc orientation) {
        if (hold && !maneuverHoldsHeading && attitudeMode == AttitudeMode.MANEUVER) {
            setAttitudeMode(AttitudeMode.MANEUVER, orientation);
        }
        maneuverHoldsHeading = hold;
    }

    boolean dampsUnattended(boolean piloted, double wheelTorque) {
        return !piloted && remote == null && !computerAttitude && wheelTorque > 0;
    }

    void endRecovery(Quaterniondc orientation) {
        holdAtZeroThrottle(orientation);
        computerAttitude = false;
        setRcs(false);
    }

    void useComputerAttitude() {
        computerAttitude = true;
    }

    public ThrottleMode throttleMode() {
        return throttleMode;
    }

    double throttle() {
        return throttle;
    }

    public boolean enginesOn() {
        return enginesOn;
    }

    void setEngines(boolean enabled) {
        enginesOn = enabled;
    }

    Vector3dc axes() {
        return axes;
    }

    boolean rcsEnabled() {
        return rcsEnabled;
    }

    @Nullable
    BooleanSupplier remote() {
        return remote;
    }

    void connect(BooleanSupplier connection) {
        remote = connection;
    }

    public boolean checkConnection(@Nullable Quaterniondc orientation) {
        if (remote == null || remote.getAsBoolean()) {
            return false;
        }
        disconnect(orientation);
        return true;
    }

    public boolean releaseRemote(BooleanSupplier connection, @Nullable Quaterniondc orientation) {
        if (remote == null || remote != connection) {
            return false;
        }
        disconnect(orientation);
        return true;
    }

    // A computer observing automatic recovery owns the lease but not the flight controls.
    void disconnect(@Nullable Quaterniondc orientation) {
        remote = null;
        if (orientation != null) holdAtZeroThrottle(orientation);
    }

    void holdAtZeroThrottle(Quaterniondc orientation) {
        cutThrottle();
        setAttitudeMode(AttitudeMode.HOLD, orientation);
        directTranslation.zero();
    }

    void inheritForHandoff(ShipFlightControls source, Quaterniondc rotation, Quaterniondc orientation) {
        remote = source.remote;
        throttleMode = source.throttleMode;
        throttleTarget = source.throttleTarget;
        pilotThrottle = source.pilotThrottle;
        throttle = source.throttle;
        throttleDirection = source.throttleDirection;
        throttleHeldSeconds = source.throttleHeldSeconds;
        pilotThrottleOverride = source.pilotThrottleOverride;
        enginesOn = source.enginesOn;
        if (throttleMode == ThrottleMode.MANEUVER) {
            cutThrottle();
        }
        maneuverDirection = null;
        computerAttitude = source.computerAttitude;
        if (source.attitudeMode == AttitudeMode.MANEUVER || source.attitudeMode.needsTarget()) {
            setAttitudeMode(AttitudeMode.HOLD, orientation);
        } else {
            attitudeMode = source.attitudeMode;
            directAxes.set(source.directAxes);
            shipHeading.set(rotation).mul(source.shipHeading);
            steeringHeading = source.steeringHeading;
            lowestBrakingRate = source.lowestBrakingRate;
            brakingSettleSeconds = source.brakingSettleSeconds;
        }
        checkConnection(orientation);
    }

    void tickPilot(int keys, int upPresses, int downPresses, double seconds, double tapStep, double holdDelay,
            double holdRate) {
        if ((keys & CUTOFF) != 0) {
            cutThrottle();
            return;
        }
        boolean pressed = upPresses > 0 || downPresses > 0;
        if ((keys & THROTTLE_HELD) == 0 && !pressed) {
            releaseThrottle();
            return;
        }

        int direction = axis(keys, THROTTLE_UP, THROTTLE_DOWN);
        double change = tapStep * (upPresses - downPresses);
        if (pressed || direction != throttleDirection) {
            throttleHeldSeconds = 0;
        } else if (direction != 0) {
            double elapsed = throttleHeldSeconds + seconds;
            // Only the portion of this tick beyond the delay contributes to the ramp.
            change += direction * holdRate * Math.clamp(elapsed - holdDelay, 0, seconds);
            throttleHeldSeconds = Math.min(elapsed, holdDelay);
        }
        throttleDirection = direction;
        double previous = pilotSetsThrottle() || pilotThrottleOverride ? pilotThrottle : throttle;
        pilotThrottle = Math.clamp(previous + change, 0, 1);
        pilotThrottleOverride = true;
    }

    void clearPilot() {
        releaseThrottle();
        pilotThrottle = 0;
        if (pilotSetsThrottle()) {
            throttle = 0;
        }
    }

    private void cutThrottle() {
        releaseThrottle();
        throttleMode = ThrottleMode.MANUAL;
        throttleTarget = 0;
        pilotThrottle = 0;
        throttle = 0;
    }

    private void releaseThrottle() {
        throttleDirection = 0;
        throttleHeldSeconds = 0;
        pilotThrottleOverride = false;
    }

    void setThrottle(ThrottleMode mode, double target) {
        if (mode == ThrottleMode.MANEUVER || !Double.isFinite(target) || (mode == ThrottleMode.DIRECT && (target < 0 || target > 1))
                || (mode == ThrottleMode.THRUST_TO_WEIGHT && target < 0)) {
            throw new IllegalArgumentException("Invalid throttle target");
        }
        if (mode == ThrottleMode.MANUAL) {
            pilotThrottle = throttle;
        }
        throttleMode = mode;
        throttleTarget = target;
    }

    private boolean pilotSetsThrottle() {
        return throttleMode == ThrottleMode.MANUAL || throttleMode == ThrottleMode.MANEUVER;
    }

    double pilotThrottle() {
        return pilotThrottle;
    }

    void engageManeuverThrottle(double requested) {
        throttleMode = ThrottleMode.MANEUVER;
        pilotThrottle = requested;
        throttle = requested;
        releaseThrottle();
    }

    boolean releaseManeuverThrottle() {
        if (throttleMode != ThrottleMode.MANEUVER) {
            return false;
        }
        cutThrottle();
        return true;
    }

    void cancelAutomaticManeuver(ManeuverThrottle maneuver) {
        if (maneuver.cancelAutomaticBurn() && throttleMode == ThrottleMode.MANEUVER) {
            engageManeuverThrottle(0);
        }
    }

    void inheritManeuverThrottle(ShipFlightControls source) {
        if (source.throttleMode == ThrottleMode.MANEUVER) {
            engageManeuverThrottle(source.pilotThrottle);
            throttle = source.throttle;
            enginesOn = source.enginesOn;
        }
    }

    boolean applyManeuverThrottle(ManeuverThrottle.Decision decision) {
        if (decision.clearThrottle() && decision.phase() == ManeuverThrottle.Phase.INTERRUPTED) {
            return releaseManeuverThrottle();
        }
        if (decision.ignite()) {
            engageManeuverThrottle(1);
        }
        if (throttleMode == ThrottleMode.MANEUVER) {
            if (decision.clearThrottle()) {
                pilotThrottle = 0;
            }
            throttle = decision.throttle();
        }
        return false;
    }

    boolean needsThrustEstimate() {
        return throttleMode == ThrottleMode.VERTICAL_SPEED || throttleMode == ThrottleMode.THRUST_TO_WEIGHT;
    }

    boolean requestsThrust(int keys) {
        if (!enginesOn || (keys & CUTOFF) != 0) {
            return false;
        }
        if (pilotThrottleOverride || (keys & THROTTLE_HELD) != 0) {
            return (keys & THROTTLE_UP) != 0 || pilotThrottle > 0;
        }
        return switch (throttleMode) {
            case MANUAL, MANEUVER -> pilotThrottle > 0;
            case DIRECT, THRUST_TO_WEIGHT -> throttleTarget > 0;
            // The feedback controller can request thrust as the frame changes.
            case VERTICAL_SPEED -> true;
        };
    }

    double resolveThrottle(int keys, double verticalSpeed, double accelerationToHover,
            double maxUpAcceleration, double maxThrustToWeight) {
        if ((keys & CUTOFF) != 0) {
            cutThrottle();
        } else if (pilotThrottleOverride && throttleMode != ThrottleMode.MANEUVER) {
            throttle = pilotThrottle;
        } else {
            throttle = switch (throttleMode) {
                case MANUAL -> pilotThrottle;
                case DIRECT -> throttleTarget;
                case VERTICAL_SPEED -> maxUpAcceleration > 0
                        ? Math.clamp((accelerationToHover + VERTICAL_SPEED_GAIN * (throttleTarget - verticalSpeed))
                                / maxUpAcceleration, 0, 1) : 0;
                case THRUST_TO_WEIGHT -> maxThrustToWeight > 0 ? Math.clamp(throttleTarget / maxThrustToWeight, 0, 1) : 0;
                case MANEUVER -> throttle;
            };
        }
        return throttle;
    }

    void setAxes(double pitch, double yaw, double roll) {
        if (!isAxis(pitch) || !isAxis(yaw) || !isAxis(roll)) {
            throw new IllegalArgumentException("Attitude axes must be between -1 and 1");
        }
        attitudeMode = AttitudeMode.MANUAL;
        steeringHeading = false;
        directAxes.set(pitch, yaw, roll);
    }

    void setRcs(boolean enabled) {
        rcsEnabled = enabled;
        if (!enabled) {
            directTranslation.zero();
        }
    }

    void setTranslation(double x, double y, double z) {
        if (!isAxis(x) || !isAxis(y) || !isAxis(z)) {
            throw new IllegalArgumentException("Translation axes must be between -1 and 1");
        }
        if (rcsEnabled) {
            directTranslation.set(x, y, z);
        }
    }

    Vector3d resolveTranslation(int keys) {
        if (!rcsEnabled) {
            return new Vector3d();
        }
        return new Vector3d(pilotAxis(keys, TRANSLATE_RIGHT, TRANSLATE_LEFT, directTranslation.x),
                pilotAxis(keys, TRANSLATE_UP, TRANSLATE_DOWN, directTranslation.y),
                pilotAxis(keys, TRANSLATE_BACK, TRANSLATE_FORWARD, directTranslation.z));
    }

    private static boolean isAxis(double value) {
        return value >= -1 && value <= 1;
    }

    void setAttitudeMode(AttitudeMode mode, Quaterniondc shipOrientation) {
        attitudeMode = mode;
        targetDirection = null;
        dockingHeading = null;
        steeringHeading = false;
        directAxes.zero();
        shipHeading.set(shipOrientation);
    }

    void setManeuverDirection(@Nullable Vector3dc direction) {
        maneuverDirection = direction;
    }

    boolean hasManeuverDirection() {
        return maneuverDirection != null;
    }

    @Nullable
    public static String attitudeModeUnavailable(AttitudeMode mode, boolean hasGuidance, boolean hasTarget,
            boolean hasPorts) {
        if (mode.needsTarget() && !hasTarget) {
            return "flight.blockspaceprogram.rendezvous.target_missing";
        }
        return switch (mode) {
            case MANEUVER -> hasGuidance ? null : "flight.blockspaceprogram.maneuver_missing";
            case ALIGN_DOCKING_PORT -> hasPorts ? null : "flight.blockspaceprogram.rendezvous.ports_missing";
            default -> null;
        };
    }

    @Nullable
    public static String throttleModeUnavailable(ThrottleMode mode, boolean hasGuidance) {
        return switch (mode) {
            case DIRECT -> "flight.blockspaceprogram.throttle.direct_computer_only";
            case MANEUVER -> hasGuidance ? null : "flight.blockspaceprogram.maneuver_missing";
            default -> null;
        };
    }

    void setTargetGuidance(@Nullable Vector3dc direction, @Nullable Quaterniondc heading) {
        targetDirection = direction;
        dockingHeading = heading;
    }

    @Nullable
    AttitudeMode toggledManeuverMode() {
        if (!hasManeuverDirection()) {
            return null;
        }
        return attitudeMode == AttitudeMode.MANEUVER ? AttitudeMode.HOLD : AttitudeMode.MANEUVER;
    }

    static Quaterniond heading(double pitch, double yaw, double roll) {
        if (!Double.isFinite(pitch) || !Double.isFinite(yaw) || !Double.isFinite(roll)) {
            throw new IllegalArgumentException("Attitude angles must be finite");
        }
        return new Quaterniond().rotationYXZ(Math.toRadians(yaw), Math.toRadians(pitch), Math.toRadians(roll));
    }

    Vector3d resolveAttitudeAcceleration(int keys, Quaterniondc shipOrientation, Vector3dc position, Vector3dc velocity,
            Vector3dc angularVelocity, double seconds, AttitudeRateController.Limits limits,
            AttitudeRateController.Authority authority) {
        return resolveAttitudeAcceleration(keys, shipOrientation, position, velocity, angularVelocity, seconds, limits, authority,
                attitudeMode);
    }

    Vector3d resolveAttitudeAcceleration(int keys, Quaterniondc shipOrientation, Vector3dc position, Vector3dc velocity,
            Vector3dc angularVelocity, double seconds, AttitudeRateController.Limits limits,
            AttitudeRateController.Authority authority, AttitudeMode mode) {
        return prepareAttitude(keys, shipOrientation, position, velocity, angularVelocity, seconds, limits,
                authority.pilotToShipRotation(), mode).apply(authority);
    }

    Function<AttitudeRateController.Authority, Vector3d> prepareAttitude(int keys, Quaterniondc shipOrientation,
            Vector3dc position, Vector3dc velocity, Vector3dc angularVelocity, double seconds,
            AttitudeRateController.Limits limits, Quaterniondc pilotToShip, AttitudeMode mode) {
        if (mode == AttitudeMode.MANEUVER && maneuverHoldsHeading) {
            mode = AttitudeMode.HOLD;
        }
        var pilot = new Vector3d(axis(keys, PITCH_DOWN, PITCH_UP), axis(keys, YAW_LEFT, YAW_RIGHT),
                axis(keys, ROLL_RIGHT, ROLL_LEFT));
        if (mode == AttitudeMode.MANUAL) {
            blendPilotAxes(keys, pilot, axes.set(directAxes));
            return authority -> pilotToShip.transform(authority.direct(axes));
        }

        var pilotOrientation = new Quaterniond(shipOrientation).mul(pilotToShip);
        trackDirection(mode, pilotOrientation, shipOrientation, position, velocity);
        var rate = pilotOrientation.transformInverse(angularVelocity, new Vector3d());
        boolean steering = pilot.lengthSquared() > 0;
        if (mode == AttitudeMode.HOLD) {
            if (steering) {
                steeringHeading = true;
                lowestBrakingRate = Double.POSITIVE_INFINITY;
                brakingSettleSeconds = 0;
            } else if (steeringHeading && brakingComplete(rate.length(), seconds)) {
                shipHeading.set(shipOrientation);
                steeringHeading = false;
            }
        }
        var error = mode == AttitudeMode.KILL_ROTATION || steeringHeading ? new Vector3d()
                : AttitudeRateController.rotationError(pilotOrientation, new Quaterniond(shipHeading).mul(pilotToShip));
        return authority -> {
            var target = AttitudeRateController.headingRate(new Vector3d(error), authority);
            blendPilotAxes(keys, steering ? AttitudeRateController.pilotRate(pilot, limits, authority) : pilot, target);
            var acceleration = authority.limit(target.sub(rate).div(Math.max(seconds, RATE_RESPONSE_SECONDS)));
            axes.set(acceleration).div(AttitudeRateController.MAX_ACCELERATION);
            return pilotToShip.transform(acceleration);
        };
    }

    private boolean brakingComplete(double rate, double seconds) {
        if (rate <= CAPTURE_RATE) {
            return true;
        }
        // Keep braking while making progress. A sustained external torque can leave a residual spin.
        if (rate < lowestBrakingRate - BRAKING_PROGRESS) {
            lowestBrakingRate = rate;
            brakingSettleSeconds = 0;
            return false;
        }
        brakingSettleSeconds += seconds;
        return brakingSettleSeconds >= BRAKING_SETTLE_SECONDS;
    }

    private void trackDirection(AttitudeMode mode, Quaterniondc pilotOrientation, Quaterniondc shipOrientation,
            Vector3dc position, Vector3dc velocity) {
        if (mode == AttitudeMode.ALIGN_DOCKING_PORT && dockingHeading != null) {
            shipHeading.set(dockingHeading);
            return;
        }
        var direction = switch (mode) {
            case PROGRADE, RETROGRADE -> velocity.lengthSquared() >= MIN_TRACKING_SPEED_SQUARED
                    ? velocity.normalize(mode == AttitudeMode.PROGRADE ? 1 : -1, new Vector3d()) : null;
            case NORMAL, ANTI_NORMAL, RADIAL_OUT, RADIAL_IN -> normalOrRadial(mode, position, velocity);
            case MANEUVER -> maneuverDirection;
            case TARGET_RETROGRADE, POINT_AT_TARGET -> targetDirection;
            default -> null;
        };
        if (direction != null) {
            var nose = pilotOrientation.transformPositiveY(new Vector3d());
            shipHeading.rotationTo(nose, direction).mul(shipOrientation);
        }
    }

    @Nullable
    private static Vector3dc normalOrRadial(AttitudeMode mode, Vector3dc position, Vector3dc velocity) {
        var directions = FlightAttitudeDirections.from(position, velocity);
        if (directions == null) {
            return null;
        }
        return switch (mode) {
            case NORMAL -> directions.normal();
            case ANTI_NORMAL -> directions.antiNormal();
            case RADIAL_OUT -> directions.radialOut();
            case RADIAL_IN -> directions.radialIn();
            default -> throw new IllegalArgumentException("Expected a normal or radial attitude mode: " + mode);
        };
    }

    private static void blendPilotAxes(int keys, Vector3dc pilot, Vector3d automatic) {
        automatic.set((keys & (PITCH_DOWN | PITCH_UP)) == 0 ? automatic.x : pilot.x(),
                (keys & (YAW_LEFT | YAW_RIGHT)) == 0 ? automatic.y : pilot.y(),
                (keys & (ROLL_RIGHT | ROLL_LEFT)) == 0 ? automatic.z : pilot.z());
    }

    private static double pilotAxis(int keys, int positive, int negative, double automated) {
        return (keys & (positive | negative)) != 0 ? axis(keys, positive, negative) : automated;
    }
}
