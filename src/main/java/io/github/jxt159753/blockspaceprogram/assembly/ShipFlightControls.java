package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.function.BooleanSupplier;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.*;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightInput.*;

/** Arbitrates the pilot and automation and resolves their setpoints into normalized actuator inputs. */
public final class ShipFlightControls {
    private static final double THROTTLE_STEP = 0.05;
    static final double WHEEL_ACCELERATION = 1.5;
    private static final double ATTITUDE_GAIN = 6;
    private static final double ANGULAR_DAMPING = 4.5;
    private static final double VERTICAL_SPEED_GAIN = 1.5;
    private static final double MIN_TRACKING_SPEED_SQUARED = 0.01;
    private static final double ANGULAR_DEADBAND_SQUARED = 1e-6;

    private final Vector3d axes = new Vector3d();
    private final Vector3d directAxes = new Vector3d();
    private final Vector3d directTranslation = new Vector3d();
    private final Quaterniond heading = new Quaterniond();
    @Nullable private Vector3dc maneuverDirection;
    private AttitudeMode attitudeMode = AttitudeMode.MANUAL;
    private ThrottleMode throttleMode = ThrottleMode.MANUAL;
    private double throttleTarget;
    private double pilotThrottle;
    private double throttle;
    private boolean rcsEnabled;
    @Nullable
    private BooleanSupplier remote;

    ShipFlightControls() {}

    public AttitudeMode attitudeMode() {
        return attitudeMode;
    }

    public ThrottleMode throttleMode() {
        return throttleMode;
    }

    double throttle() {
        return throttle;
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

    public boolean checkConnection(Quaterniondc orientation) {
        if (remote == null || remote.getAsBoolean()) {
            return false;
        }
        disconnect(orientation);
        return true;
    }

    public boolean releaseRemote(BooleanSupplier connection, Quaterniondc orientation) {
        if (remote == null || remote != connection) {
            return false;
        }
        disconnect(orientation);
        return true;
    }

    void disconnect(Quaterniondc orientation) {
        remote = null;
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
        maneuverDirection = null;
        if (source.attitudeMode == AttitudeMode.MANEUVER) {
            setAttitudeMode(AttitudeMode.HOLD, orientation);
        } else {
            attitudeMode = source.attitudeMode;
            directAxes.set(source.directAxes);
            heading.set(rotation).mul(source.heading);
        }
        checkConnection(orientation);
    }

    void tickPilot(int keys) {
        if ((keys & CUTOFF) != 0) {
            cutThrottle();
        } else if ((keys & (THROTTLE_UP | THROTTLE_DOWN)) != 0) {
            double previous = throttleMode == ThrottleMode.MANUAL ? pilotThrottle : throttle;
            pilotThrottle = Math.clamp(previous + THROTTLE_STEP * axis(keys, THROTTLE_UP, THROTTLE_DOWN), 0, 1);
        }
    }

    void clearPilot() {
        pilotThrottle = 0;
        if (throttleMode == ThrottleMode.MANUAL) {
            throttle = 0;
        }
    }

    private void cutThrottle() {
        throttleMode = ThrottleMode.MANUAL;
        throttleTarget = 0;
        pilotThrottle = 0;
        throttle = 0;
    }

    void setThrottle(ThrottleMode mode, double target) {
        if (!Double.isFinite(target) || (mode == ThrottleMode.DIRECT && (target < 0 || target > 1))
                || (mode == ThrottleMode.THRUST_TO_WEIGHT && target < 0)) {
            throw new IllegalArgumentException("Invalid throttle target");
        }
        if (mode == ThrottleMode.MANUAL) {
            pilotThrottle = throttle;
        }
        throttleMode = mode;
        throttleTarget = target;
    }

    boolean needsThrustEstimate() {
        return throttleMode == ThrottleMode.VERTICAL_SPEED || throttleMode == ThrottleMode.THRUST_TO_WEIGHT;
    }

    boolean requestsThrust(int keys) {
        if ((keys & CUTOFF) != 0) {
            return false;
        }
        if ((keys & (THROTTLE_UP | THROTTLE_DOWN)) != 0) {
            return (keys & THROTTLE_UP) != 0 || pilotThrottle > 0;
        }
        return switch (throttleMode) {
            case MANUAL -> pilotThrottle > 0;
            case DIRECT, THRUST_TO_WEIGHT -> throttleTarget > 0;
            // The feedback controller can request thrust as the frame changes.
            case VERTICAL_SPEED -> true;
        };
    }

    double resolveThrottle(int keys, double verticalSpeed, double accelerationToHover,
            double maxUpAcceleration, double maxThrustToWeight) {
        if ((keys & CUTOFF) != 0) {
            cutThrottle();
        } else if ((keys & (THROTTLE_UP | THROTTLE_DOWN)) != 0) {
            throttle = pilotThrottle;
        } else {
            throttle = switch (throttleMode) {
                case MANUAL -> pilotThrottle;
                case DIRECT -> throttleTarget;
                case VERTICAL_SPEED -> maxUpAcceleration > 0
                        ? Math.clamp((accelerationToHover + VERTICAL_SPEED_GAIN * (throttleTarget - verticalSpeed))
                                / maxUpAcceleration, 0, 1) : 0;
                case THRUST_TO_WEIGHT -> maxThrustToWeight > 0 ? Math.clamp(throttleTarget / maxThrustToWeight, 0, 1) : 0;
            };
        }
        return throttle;
    }

    void setAxes(double pitch, double yaw, double roll) {
        if (!isAxis(pitch) || !isAxis(yaw) || !isAxis(roll)) {
            throw new IllegalArgumentException("Attitude axes must be between -1 and 1");
        }
        attitudeMode = AttitudeMode.MANUAL;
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

    void setAttitudeMode(AttitudeMode mode, Quaterniondc orientation) {
        attitudeMode = mode;
        directAxes.zero();
        heading.set(orientation);
    }

    void setManeuverDirection(@Nullable Vector3dc direction) {
        maneuverDirection = direction;
    }

    AttitudeMode nextAttitudeMode() {
        var modes = AttitudeMode.values();
        var next = modes[(attitudeMode.ordinal() + 1) % modes.length];
        return next == AttitudeMode.MANEUVER && maneuverDirection == null ? AttitudeMode.MANUAL : next;
    }

    static Quaterniond heading(double pitch, double yaw, double roll) {
        if (!Double.isFinite(pitch) || !Double.isFinite(yaw) || !Double.isFinite(roll)) {
            throw new IllegalArgumentException("Attitude angles must be finite");
        }
        return new Quaterniond().rotationYXZ(Math.toRadians(yaw), Math.toRadians(pitch), Math.toRadians(roll));
    }

    Vector3dc resolveAxes(int keys, Quaterniondc orientation, Quaterniondc shipOrientation,
            Vector3dc velocity, Vector3dc angularVelocity) {
        if (attitudeMode == AttitudeMode.MANUAL) {
            axes.set(directAxes);
        } else {
            var direction = switch (attitudeMode) {
                case PROGRADE, RETROGRADE -> velocity.lengthSquared() >= MIN_TRACKING_SPEED_SQUARED
                        ? velocity.normalize(attitudeMode == AttitudeMode.PROGRADE ? 1 : -1, new Vector3d()) : null;
                case MANEUVER -> maneuverDirection;
                default -> null;
            };
            if (direction != null) {
                var nose = (attitudeMode == AttitudeMode.MANEUVER ? shipOrientation : orientation)
                        .transformPositiveY(new Vector3d());
                heading.rotationTo(nose, direction).mul(orientation);
            }
            var rate = orientation.transformInverse(angularVelocity, new Vector3d());
            axes.zero();
            if (attitudeMode != AttitudeMode.KILL_ROTATION) {
                var error = orientation.conjugate(new Quaterniond()).mul(heading);
                axes.set(error.x(), error.y(), error.z());
                double sine = axes.length();
                if (sine > 0) {
                    double angle = 2 * Math.atan2(sine, Math.abs(error.w()));
                    axes.mul(Math.copySign(angle / sine, error.w()));
                }
            }
            if (axes.lengthSquared() < ANGULAR_DEADBAND_SQUARED && rate.lengthSquared() < ANGULAR_DEADBAND_SQUARED) {
                axes.zero();
            } else {
                axes.mul(ATTITUDE_GAIN).fma(-ANGULAR_DAMPING, rate).div(WHEEL_ACCELERATION);
                axes.set(Math.clamp(axes.x, -1, 1), Math.clamp(axes.y, -1, 1), Math.clamp(axes.z, -1, 1));
            }
        }
        return axes.set(pilotAxis(keys, PITCH_DOWN, PITCH_UP, axes.x),
                pilotAxis(keys, YAW_LEFT, YAW_RIGHT, axes.y),
                pilotAxis(keys, ROLL_RIGHT, ROLL_LEFT, axes.z));
    }

    private static double pilotAxis(int keys, int positive, int negative, double automated) {
        return (keys & (positive | negative)) != 0 ? axis(keys, positive, negative) : automated;
    }
}
