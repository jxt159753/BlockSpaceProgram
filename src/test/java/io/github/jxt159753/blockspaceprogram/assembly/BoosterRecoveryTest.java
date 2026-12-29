package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.BoosterRecovery.Observation;
import io.github.jxt159753.blockspaceprogram.assembly.BoosterRecovery.Tuning;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.assembly.BoosterRecovery.Phase.*;
import static org.junit.Assert.*;

public class BoosterRecoveryTest {
    private final BoosterRecovery program = new BoosterRecovery(Tuning.DEFAULT, 1_000);
    private double time = 3, height = 2_000, vy = 120, vx, error, pressure, fuel = 1_000;
    private double gravity = 10, acceleration = 40;
    private boolean contact, stopped, missingPrediction;
    private Vector3dc axis = new Vector3d(0, 1, 0);

    private Observation sample() {
        return new Observation(time, height, error + vx * 10, 0, vx, vy, 0, error, 0, 10,
                axis, gravity, pressure, acceleration, fuel, contact, stopped, missingPrediction);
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
    public void aLoadedLegCutsTheLandingBurnEvenWhenThrustExceedsWeight() {
        height = 0;
        vy = -1;
        gravity = 9.81;
        acceleration = 30;
        var burn = program.step(sample());
        assertEquals(LAND, burn.phase());
        boolean lifting = burn.throttle() * acceleration > gravity;
        assertTrue(lifting);

        var leg = new LandingSuspension.LegContact();
        leg.beginStep();
        double impulse = LandingSuspension.normalImpulse(0, LandingSuspension.restCompression(1.5),
                1.5, 8, 450, 450, gravity, -vy, .01);
        leg.record(true, impulse, lifting);
        assertFalse(leg.grounded());
        // The foot leaves the ground before the controller's end-of-tick sample.
        leg.beginStep();
        vy = .1;
        contact = leg.consumeSupport();
        var cutoff = program.step(sample());
        assertEquals(SETTLE, cutoff.phase());
        assertEquals(0, cutoff.throttle(), 0);
        contact = leg.consumeSupport();
        assertFalse(contact);
        assertEquals(0, program.step(sample()).throttle(), 0);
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
