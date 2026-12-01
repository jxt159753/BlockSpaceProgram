package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.AttitudeRateController.Authority;
import io.github.jxt159753.blockspaceprogram.assembly.AttitudeRateController.InputMode;
import io.github.jxt159753.blockspaceprogram.assembly.AttitudeRateController.JetTorque;
import io.github.jxt159753.blockspaceprogram.assembly.AttitudeRateController.Settings;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import java.util.List;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class AttitudeRateControllerTest {
    private static final double EPSILON = 1e-8;

    @Test
    public void projectsTheFullInertiaTensorIntoThePilotFrame() {
        var inertia = new Matrix3d().scaling(8_000, 4_000, 20_000);
        inertia.m02(2_000).m20(2_000);
        var authority = new Authority(inertia, new Quaterniond().rotationZ(Math.PI / 2), 4_000, JetTorque.NONE);
        assertEquals(1, authority.axis(0, 1), EPSILON);
        assertEquals(4_000 / Math.hypot(8_000, 2_000), authority.axis(1, 1), EPSILON);
        assertEquals(0.25, authority.direct(new Vector3d(0.25, 0, 0)).x, EPSILON);
    }

    @Test
    public void combinedInputFitsTheSameBrakingAngleAsSingleAxisInput() {
        var authority = new Authority(new Matrix3d().scaling(15_000, 4_000, 20_000), new Quaterniond(), 4_000,
                JetTorque.NONE);
        var settings = new Settings(InputMode.RATE, Math.toRadians(5), 2, false);
        var rate = AttitudeRateController.pilotRate(new Vector3d(1, 1, 0), settings, authority);
        double braking = authority.along(new Vector3d(rate).negate());
        assertTrue(rate.x > 0 && rate.y > 0);
        assertEquals(settings.stopAngle(), rate.lengthSquared() / (2 * braking), EPSILON);
        var acceleration = authority.limit(new Vector3d(rate).mul(20));
        assertEquals(4_000, authority.inertia().transform(acceleration).length(), EPSILON);
    }

    @Test
    public void attitudeErrorChoosesTheShortestRotation() {
        var target = ShipFlightControls.heading(350, 0, 0);
        var error = AttitudeRateController.rotationError(new Quaterniond(), target);
        assertEquals(Math.toRadians(-10), error.x, EPSILON);
    }

    @Test
    public void torqueRayRequiresBalancedJetsAndWorksWithEitherSign() {
        var a = new RcsAllocator.Jet(new Vector3d(0, 2, 0), new Vector3d(0, 0, 1), 350, 1);
        var b = new RcsAllocator.Jet(new Vector3d(0, -2, 0), new Vector3d(0, 0, -1), 350, 1);
        var pitch = new Vector3d(1, 0, 0);
        assertEquals(0, RcsAllocator.pureTorque(List.of(a), pitch), EPSILON);
        assertEquals(1_400, RcsAllocator.pureTorque(List.of(a, b), pitch), 0.01);
        assertEquals(0, RcsAllocator.pureTorque(List.of(a, b), pitch.negate()), EPSILON);
    }

    @Test
    public void holdCapturesAfterBrakingAndDirectInputStillCommandsAcceleration() {
        var controls = new ShipFlightControls();
        var identity = new Quaterniond();
        var atRelease = ShipFlightControls.heading(45, 0, 0);
        var stopped = ShipFlightControls.heading(51, 0, 0);
        var zero = new Vector3d();
        var authority = new Authority(new Matrix3d().scaling(8_000), identity, 4_000, JetTorque.NONE);
        var settings = new Settings(InputMode.RATE, Math.toRadians(10), 1, false);
        controls.setAttitudeMode(AttitudeMode.HOLD, identity);
        assertEquals(0.5, controls.resolveTrialAcceleration(ShipFlightInput.PITCH_DOWN, identity, zero, zero,
                0.025, settings, authority).x, EPSILON);
        assertEquals(-0.5, controls.resolveTrialAcceleration(0, atRelease, zero, new Vector3d(0.4, 0, 0),
                0.025, settings, authority).x, EPSILON);
        assertEquals(0, controls.resolveTrialAcceleration(0, stopped, zero, zero, 0.025, settings, authority).length(),
                EPSILON);
        assertTrue(controls.resolveTrialAcceleration(0, atRelease, zero, zero, 0.025, settings, authority).x > 0);
        controls.setAxes(0.25, 0, 0);
        assertEquals(0.125, controls.resolveTrialAcceleration(0, stopped, zero, new Vector3d(0.4, 0, 0),
                0.025, settings, authority).x, EPSILON);
    }
}
