package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.BoosterRecovery.Observation;
import io.github.jxt159753.blockspaceprogram.assembly.BoosterRecovery.Tuning;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.assembly.BoosterRecovery.Phase.*;
import static org.junit.Assert.*;

public class BoosterRecoveryTest {
    private final BoosterRecovery program = new BoosterRecovery(Tuning.DEFAULT, 1_000);
    private double time = 3, height = 2_000, vy = 120, vx, error, pressure, fuel = 1_000;
    private boolean contact, stopped, missingPrediction;
    private Vector3dc axis = new Vector3d(0, 1, 0);

    private Observation sample() {
        return new Observation(time, height, error + vx * 10, 0, vx, vy, 0, error, 0, 10,
                axis, 10, pressure, 40, fuel, contact, stopped, missingPrediction);
    }

    @Test
    public void boostBackWaitsForClearanceAndAlignmentThenCutsAtTheReserveFloor() {
        time = 1.99;
        error = -500;
        var coast = program.step(sample());
        assertEquals(SEPARATE, coast.phase());
        assertEquals(0, coast.throttle(), 0);
        time = 2;
        var turn = program.step(sample());
        assertEquals(RETURN, turn.phase());
        assertEquals(0, turn.throttle(), 0);
        assertEquals(-Math.sin(Math.toRadians(80)), turn.direction().x(), 1e-10);
        axis = turn.direction();
        assertEquals(1, program.step(sample()).throttle(), 0);
        fuel = 700;
        var cutoff = program.step(sample());
        assertEquals(COAST, cutoff.phase());
        assertEquals(0, cutoff.throttle(), 0);
    }

    @Test
    public void nearTargetSkipsBoostAndTrimsOnceWithHysteresis() {
        error = 50;
        assertEquals(COAST, program.step(sample()).phase());
        vy = -30;
        error = -31;
        assertEquals(RETURN, program.step(sample()).phase());
        error = -16;
        assertEquals(RETURN, program.step(sample()).phase());
        error = -15;
        assertEquals(COAST, program.step(sample()).phase());
        error = 20;
        assertEquals(0, program.step(sample()).direction().x(), 0);
        error = 31;
        var trim = program.step(sample());
        assertEquals(COAST, trim.phase());
        assertEquals(Math.cos(Math.toRadians(5)), trim.direction().y(), 1e-9);
        error = 20;
        assertTrue(program.step(sample()).direction().x() > 0);
        error = 15;
        assertEquals(0, program.step(sample()).direction().x(), 0);
    }

    @Test
    public void coastAnticipatesDescentWithoutChasingTinyDriftAcrossApogee() {
        vx = 1;
        vy = 0.1;
        var before = program.step(sample());
        vy = -0.1;
        var after = program.step(sample());
        assertEquals(COAST, after.phase());
        assertTrue(before.direction().y() > Math.cos(Math.toRadians(3)));
        assertTrue(before.direction().x() < 0);
        assertEquals(0, before.direction().distance(after.direction()), 1e-9);
        vy = -50;
        assertEquals(0, program.step(sample()).direction().distance(new Vector3d(-1, 50, 0).normalize()), 1e-9);
    }

    @Test
    public void correctsThrustDirectionWithoutRequestingARollAboutTheEngineAxis() {
        var local = new Vector3d(1, 0, 0);
        var current = new Quaterniond().rotationZ(0.6).rotateX(1.4);
        axis = current.transform(local, new Vector3d());
        var order = program.step(sample());
        var desired = order.orientation(current, axis);
        assertEquals(0, desired.transform(local, new Vector3d()).distance(order.direction()), 1e-9);
        assertEquals(0, AttitudeRateController.rotationError(current, desired).dot(local), 1e-9);
    }

    @Test
    public void entryNeverAddsSpeedWhileTheStageIsTurning() {
        vy = -80;
        pressure = 21_000;
        axis = new Vector3d(0, -1, 0);
        var coast = program.step(sample());
        assertEquals(COAST, coast.phase());
        assertEquals(0, coast.throttle(), 0);
        axis = coast.direction();
        assertEquals(1, program.step(sample()).throttle(), 0);
        axis = new Vector3d(0, -1, 0);
        assertEquals(0, program.step(sample()).throttle(), 0);
    }

    @Test
    public void entryBurnRequiresDescentAndDoesNotRestartAfterCutoff() {
        pressure = 21_000;
        assertEquals(COAST, program.step(sample()).phase());
        vy = -80;
        var entry = program.step(sample());
        assertEquals(ENTRY, entry.phase());
        assertEquals(1, entry.throttle(), 0);
        pressure = 10_000;
        assertEquals(COAST, program.step(sample()).phase());
        pressure = 21_000;
        assertEquals(0, program.step(sample()).throttle(), 0);
    }

    @Test
    public void entryLeavesFuelForLandingAndDeploysTheLegsBeforeABurn() {
        vy = -20;
        pressure = 25_000;
        assertEquals(ENTRY, program.step(sample()).phase());
        fuel = 350;
        assertEquals(COAST, program.step(sample()).phase());
        height = 100;
        var deploy = program.step(sample());
        assertTrue(deploy.legs());
        assertEquals(0, deploy.throttle(), 0);
    }

    @Test
    public void approachCapsTiltBrakesSidewaysAndLevelsBeforeContact() {
        vy = -100;
        height = 510;
        error = 40;
        assertEquals(COAST, program.step(sample()).phase());
        height = 505;
        var braking = program.step(sample());
        assertEquals(LAND, braking.phase());
        assertTrue(braking.throttle() > 0 && braking.throttle() <= 1);
        assertTrue(braking.direction().x() > 0);
        assertTrue(braking.direction().y() >= Math.cos(Math.toRadians(15)));
        height = 14;
        vy = -12;
        vx = 8;
        var brake = program.step(sample());
        assertTrue(brake.legs());
        assertTrue(brake.direction().x() < 0);
        height = 6;
        assertEquals(1, program.step(sample()).direction().y(), 0);
        height = 0;
        assertEquals(LAND, program.step(sample()).phase());
    }

    @Test
    public void anticipatesSidewaysThrustAndStopsChasingTheTargetBeforeLeveling() {
        height = 130;
        vy = -41;
        axis = new Vector3d(0, 1, 0.2).normalize();
        var turn = program.step(sample());
        assertEquals(LAND, turn.phase());
        assertTrue(turn.direction().z() < 0);
        // Less time left than the turn plus the upright portion of the descent.
        height = 18;
        vy = -15;
        error = 100;
        axis = new Vector3d(0, 1, 0);
        assertEquals(1, program.step(sample()).direction().y(), 1e-9);
        vx = 3;
        assertTrue(program.step(sample()).direction().x() < 0);
    }

    @Test
    public void lowThrustStageReservesVerticalBrakingBeforeTilting() {
        var order = program.step(new Observation(3, 100, 500, 0, 0, -15, 0, 500, 0, 10,
                axis, 10, 0, 11, fuel, false, false, false));
        assertEquals(LAND, order.phase());
        assertTrue(order.direction().x() > 0);
        assertTrue(order.direction().y() > Math.cos(Math.toRadians(15)));
        assertEquals(10 + 1 / Tuning.DEFAULT.landingMargin(), 11 * order.direction().y(), 1e-9);
        assertEquals(1, order.throttle(), 0);
    }

    @Test
    public void limitedTurnRateBrakesBothAnApproachAndADriftOverTheMarker() {
        assertApproach(40, 8, 0.30);
        assertApproach(0, 5, 0.15);
    }

    // Planar descent at 20 Hz with fixed thrust and angular acceleration limits.
    // Exercise the real attitude loop without aerodynamic drag, fuel burn or ground contact.
    private static void assertApproach(double offset, double speed, double maxAngularAcceleration) {
        var recovery = new BoosterRecovery(Tuning.DEFAULT, 1_000);
        var controls = new ShipFlightControls();
        var limits = new AttitudeRateController.Limits(Math.toRadians(10), Math.toRadians(30));
        var authority = new AttitudeRateController.Authority(new Matrix3d(), new Quaterniond(),
                maxAngularAcceleration, AttitudeRateController.JetTorque.NONE);
        var position = new Vector3d(-offset, 180, 0);
        var velocity = new Vector3d(speed, -50, 0);
        var orientation = new Quaterniond().rotationZ(Math.atan2(speed, 50));
        var spin = new Vector3d();
        double dt = 0.05;
        for (int tick = 0; tick < 400 && position.y > 0; tick++) {
            var axis = orientation.transformPositiveY(new Vector3d());
            var order = recovery.step(new Observation(3 + tick * dt, position.y, -position.x, 0,
                    velocity.x, velocity.y, 0, 0, 0, 0, axis, 9.8, 0, 22, 1_000, false, false, false));
            assertEquals(LAND, order.phase());
            controls.setAttitudeMode(ShipFlightControl.AttitudeMode.HOLD, order.orientation(orientation, axis));
            var acceleration = controls.resolveAttitudeAcceleration(0, orientation, position, velocity, spin,
                    dt, limits, authority);
            velocity.fma(22 * order.throttle() * dt, axis).sub(0, 9.8 * dt, 0);
            position.fma(dt, velocity);
            spin.fma(dt, acceleration);
            orientation.rotateZ(spin.z * dt);
        }
        assertTrue(position.y <= 0);
        assertEquals(0, position.x, 1);
        assertEquals(0, velocity.x, 0.5);
        assertEquals(-1, velocity.y, 0.2);
        assertTrue(orientation.transformPositiveY(new Vector3d()).y > Math.cos(Math.toRadians(1)));
    }

    @Test
    public void aBounceDoesNotReigniteOrClaimLandingBeforeTheLegsSettle() {
        contact = true;
        missingPrediction = true;
        var cutoff = program.step(sample());
        assertEquals(SETTLE, cutoff.phase());
        assertEquals(0, cutoff.throttle(), 0);
        contact = false;
        vy = 0.1;
        var rebound = program.step(sample());
        assertEquals(SETTLE, rebound.phase());
        assertEquals(0, rebound.throttle(), 0);
        contact = stopped = true;
        assertEquals(LANDED, program.step(sample()).phase());
        contact = false;
        assertEquals(LANDED, program.step(sample()).phase());
    }

    @Test
    public void restingOnTheHullAloneIsNotARecoveryAndContactDoesNotMaskFailure() {
        stopped = missingPrediction = true;
        assertEquals(ABORTED, program.step(sample()).phase());
        var rebound = new BoosterRecovery(Tuning.DEFAULT, 100);
        stopped = false;
        contact = true;
        assertEquals(SETTLE, rebound.step(sample()).phase());
        fuel = 0;
        assertEquals(ABORTED, rebound.step(sample()).phase());
    }

    @Test
    public void firstPredictionIsDueBeforeTheFirstSteeringCommand() {
        time = 0;
        missingPrediction = true;
        assertEquals(SEPARATE, program.step(sample()).phase());
        time = 2;
        assertEquals(ABORTED, program.step(sample()).phase());
    }

    @Test
    public void lostPredictionExhaustionAndTimeoutAreTerminal() {
        missingPrediction = true;
        assertEquals(ABORTED, program.step(sample()).phase());
        missingPrediction = false;
        assertEquals(ABORTED, program.step(sample()).phase());
        assertEquals(0, program.step(sample()).throttle(), 0);
        fuel = 0;
        assertEquals(ABORTED, new BoosterRecovery(Tuning.DEFAULT, 100).step(sample()).phase());
        fuel = 1_000;
        time = 600;
        assertEquals(ABORTED, new BoosterRecovery(Tuning.DEFAULT, 100).step(sample()).phase());
    }
}
