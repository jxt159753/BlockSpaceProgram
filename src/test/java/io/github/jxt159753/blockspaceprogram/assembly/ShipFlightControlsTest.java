package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.Direction;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.assembly.FlightAttitudeDirections.SURFACE_UP;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode.ALIGN_DOCKING_PORT;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode.ANTI_NORMAL;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode.HOLD;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode.KILL_ROTATION;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode.MANEUVER;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode.NORMAL;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode.POINT_AT_TARGET;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode.PROGRADE;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode.RADIAL_IN;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode.RADIAL_OUT;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode.RETROGRADE;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode.TARGET_RETROGRADE;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.ThrottleMode.*;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightInput.*;
import static org.junit.Assert.*;

public class ShipFlightControlsTest {
    private static final AttitudeRateController.Authority AUTHORITY = new AttitudeRateController.Authority(
            new Matrix3d().scaling(8_000), new Quaterniond(), 4_000, AttitudeRateController.JetTorque.NONE);
    private static final AttitudeRateController.Limits LIMITS = new AttitudeRateController.Limits(
            Math.toRadians(10), Math.toRadians(30));
    private static final Vector3dc STILL = new Vector3d();

    @Test
    public void basicAndOrbitalModesCanBeSelectedWithoutGuidance() {
        for (var mode : List.of(AttitudeMode.MANUAL, KILL_ROTATION, HOLD, PROGRADE, RETROGRADE,
                NORMAL, ANTI_NORMAL, RADIAL_OUT, RADIAL_IN)) {
            assertNull(ShipFlightControls.attitudeModeUnavailable(mode, false, false, false));
        }
        assertNotNull(ShipFlightControls.attitudeModeUnavailable(MANEUVER, false, false, false));
        assertNull(ShipFlightControls.attitudeModeUnavailable(MANEUVER, true, false, false));
    }

    @Test
    public void targetModesRequireASelectedShipAndAnAvailablePortPair() {
        for (var mode : List.of(TARGET_RETROGRADE, POINT_AT_TARGET)) {
            assertNotNull(ShipFlightControls.attitudeModeUnavailable(mode, true, false, false));
            assertNull(ShipFlightControls.attitudeModeUnavailable(mode, false, true, false));
        }
        assertNotNull(ShipFlightControls.attitudeModeUnavailable(ALIGN_DOCKING_PORT, true, false, false));
        assertNotNull(ShipFlightControls.attitudeModeUnavailable(ALIGN_DOCKING_PORT, true, true, false));
        assertNull(ShipFlightControls.attitudeModeUnavailable(ALIGN_DOCKING_PORT, false, true, true));
    }

    @Test
    public void throttleWheelRequiresGuidanceForManeuverAndExcludesDirect() {
        for (var mode : List.of(MANUAL, VERTICAL_SPEED, THRUST_TO_WEIGHT)) {
            assertNull(ShipFlightControls.throttleModeUnavailable(mode, false));
        }
        assertNotNull(ShipFlightControls.throttleModeUnavailable(DIRECT, true));
        assertNotNull(ShipFlightControls.throttleModeUnavailable(ShipFlightControl.ThrottleMode.MANEUVER, false));
        assertNull(ShipFlightControls.throttleModeUnavailable(ShipFlightControl.ThrottleMode.MANEUVER, true));
    }

    @Test
    public void attitudeModesPreserveExistingSyncedIds() {
        assertEquals(MANEUVER, AttitudeMode.fromSyncId(5));
        assertEquals(TARGET_RETROGRADE, AttitudeMode.fromSyncId(6));
        assertEquals(POINT_AT_TARGET, AttitudeMode.fromSyncId(7));
        assertEquals(ALIGN_DOCKING_PORT, AttitudeMode.fromSyncId(8));
        for (var mode : AttitudeMode.values()) {
            assertEquals(mode, AttitudeMode.fromSyncId(mode.syncId()));
        }
    }

    @Test
    public void unattendedDampingUsesWheelAuthorityAndRespectsExplicitComputerAttitude() {
        var controls = new ShipFlightControls();
        var pose = new Quaterniond();
        assertFalse(controls.dampsUnattended(true, 4_000));
        assertFalse(controls.dampsUnattended(false, 0));
        assertTrue(controls.dampsUnattended(false, 4_000));
        assertEquals(AttitudeMode.MANUAL, controls.attitudeMode());
        var acceleration = controls.resolveAttitudeAcceleration(0, pose, SURFACE_UP, STILL, new Vector3d(0, 0, 0.12),
                0.025, LIMITS, AUTHORITY, KILL_ROTATION);
        assertEquals(-0.5, acceleration.z, 1e-10);

        controls.connect(() -> true);
        assertFalse(controls.dampsUnattended(false, 4_000));
        controls.disconnect(pose);
        controls.useComputerAttitude();
        controls.setAttitudeMode(AttitudeMode.MANUAL, pose);
        var restored = new ShipFlightControls();
        restored.inheritForHandoff(controls, pose, pose);
        assertFalse(restored.dampsUnattended(false, 4_000));
    }

    @Test
    public void keyboardAndRemoteAxesFollowTheSeatInAllFourDirections() {
        var ship = new Quaterniond();
        var up = new Vector3d(0, 1, 0);
        for (var facing : Direction.Plane.HORIZONTAL) {
            var controls = new ShipFlightControls();
            var forward = new Vector3d(facing.getStepX(), 0, facing.getStepZ());
            var right = forward.cross(up, new Vector3d());
            var back = forward.negate(new Vector3d());
            var seat = ShipSeat.rotationInShip(OctahedralGroup.IDENTITY, facing);
            var authority = new AttitudeRateController.Authority(AUTHORITY.inertia(), seat, AUTHORITY.wheelTorque(),
                    AUTHORITY.jets());
            int[] keys = {PITCH_UP, PITCH_DOWN, YAW_LEFT, YAW_RIGHT, ROLL_LEFT, ROLL_RIGHT};
            Vector3dc[] expected = {right.negate(new Vector3d()), right, up, up.negate(new Vector3d()), forward, back};
            for (int index = 0; index < keys.length; index++) {
                var actual = controls.resolveAttitudeAcceleration(keys[index], ship, SURFACE_UP, STILL, STILL, 0.05, LIMITS, authority);
                assertEquals(facing + " key " + keys[index], 0, expected[index].distance(actual.mul(2)), 1e-9);
            }

            controls.setAxes(1, 0, 0);
            var pitch = controls.resolveAttitudeAcceleration(0, ship, SURFACE_UP, STILL, STILL, 0.05, LIMITS, authority);
            assertEquals(facing.toString(), 0, right.distance(pitch.mul(2)), 1e-9);

            controls.setRcs(true);
            assertEquals(0, forward.distance(seat.transform(controls.resolveTranslation(TRANSLATE_FORWARD))), 1e-9);
            controls.setTranslation(1, 0, 0);
            assertEquals(0, right.distance(seat.transform(controls.resolveTranslation(0))), 1e-9);
        }
    }

    @Test
    public void seatYawIsComposedBeforeTheNodeRotation() {
        var node = PartPose.align(Direction.UP, Direction.NORTH, Direction.EAST, Direction.UP);
        var eastSeat = ShipSeat.rotationInShip(node, Direction.EAST);
        assertEquals(0, eastSeat.transformPositiveY(new Vector3d()).distance(1, 0, 0), 1e-7);
        var north = new Vector3d(0, 0, -1);
        var forward = node.rotate(Direction.EAST);
        assertEquals(0, eastSeat.transform(north).distance(forward.getStepX(), forward.getStepY(), forward.getStepZ()), 1e-7);

        var nodeRotation = new Quaterniond(PartPose.orientation(node)).normalize();
        assertEquals(nodeRotation, ShipSeat.rotationInShip(node, null));
        assertEquals(nodeRotation, ShipSeat.rotationInShip(node, Direction.UP));
        assertEquals(nodeRotation, ShipSeat.rotationInShip(node, Direction.NORTH));
    }

    @Test
    public void pilotArbitratesOnlyTheAxesWithKeysDown() {
        var controls = new ShipFlightControls();
        var orientation = new Quaterniond();
        var still = new Vector3d();
        controls.setAxes(0.3, 0.4, 0.5);

        var pitchOverride = resolve(controls, PITCH_UP, orientation, still, still);
        assertTrue(pitchOverride.x() < 0);
        assertEquals(-0.4, pitchOverride.y() / pitchOverride.x(), 1e-9);
        assertEquals(-0.5, pitchOverride.z() / pitchOverride.x(), 1e-9);
        assertEquals(0.5, pitchOverride.length(), 1e-9);
        assertEquals(-1, controls.axes().x(), 0);
        assertEquals(0.4, controls.axes().y(), 0);
        assertEquals(0.5, controls.axes().z(), 0);
        assertEquals(0.15, resolve(controls, 0, orientation, still, still).x(), 1e-9);
        assertEquals(0, resolve(controls, PITCH_UP | PITCH_DOWN, orientation, still, still).x(), 0);
    }

    @Test
    public void pilotArbitratesTranslationOneAxisAtATime() {
        var controls = new ShipFlightControls();
        controls.setRcs(true);
        controls.setTranslation(0.35, -0.25, 0.5);

        var steered = controls.resolveTranslation(TRANSLATE_LEFT | TRANSLATE_FORWARD);
        assertEquals(-1, steered.x, 0);
        assertEquals(-0.25, steered.y, 0);
        assertEquals(-1, steered.z, 0);
        assertEquals(1, controls.resolveTranslation(TRANSLATE_UP).y, 0);
        assertEquals(0, controls.resolveTranslation(TRANSLATE_LEFT | TRANSLATE_RIGHT).x, 0);
        assertEquals(0.35, controls.resolveTranslation(0).x, 0);
    }

    @Test
    public void disablingRcsClearsTranslationUntilNewInputArrives() {
        var controls = new ShipFlightControls();
        controls.setRcs(true);
        controls.setTranslation(0.35, -0.25, 0.5);
        controls.setRcs(false);

        assertFalse(controls.rcsEnabled());
        assertEquals(0, controls.resolveTranslation(TRANSLATE_RIGHT).lengthSquared(), 0);
        controls.setTranslation(1, 1, 1);
        controls.setRcs(true);
        assertEquals(0, controls.resolveTranslation(0).lengthSquared(), 0);
    }

    @Test
    public void releaseAndConnectionLossClearRemoteTranslation() {
        var controls = new ShipFlightControls();
        var heading = new Quaterniond();
        var connected = new AtomicBoolean(true);
        controls.connect(connected::get);
        controls.setRcs(true);
        controls.setTranslation(0.35, 0, 0);

        assertFalse(controls.releaseRemote(() -> true, heading));
        assertEquals(0.35, controls.resolveTranslation(0).x, 0);
        assertTrue(controls.releaseRemote(controls.remote(), heading));
        assertEquals(0, controls.resolveTranslation(0).lengthSquared(), 0);
        assertEquals(1, controls.resolveTranslation(TRANSLATE_RIGHT).x, 0);

        controls.connect(connected::get);
        controls.setTranslation(-1, 1, 0);
        connected.set(false);
        assertTrue(controls.checkConnection(heading));
        assertEquals(0, controls.resolveTranslation(0).lengthSquared(), 0);
    }

    @Test
    public void throttleCountsConsecutiveAndMultipleShortTaps() {
        var controls = new ShipFlightControls();
        for (int i = 0; i < 10; i++) {
            tickPilot(controls, 0, 1, 0);
        }
        assertEquals(0.10, controls.resolveThrottle(0, 0, 0, 0, 0), 1e-9);
        tickPilot(controls, 0, 0, 3);
        assertEquals(0.07, controls.resolveThrottle(0, 0, 0, 0, 0), 1e-9);
        tickPilot(controls, 0, 0, 8);
        assertEquals(0, controls.resolveThrottle(0, 0, 0, 0, 0), 0);
    }

    @Test
    public void heldThrottleWaitsThenRampsAtTheConfiguredRate() {
        var controls = new ShipFlightControls();
        tickPilot(controls, THROTTLE_UP, 1, 0);
        for (int tick = 1; tick <= 5; tick++) {
            tickPilot(controls, THROTTLE_UP, 0, 0);
            assertEquals(0.01, controls.resolveThrottle(THROTTLE_UP, 0, 0, 0, 0), 1e-9);
        }
        for (int tick = 6; tick < 45; tick++) {
            tickPilot(controls, THROTTLE_UP, 0, 0);
            assertEquals(0.01 + (tick - 5) * 0.025, controls.resolveThrottle(THROTTLE_UP, 0, 0, 0, 0), 1e-9);
        }
        tickPilot(controls, THROTTLE_UP, 0, 0);
        assertEquals(1, controls.resolveThrottle(THROTTLE_UP, 0, 0, 0, 0), 0);
        tickPilot(controls, THROTTLE_DOWN, 0, 1);
        assertEquals(0.99, controls.resolveThrottle(THROTTLE_DOWN, 0, 0, 0, 0), 1e-9);
        tickPilot(controls, THROTTLE_DOWN, 0, 0);
        assertEquals(0.99, controls.resolveThrottle(THROTTLE_DOWN, 0, 0, 0, 0), 1e-9);
    }

    @Test
    public void holdCountsOnlyTheFractionOfATickAfterTheDelay() {
        var controls = new ShipFlightControls();
        controls.tickPilot(THROTTLE_UP, 1, 0, 0.05, 0.02, 0.12, 0.8);
        for (int i = 0; i < 3; i++) {
            controls.tickPilot(THROTTLE_UP, 0, 0, 0.05, 0.02, 0.12, 0.8);
        }
        assertEquals(0.044, controls.resolveThrottle(THROTTLE_UP, 0, 0, 0, 0), 1e-9);
        controls.tickPilot(THROTTLE_UP, 1, 0, 0.05, 0.02, 0.12, 0.8);
        controls.tickPilot(THROTTLE_UP, 0, 0, 0.05, 0.02, 0.12, 0.8);
        assertEquals(0.064, controls.resolveThrottle(THROTTLE_UP, 0, 0, 0, 0), 1e-9);
    }

    @Test
    public void pilotThrottleOverrideResumesAutomationAndCutoffCancelsIt() {
        var controls = new ShipFlightControls();
        controls.setThrottle(DIRECT, 0.6);
        assertEquals(0.6, controls.resolveThrottle(0, 0, 0, 0, 0), 0);
        tickPilot(controls, THROTTLE_DOWN, 0, 1);
        assertEquals(0.59, controls.resolveThrottle(THROTTLE_DOWN, 0, 0, 0, 0), 1e-9);
        tickPilot(controls, 0, 0, 0);
        assertEquals(0.6, controls.resolveThrottle(0, 0, 0, 0, 0), 0);
        tickPilot(controls, 0, 0, 1);
        assertEquals(0.59, controls.resolveThrottle(0, 0, 0, 0, 0), 1e-9);
        tickPilot(controls, 0, 0, 0);
        assertEquals(0.6, controls.resolveThrottle(0, 0, 0, 0, 0), 0);
        assertEquals(0, controls.resolveThrottle(CUTOFF, 0, 0, 0, 0), 0);
        assertEquals(MANUAL, controls.throttleMode());
        assertEquals(0, controls.resolveThrottle(0, 0, 0, 0, 0), 0);
    }

    @Test
    public void expiredPilotInputReleasesHeldKeysAndKeepsManualThrottle() {
        var controls = new ShipFlightControls();
        for (int i = 0; i < 8; i++) {
            tickPilot(controls, 0, 1, 0);
        }
        int latched = STAGE | TOGGLE_RCS | TOGGLE_LANDING_LEGS | ALIGN_MANEUVER | TOGGLE_ENGINES;
        int keys = releaseHeldKeys(latched | PITCH_UP | YAW_LEFT | ROLL_RIGHT | TRANSLATE_FORWARD
                | THROTTLE_UP | THROTTLE_DOWN | CUTOFF | THROTTLE_UP_PRESS | THROTTLE_DOWN_PRESS);
        assertEquals(latched, keys);
        tickPilot(controls, keys, 0, 0);
        assertEquals(0.08, controls.resolveThrottle(keys, 0, 0, 0, 0), 1e-9);
        assertEquals(MANUAL, controls.throttleMode());

        tickPilot(controls, THROTTLE_DOWN, 0, 1);
        assertEquals(0.07, controls.resolveThrottle(THROTTLE_DOWN, 0, 0, 0, 0), 1e-9);
    }

    @Test
    public void clearingPilotAfterDismountCutsManualThrottle() {
        var controls = new ShipFlightControls();
        tickPilot(controls, 0, 1, 0);
        assertEquals(0.01, controls.resolveThrottle(0, 0, 0, 0, 0), 1e-9);

        controls.clearPilot();
        assertEquals(0, controls.throttle(), 0);
        assertEquals(0, controls.resolveThrottle(0, 0, 0, 0, 0), 0);
        assertEquals(MANUAL, controls.throttleMode());
    }

    @Test
    public void enginesOffKeepsAutoThrottleAndRcsIndependent() {
        var controls = new ShipFlightControls();
        assertTrue(controls.enginesOn());
        assertEquals(0, controls.throttle(), 0);
        controls.setEngines(false);
        controls.setRcs(true);
        controls.setThrottle(THRUST_TO_WEIGHT, 1.5);
        assertEquals(0.75, controls.resolveThrottle(0, 0, 0, 0, 2), 1e-9);
        assertFalse(controls.requestsThrust(0));
        assertEquals(1, controls.resolveTranslation(TRANSLATE_RIGHT).x, 0);
        controls.setEngines(true);
        assertTrue(controls.requestsThrust(0));

        controls.setEngines(false);
        tickPilot(controls, CUTOFF, 0, 0);
        assertEquals(MANUAL, controls.throttleMode());
        assertEquals(0, controls.throttle(), 0);
        assertFalse(controls.enginesOn());
        assertTrue(controls.rcsEnabled());
    }

    private static void tickPilot(ShipFlightControls controls, int keys, int upPresses, int downPresses) {
        controls.tickPilot(keys, upPresses, downPresses, 0.05, 0.01, 0.25, 0.5);
    }

    @Test
    public void releasingAnObservationLeaseKeepsRecoveryThrust() {
        var controls = new ShipFlightControls();
        controls.setThrottle(DIRECT, 0.65);
        controls.connect(() -> true);
        assertFalse(controls.releaseRemote(() -> true, null));
        assertTrue(controls.releaseRemote(controls.remote(), null));
        assertEquals(0.65, controls.resolveThrottle(0, 0, 0, 0, 0), 0);

        controls.connect(() -> false);
        assertTrue(controls.checkConnection(null));
        assertEquals(0.65, controls.resolveThrottle(0, 0, 0, 0, 0), 0);
        assertFalse(controls.checkConnection(null));
    }

    @Test
    public void remoteLossCutsThrustAndCapturesCurrentHeading() {
        var controls = new ShipFlightControls();
        var connected = new AtomicBoolean(true);
        var heading = ShipFlightControls.heading(15, 5, -8);
        var still = new Vector3d();
        controls.connect(connected::get);
        controls.setAxes(1, 0, 0);
        controls.setThrottle(DIRECT, 0.8);
        assertFalse(controls.checkConnection(heading));

        connected.set(false);
        assertTrue(controls.checkConnection(heading));
        assertEquals(0, controls.resolveThrottle(0, 0, 0, 0, 0), 0);
        assertEquals(HOLD, controls.attitudeMode());
        assertEquals(0, resolve(controls, 0, heading, still, still).lengthSquared(), 1e-12);
        var disturbed = new Quaterniond(heading).rotateX(0.1);
        assertTrue(resolve(controls, 0, disturbed, still, still).x() < 0);
    }

    @Test
    public void handoffKeepsPilotThrottleAndRotatesHeldHeading() {
        var source = new ShipFlightControls();
        var heading = ShipFlightControls.heading(15, 5, -8);
        source.setAttitudeMode(HOLD, heading);
        tickPilot(source, THROTTLE_UP, 1, 0);
        source.resolveThrottle(THROTTLE_UP, 0, 0, 0, 0);
        source.setEngines(false);
        var rotation = new Quaterniond().rotationY(1.2);
        var targetHeading = new Quaterniond(rotation).mul(heading);
        var target = new ShipFlightControls();
        target.inheritForHandoff(source, rotation, targetHeading);

        assertEquals(HOLD, target.attitudeMode());
        assertEquals(0.01, target.throttle(), 1e-9);
        assertFalse(target.enginesOn());
        assertFalse(target.requestsThrust(0));
        tickPilot(target, 0, 0, 0);
        assertEquals(0.01, target.resolveThrottle(0, 0, 0, 0, 0), 1e-9);
        var still = new Vector3d();
        assertEquals(0, resolve(target, 0, targetHeading, still, still).lengthSquared(), 1e-12);
        var disturbed = new Quaterniond(targetHeading).rotateX(0.1);
        assertTrue(resolve(target, 0, disturbed, still, still).x() < 0);
    }

    @Test
    public void holdingKeepsTheShipHeadingWhenAnotherSeatTakesOver() {
        var controls = new ShipFlightControls();
        var ship = ShipFlightControls.heading(15, 35, -12);
        controls.setAttitudeMode(HOLD, ship);

        var seat = ShipSeat.rotationInShip(OctahedralGroup.IDENTITY, Direction.EAST);
        var authority = new AttitudeRateController.Authority(AUTHORITY.inertia(), seat, AUTHORITY.wheelTorque(),
                AUTHORITY.jets());
        var atTarget = controls.resolveAttitudeAcceleration(0, ship, SURFACE_UP, STILL, STILL, 0.05, LIMITS, authority);
        assertEquals(0, atTarget.length(), 1e-9);
        var disturbed = new Quaterniond(ship).rotateX(0.1);
        var correction = controls.resolveAttitudeAcceleration(0, disturbed, SURFACE_UP, STILL, STILL, 0.05, LIMITS, authority);
        assertTrue(correction.x() < 0);
        assertEquals(0, correction.z(), 1e-9);
    }

    @Test
    public void endingRecoveryInOrbitCannotReigniteOnReentryOrCutTheSourceEarly() {
        var source = new ShipFlightControls();
        source.useComputerAttitude();
        source.setRcs(true);
        source.setThrottle(DIRECT, 0.25);
        var orientation = new Quaterniond().rotationX(0.7);
        assertEquals(0.25, source.resolveThrottle(0, 0, 0, 0, 0), 0);

        var snapshot = new ShipFlightControls();
        snapshot.inheritForHandoff(source, new Quaterniond(), orientation);
        snapshot.endRecovery(orientation);
        assertEquals(0.25, source.throttle(), 0);
        assertTrue(source.rcsEnabled());
        assertFalse(snapshot.rcsEnabled());
        assertEquals(0, snapshot.throttle(), 0);

        var restored = new ShipFlightControls();
        restored.inheritForHandoff(snapshot, new Quaterniond(), orientation);
        assertEquals(MANUAL, restored.throttleMode());
        assertEquals(0, restored.resolveThrottle(0, 0, 0, 0, 0), 0);
        assertTrue(restored.dampsUnattended(false, 500));
    }

    @Test
    public void handoffKeepsTheRemoteControllerAndItsSetpoints() {
        var source = new ShipFlightControls();
        var connected = new AtomicBoolean(true);
        source.connect(connected::get);
        source.setThrottle(DIRECT, 0.8);
        source.setAttitudeMode(PROGRADE, new Quaterniond());
        var rotation = new Quaterniond().rotationY(1.2);
        var arrivalAttitude = new Quaterniond().rotationX(0.7);
        var onRails = new ShipFlightControls();
        onRails.inheritForHandoff(source, rotation, arrivalAttitude);

        assertSame(source.remote(), onRails.remote());
        assertEquals(PROGRADE, onRails.attitudeMode());
        assertEquals(DIRECT, onRails.throttleMode());
        assertEquals(0.8, onRails.resolveThrottle(0, 0, 0, 0, 0), 0);

        connected.set(false);
        var target = new ShipFlightControls();
        target.inheritForHandoff(onRails, new Quaterniond(), arrivalAttitude);
        assertNull(target.remote());
        assertEquals(MANUAL, target.throttleMode());
        assertEquals(0, target.resolveThrottle(0, 0, 0, 0, 0), 0);
        assertEquals(HOLD, target.attitudeMode());
        var still = new Vector3d();
        assertEquals(0, resolve(target, 0, arrivalAttitude, still, still).lengthSquared(), 1e-12);
    }

    @Test
    public void throttleCompensatesForGravityAndDragAndSaturatesAtAvailableThrust() {
        var controls = new ShipFlightControls();
        controls.setThrottle(VERTICAL_SPEED, 20);
        assertEquals(0.6, controls.resolveThrottle(0, 20, 12, 20, 2), 1e-9);
        assertEquals(1, controls.resolveThrottle(0, 0, 12, 20, 2), 0);
        assertEquals(0, controls.resolveThrottle(0, 40, 12, 20, 2), 0);
        assertEquals(0, controls.resolveThrottle(0, 0, 12, -5, 2), 0);

        controls.setThrottle(THRUST_TO_WEIGHT, 1.5);
        assertEquals(0.75, controls.resolveThrottle(0, 0, 0, 0, 2), 1e-9);
        assertEquals(0, controls.resolveThrottle(0, 0, 0, 0, 0), 0);
    }

    @Test
    public void velocityTargetsPointTheNoseInOppositeDirections() {
        var controls = new ShipFlightControls();
        var orientation = new Quaterniond();
        var velocity = new Vector3d(1, 0, 0);
        var still = new Vector3d();
        controls.setAttitudeMode(PROGRADE, orientation);
        assertTrue(resolve(controls, 0, orientation, velocity, still).z() < 0);
        assertTrue(resolve(controls, 0, orientation, still, still).z() < 0);
        assertTrue(resolve(controls, ROLL_RIGHT, orientation, velocity, still).z() > 0);
        assertTrue(resolve(controls, 0, orientation, velocity, still).z() < 0);
        controls.setAttitudeMode(RETROGRADE, orientation);
        assertTrue(resolve(controls, 0, orientation, velocity, still).z() > 0);
        assertTrue(resolve(controls, ROLL_LEFT, orientation, velocity, still).z() < 0);
        assertTrue(resolve(controls, 0, orientation, velocity, still).z() > 0);
    }

    @Test
    public void normalAndRadialTargetsTrackSeatUpAndKeepHeadingIfDirectionDisappears() {
        var seat = new Quaterniond().rotationZ(-Math.PI / 2);
        var authority = new AttitudeRateController.Authority(AUTHORITY.inertia(), seat, AUTHORITY.wheelTorque(),
                AUTHORITY.jets());
        var controls = new ShipFlightControls();
        var modes = List.of(NORMAL, ANTI_NORMAL, RADIAL_OUT, RADIAL_IN);
        var targets = List.of(new Vector3d(0, 0, -1), new Vector3d(0, 0, 1), new Vector3d(0, 1, 0), new Vector3d(0, -1, 0));
        var east = new Vector3d(8, 0, 0);
        var vertical = new Vector3d(0, 50, 0);
        for (int i = 0; i < modes.size(); i++) {
            var mode = modes.get(i);
            controls.setAttitudeMode(mode, new Quaterniond());
            var aligned = new Quaterniond().rotationTo(seat.transformPositiveY(new Vector3d()), targets.get(i)).rotateX(0.4);
            var settled = controls.resolveAttitudeAcceleration(0, aligned, SURFACE_UP, east, STILL, 0.05, LIMITS, authority);
            assertEquals(mode.id(), 0, settled.length(), 1e-9);
            var tilted = new Quaterniond(aligned).rotateZ(0.1);
            var acceleration = controls.resolveAttitudeAcceleration(0, tilted, SURFACE_UP, vertical, STILL, 0.05, LIMITS, authority);
            assertTrue(mode.id(), acceleration.length() > 0.01);

            var handoff = new ShipFlightControls();
            var rotation = new Quaterniond().rotateZ(0.8);
            handoff.inheritForHandoff(controls, rotation, new Quaterniond(rotation).mul(tilted));
            assertEquals(mode, handoff.attitudeMode());
            var held = handoff.resolveAttitudeAcceleration(0, new Quaterniond(rotation).mul(aligned),
                    rotation.transform(SURFACE_UP, new Vector3d()), rotation.transform(vertical, new Vector3d()), STILL,
                    0.05, LIMITS, authority);
            assertEquals(mode.id(), 0, held.length(), 1e-9);
        }
    }

    @Test
    public void maneuverShortcutRequiresDirectionAndTogglesBackToHold() {
        var controls = new ShipFlightControls();
        var orientation = new Quaterniond();
        controls.setAttitudeMode(PROGRADE, orientation);
        assertNull(controls.toggledManeuverMode());
        assertEquals(PROGRADE, controls.attitudeMode());

        controls.setManeuverDirection(new Vector3d(1, 0, 0));
        assertEquals(MANEUVER, controls.toggledManeuverMode());
        controls.setAttitudeMode(controls.toggledManeuverMode(), orientation);
        assertEquals(HOLD, controls.toggledManeuverMode());
    }

    @Test
    public void manualReleaseCoastsAndKillRotationBrakes() {
        var controls = new ShipFlightControls();
        var orientation = new Quaterniond();
        var spin = new Vector3d(0.2, 0, 0);
        assertEquals(0.5, resolve(controls, PITCH_DOWN, orientation, STILL, spin).x(), 1e-9);
        assertEquals(0, resolve(controls, 0, orientation, STILL, spin).length(), 0);

        controls.setAttitudeMode(KILL_ROTATION, orientation);
        assertTrue(resolve(controls, PITCH_DOWN, orientation, STILL, spin).x() > 0);
        assertTrue(resolve(controls, 0, orientation, STILL, spin).x() < 0);
        assertEquals(0, resolve(controls, 0, orientation, STILL, STILL).length(), 0);
    }

    @Test
    public void holdKeepsBrakingWhileSlowingAndRecordsTheStoppedOrientation() {
        var controls = new ShipFlightControls();
        var original = new Quaterniond();
        controls.setAttitudeMode(HOLD, original);
        resolve(controls, PITCH_DOWN, original, STILL, STILL);
        for (int i = 0; i < 10; i++) {
            var orientation = new Quaterniond().rotateX(0.5 + i * 0.01);
            var rate = new Vector3d(0.2 - i * 0.02, 0, 0);
            assertEquals(-Math.min(0.5, rate.x / 0.05), resolve(controls, 0, orientation, STILL, rate).x(), 1e-9);
        }
        var stopped = new Quaterniond().rotateX(0.7);
        assertEquals(0, resolve(controls, 0, stopped, STILL, STILL).length(), 1e-9);
        assertTrue(resolve(controls, 0, original, STILL, STILL).x() > 0);
    }

    @Test
    public void holdRecordsWhenBrakingSettlesAtANonzeroRateAcrossAHandoff() {
        var source = new ShipFlightControls();
        var original = new Quaterniond();
        var atRelease = new Quaterniond().rotateX(0.7);
        var residual = new Vector3d(0.004, 0, 0);
        source.setAttitudeMode(HOLD, original);
        resolve(source, PITCH_DOWN, original, STILL, STILL);
        for (int i = 0; i < 4; i++) {
            assertEquals(-0.08, resolve(source, 0, atRelease, STILL, residual).x(), 1e-9);
        }

        var target = new ShipFlightControls();
        var frameChange = new Quaterniond().rotationY(0.7);
        var arrival = new Quaterniond(frameChange).mul(atRelease);
        var arrivalRate = frameChange.transform(new Vector3d(residual));
        target.inheritForHandoff(source, frameChange, arrival);
        resolve(target, 0, arrival, STILL, arrivalRate);
        var captured = new Quaterniond(arrival).rotateX(0.002);
        assertEquals(-0.08, resolve(target, 0, captured, STILL, arrivalRate).x(), 1e-9);
        assertEquals(0.12, resolve(target, 0, arrival, STILL, STILL).x(), 1e-9);
    }

    @Test
    public void maneuverTracksTheSeatUpAfterPilotRateInputAndClearsOnHandoff() {
        var source = new ShipFlightControls();
        var ship = new Quaterniond();
        var seat = new Quaterniond().rotateZ(-Math.PI / 2);
        var authority = new AttitudeRateController.Authority(AUTHORITY.inertia(), seat, AUTHORITY.wheelTorque(),
                AUTHORITY.jets());
        source.setAttitudeMode(RADIAL_IN, ship);
        assertNull(source.toggledManeuverMode());

        source.setManeuverDirection(new Vector3d(1, 0, 0));
        assertEquals(MANEUVER, source.toggledManeuverMode());
        source.setAttitudeMode(MANEUVER, ship);
        assertEquals(0, source.resolveAttitudeAcceleration(0, ship, SURFACE_UP, STILL, STILL, 0.05, LIMITS, authority).length(), 1e-9);
        var targetRate = AttitudeRateController.pilotRate(new Vector3d(0, 0, 1), LIMITS, authority);
        var spin = seat.transform(targetRate);
        assertEquals(0, source.resolveAttitudeAcceleration(ROLL_RIGHT, ship, SURFACE_UP, STILL, spin, 0.05, LIMITS, authority)
                .lengthSquared(), 1e-12);
        var turned = new Quaterniond().rotateZ(0.2);
        assertTrue(source.resolveAttitudeAcceleration(0, turned, SURFACE_UP, STILL, STILL, 0.05, LIMITS, authority).z() < 0);
        assertEquals(HOLD, source.toggledManeuverMode());

        var restored = new ShipFlightControls();
        var arrival = new Quaterniond().rotateY(0.4);
        restored.inheritForHandoff(source, new Quaterniond().rotateX(0.4), arrival);
        assertEquals(HOLD, restored.attitudeMode());
        assertEquals(0, resolve(restored, 0, arrival, STILL, STILL).lengthSquared(), 1e-12);
        restored.setAttitudeMode(RADIAL_IN, arrival);
        assertNull(restored.toggledManeuverMode());
    }

    @Test
    public void maneuverThrottleKeepsPilotSettingUntilCutoffAndClearsOnHandoff() {
        var source = new ShipFlightControls();
        source.engageManeuverThrottle(0.5);
        source.applyManeuverThrottle(new ManeuverThrottle.Decision(ManeuverThrottle.Phase.TAPERING, 0.1, false, false, false));
        tickPilot(source, 0, 0, 1);
        tickPilot(source, 0, 0, 0);
        assertEquals(0.49, source.pilotThrottle(), 1e-9);
        assertEquals(0.1, source.resolveThrottle(0, 0, 0, 0, 0), 1e-9);

        var target = new ShipFlightControls();
        target.inheritForHandoff(source, new Quaterniond(), new Quaterniond());
        assertEquals(MANUAL, target.throttleMode());
        assertEquals(0, target.throttle(), 0);
        assertEquals(0, target.pilotThrottle(), 0);

        source.applyManeuverThrottle(ManeuverThrottle.Decision.stop(ManeuverThrottle.Phase.COMPLETE));
        assertEquals(ShipFlightControl.ThrottleMode.MANEUVER, source.throttleMode());
        assertEquals(0, source.pilotThrottle(), 0);
        assertEquals(0, source.throttle(), 0);
    }

    private static Vector3d resolve(ShipFlightControls controls, int keys, Quaterniondc orientation, Vector3dc velocity,
            Vector3dc angularVelocity) {
        return controls.resolveAttitudeAcceleration(keys, orientation, SURFACE_UP, velocity, angularVelocity, 0.05, LIMITS,
                AUTHORITY);
    }
}
