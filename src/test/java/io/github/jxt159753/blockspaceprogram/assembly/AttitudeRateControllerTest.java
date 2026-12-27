package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.AttitudeRateController.Authority;
import io.github.jxt159753.blockspaceprogram.assembly.AttitudeRateController.JetTorque;
import io.github.jxt159753.blockspaceprogram.assembly.AttitudeRateController.Limits;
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
        var inertia = new Matrix3d().scaling(8_000, 4_000, 20_000).m02(2_000).m20(2_000);
        var authority = new Authority(inertia, new Quaterniond().rotationZ(Math.PI / 2), 4_000, JetTorque.NONE);
        assertEquals(1, authority.axis(0, 1), EPSILON);
        assertEquals(4_000 / Math.hypot(8_000, 2_000), authority.axis(1, 1), EPSILON);
        assertEquals(0.25, authority.direct(new Vector3d(0.25, 0, 0)).x, EPSILON);
        assertEquals(1.5, new Authority(inertia, new Quaterniond(), 1e6, JetTorque.NONE).axis(2, 1), EPSILON);
    }

    @Test
    public void gimbalAuthoritySurvivesSmallErrorsOnTheUnsteerableAxis() {
        var mount = RcsAllocator.Actuator.gimbal(0, new Vector3d(0, -8, 0), new Vector3d(0, 1, 0), 30_000);
        var torque = mount.torque(new Vector3d());
        var authority = new Authority(new Matrix3d().scaling(400_000), new Quaterniond(), 500, JetTorque.NONE, 1,
                List.of(torque));
        assertEquals(0.60125, authority.axis(0, 1), EPSILON);
        assertEquals(0.60125, authority.along(new Vector3d(1, 1e-5, 0)), EPSILON);
        assertEquals(0.00125, authority.axis(1, 1), EPSILON);
        assertEquals(0.60125, authority.direct(new Vector3d(1, 0, 0)).x(), EPSILON);
        var light = new Authority(new Matrix3d().scaling(100), new Quaterniond(), 0, JetTorque.NONE, 1, List.of(torque));
        assertEquals(1.5, light.axis(2, -1), EPSILON);
        assertEquals(0, light.axis(1, -1), EPSILON);
    }

    @Test
    public void pilotAndHeadingRatesUseTheBrakingDirection() {
        var authority = new Authority(new Matrix3d().scaling(10_000), new Quaterniond(), 1_000,
                new JetTorque(new Vector3d(0), new Vector3d(1_000, 0, 0)));
        var positive = new Vector3d(1, 0, 0);
        var negative = new Vector3d(-1, 0, 0);
        var limits = new Limits(0.2, 1);
        assertEquals(Math.sqrt(2 * 0.2 * 0.2), AttitudeRateController.pilotRate(positive, limits, authority).x, EPSILON);
        assertEquals(-Math.sqrt(2 * 0.1 * 0.2), AttitudeRateController.pilotRate(negative, limits, authority).x, EPSILON);
        assertEquals(-0.1, AttitudeRateController.pilotRate(negative, new Limits(0.2, 0.1), authority).x, EPSILON);
        assertEquals(0.8 * Math.sqrt(2 * 0.2), AttitudeRateController.headingRate(positive, authority).x, EPSILON);
        assertEquals(0.003, AttitudeRateController.headingRate(new Vector3d(0.001, 0, 0), authority).x, EPSILON);
    }

    @Test
    public void combinedInputFitsTheSameBrakingAngleAsSingleAxisInput() {
        var authority = new Authority(new Matrix3d().scaling(15_000, 4_000, 20_000), new Quaterniond(), 4_000,
                JetTorque.NONE);
        var limits = new Limits(Math.toRadians(5), 2);
        var input = new Vector3d(1, 1, 0);
        var rate = AttitudeRateController.pilotRate(input, limits, authority);
        double braking = authority.along(new Vector3d(rate).negate());
        assertTrue(rate.x > 0 && rate.y > 0);
        assertEquals(limits.stopAngle(), rate.lengthSquared() / (2 * braking), EPSILON);
        assertEquals(4_000, authority.inertia().transform(authority.direct(input)).length(), EPSILON);
    }

    @Test
    public void wheelDrawUsesTheLargestPilotAxisAndLimitsOverratedTorque() {
        var inertia = new Matrix3d().scaling(800);
        var rotation = new Quaterniond().rotateZ(Math.PI / 2);
        var authority = new Authority(inertia, rotation, 4_000, JetTorque.NONE);
        var usage = new AttitudeRateController.WheelUsage(200, inertia.invert(new Matrix3d()), authority);
        assertEquals(100, usage.demand(rotation.transform(new Vector3d(600, -600, 0))), EPSILON);
        assertEquals(0, usage.demand(new Vector3d()), EPSILON);
        var limited = usage.limitDraw(rotation.transform(new Vector3d(2_400, 1_200, 0)), 100);
        assertEquals(100, usage.demand(limited), EPSILON);
        assertEquals(0, limited.distance(rotation.transform(new Vector3d(600, 300, 0))), EPSILON);
    }

    @Test
    public void attitudeErrorChoosesTheShortestRotation() {
        var target = new Quaterniond().rotateX(Math.toRadians(350));
        var error = AttitudeRateController.rotationError(new Quaterniond(), target);
        assertEquals(Math.toRadians(-10), error.x, EPSILON);
    }

    @Test
    public void jetAuthorityUsesTheConvexHullOfTheAvailablePureTorques() {
        var jets = new JetTorque(new Vector3d(200, 400, 0), new Vector3d(100, 0, 0));
        double diagonal = jets.along(new Vector3d(1, 1, 0).normalize());
        assertEquals(Math.sqrt(2) / (1.0 / 200 + 1.0 / 400), diagonal, EPSILON);
        assertEquals(100, jets.along(new Vector3d(-1, 0, 0)), EPSILON);
        assertEquals(0, jets.along(new Vector3d(1, -1, 0).normalize()), EPSILON);
    }

    @Test
    public void torqueRayRequiresBalancedJetsAndWorksWithEitherSign() {
        var a = new RcsAllocator.Jet(new Vector3d(0, 2, 0), new Vector3d(0, 0, 1), 350, 1);
        var b = new RcsAllocator.Jet(new Vector3d(0, -2, 0), new Vector3d(0, 0, -1), 350, 1);
        var pitch = new Vector3d(1, 0, 0);
        assertEquals(0, RcsAllocator.pureTorque(List.of(a), pitch), EPSILON);
        assertEquals(1_400, RcsAllocator.pureTorque(List.of(a, b), pitch), 0.01);
        assertEquals(0, RcsAllocator.pureTorque(List.of(a, b), pitch.negate()), EPSILON);
        var authority = AttitudeRcsAuthority.solve(List.of(a, b));
        assertEquals(1_400, authority.positive().x(), 0.01);
        assertEquals(0, authority.positive().y(), EPSILON);
        assertEquals(0, authority.positive().z(), EPSILON);
        assertEquals(0, authority.negative().length(), EPSILON);
    }
}
