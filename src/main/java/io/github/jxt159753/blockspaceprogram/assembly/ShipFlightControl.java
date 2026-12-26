package io.github.jxt159753.blockspaceprogram.assembly;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

/** Near-surface flight telemetry and setpoints. Use on the server thread while the ship is loaded. */
public interface ShipFlightControl {
    Telemetry telemetry();

    Power power();

    void setThrottle(ThrottleMode mode, double target);

    void setEngines(boolean enabled);

    ShipEngineControl.Reading engineReading();

    boolean setEngine(int number, @Nullable Boolean enabled, @Nullable Integer limit);

    /** Returns the one-based reference node number, or zero for the pilot's seat. */
    int getControlReference();

    boolean setControlReference(int number);

    void setAxes(double pitch, double yaw, double roll);

    void setRcs(boolean enabled);

    void setTranslation(double x, double y, double z);

    void setAttitudeMode(AttitudeMode mode);

    void holdAttitude(double pitch, double yaw, double roll);

    /** Hold a hull orientation in the world frame, independent of the currently selected seat. */
    void holdShipOrientation(Quaterniondc orientation);

    boolean requestStage();

    boolean setLandingLegs(boolean deployed);

    List<ShipJoints.Reading> jointReadings();

    List<ShipJoints.Connection> jointConnections();

    boolean commandJoint(int number, String mode, double value, double speed);

    /** Null toggles the whole group from its current commanded state. */
    default boolean setJointGroup(int group, @Nullable Boolean preset) {
        return JointControl.group(this, group, preset);
    }

    boolean setSolarPanels(boolean deployed);

    FuelTransfer.Reading fuelStatus();

    boolean startFuelTransfer(long layout, int source, int target);

    boolean stopFuelTransfer(long layout);

    /** Keeps one remote controller and its ship loaded while the supplied connection is live. */
    RemoteResult claimRemote(BooleanSupplier connection);

    /** Uses the same exclusive lease for instrumentation without taking over guidance. */
    default RemoteResult claimRemoteForRead(BooleanSupplier connection) {
        return claimRemote(connection);
    }

    boolean releaseRemote(BooleanSupplier connection);

    enum AttitudeMode {
        MANUAL, KILL_ROTATION, HOLD, PROGRADE, RETROGRADE, NORMAL, ANTI_NORMAL, RADIAL_OUT, RADIAL_IN, MANEUVER,
        TARGET_RETROGRADE, POINT_AT_TARGET, ALIGN_DOCKING_PORT;

        // The enum order can change independently of the IDs used in entity data.
        private static final List<AttitudeMode> SYNC_ORDER = List.of(MANUAL, KILL_ROTATION, HOLD, PROGRADE, RETROGRADE,
                MANEUVER, TARGET_RETROGRADE, POINT_AT_TARGET, ALIGN_DOCKING_PORT, NORMAL, ANTI_NORMAL, RADIAL_OUT, RADIAL_IN);

        int syncId() {
            return SYNC_ORDER.indexOf(this);
        }

        static AttitudeMode fromSyncId(int id) {
            return id >= 0 && id < SYNC_ORDER.size() ? SYNC_ORDER.get(id) : HOLD;
        }

        boolean tracksNormalOrRadial() {
            return this == NORMAL || this == ANTI_NORMAL || this == RADIAL_OUT || this == RADIAL_IN;
        }

        public boolean needsTarget() {
            return this == TARGET_RETROGRADE || this == POINT_AT_TARGET || this == ALIGN_DOCKING_PORT;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    enum ThrottleMode {
        MANUAL, DIRECT, VERTICAL_SPEED, THRUST_TO_WEIGHT, MANEUVER;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    enum RemoteResult {
        CONNECTED, BUSY, TICKET_LIMIT
    }

    enum LandingLegStatus {
        DEPLOYED, RETRACTED, MOVING;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    record Attitude(double pitch, double yaw, double roll) {
        public static Attitude fromOrientation(Quaterniondc orientation) {
            var angles = orientation.getEulerAnglesYXZ(new Vector3d());
            return new Attitude(Math.toDegrees(angles.x), Math.toDegrees(angles.y), Math.toDegrees(angles.z));
        }
    }

    record Propellant(double fuel, double electric) {}

    record Power(double stored, double capacity, double generation, double demand) {
        public double net() {
            return generation - demand;
        }
    }

    record Telemetry(UUID shipId, ResourceLocation dimension, Vec3 position, Vec3 velocity, double altitude,
                     Attitude attitude, Vec3 angularVelocity, double mass, double fuel, double electric, double thrust,
                     double availableThrust, double gravity, double thrustToWeight, double throttle, boolean enginesOn, int stage,
                     AttitudeMode attitudeMode, ThrottleMode throttleMode, Vec3 axes, boolean landed,
                     @Nullable PlanetFlightProperties planet, double verticalSpeed, boolean rcs, Vec3 translation,
                     LandingLegStatus landingLegs, SolarPanelDeployment.Status solarPanels, int solarPanelsBroken,
                     boolean gridFinsDeployed, String recoveryPhase) {}
}
