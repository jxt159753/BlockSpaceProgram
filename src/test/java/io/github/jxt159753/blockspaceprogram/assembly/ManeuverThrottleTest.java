package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ManeuverThrottle.Guidance;
import io.github.jxt159753.blockspaceprogram.assembly.ManeuverThrottle.Method;
import io.github.jxt159753.blockspaceprogram.assembly.ManeuverThrottle.Phase;
import io.github.jxt159753.blockspaceprogram.assembly.ManeuverThrottle.Rcs;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.ThrottleMode;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.Test;

import static org.junit.Assert.*;

public class ManeuverThrottleTest {
    private static final Vector3dc UP = new Vector3d(0, 1, 0);
    private static final double IGNITION_ANGLE = Math.toRadians(2);
    private static final double BURN_ANGLE = Math.toRadians(5);
    private static final double ACCELERATION = 20;
    private static final Rcs NO_RCS = new Rcs(false, false, 20, 0.05, false, (direction, pure) -> 0);

    @Test
    public void cutsOffWithOneTickOfMeasurementDelay() {
        for (double deltaV : new double[] { 3, 60, 500 }) {
            for (double requested : new double[] { 1, 0.3 }) {
                var controller = new ManeuverThrottle();
                double measured = deltaV;
                double residual = deltaV;
                boolean tapered = false;
                for (int tick = 1; tick <= 2_000; tick++) {
                    controller.accept(sample(tick - 1, deltaV, measured, false), tick);
                    var control = controller.update(tick, tick, false, true, true, requested, true, false,
                            UP, ACCELERATION, IGNITION_ANGLE, BURN_ANGLE, NO_RCS);
                    assertTrue(control.throttle() <= requested);
                    if (control.phase() == Phase.COMPLETE) {
                        assertTrue(control.clearThrottle());
                        assertEquals(0, control.throttle(), 0);
                        assertTrue(Math.abs(residual) <= ManeuverThrottle.tolerance(deltaV));
                        assertEquals(Math.abs(residual), controller.remaining(), 1e-9);
                        assertTrue(tapered);
                        break;
                    }
                    tapered |= control.phase() == Phase.TAPERING;
                    measured = residual;
                    // Sable delivers the engine impulse over several physics substeps in one game tick.
                    double impulse = control.throttle() * ACCELERATION / 20;
                    controller.record(tick + 1, new Vector3d(UP).mul(0.4 * impulse));
                    controller.record(tick + 1, new Vector3d(UP).mul(0.6 * impulse));
                    residual -= impulse;
                    assertTrue("Burn failed to finish for " + deltaV + " m/s at " + requested, tick < 2_000);
                }
            }
        }
    }

    @Test
    public void ignitionChecksTheWindowAlignmentEnginesAndFreshness() {
        var sample = sample(1_200, 60, 60, true);
        assertEquals(Phase.WAITING, ignition(sample, 59.95, false, true, true, 0));
        assertEquals(Phase.ALIGNING, ignition(sample, 60, false, true, true, Math.toRadians(30)));
        assertEquals(Phase.ENGINES_OFF, ignition(sample, 60, false, true, false, 0));
        assertEquals(Phase.WAITING, ignition(sample, 60, false, false, true, 0));
        assertEquals(Phase.BURNING, ignition(sample, 60, false, true, true, IGNITION_ANGLE));
        assertEquals(Phase.MISSED, ignition(sample, 60, true, true, true, 0));
        assertEquals(Phase.MISSED, ignition(sample, sample.nodeSeconds(), false, true, true, 0));
    }

    @Test
    public void manualThrustCanStartWhileOffAxisAndTimesOutAfterOneSecond() {
        var controller = new ManeuverThrottle();
        controller.accept(sample(1_200, 60, 60, false), 1_200);
        var offAxis = new Vector3d(0.5, Math.sqrt(0.75), 0);
        var burning = controller.update(1_200, 1_200, false, true, true, 0.3, true, false,
                offAxis, ACCELERATION, IGNITION_ANGLE, BURN_ANGLE, NO_RCS);
        assertEquals(Phase.BURNING, burning.phase());
        assertEquals(0.3, burning.throttle(), 0);
        var expired = controller.update(1_220, 1_220, false, true, true, 0.3, true, false,
                offAxis, ACCELERATION, IGNITION_ANGLE, BURN_ANGLE, NO_RCS);
        assertEquals(Phase.INTERRUPTED, expired.phase());
        assertTrue(expired.clearThrottle());
        var controls = new ShipFlightControls();
        controls.engageManeuverThrottle(0.3);
        assertTrue(controls.applyManeuverThrottle(expired));
        assertEquals(ThrottleMode.MANUAL, controls.throttleMode());
        assertEquals(0, controls.pilotThrottle(), 0);
    }

    @Test
    public void clearingGuidanceReleasesManeuverModeAtZeroAndLetsThePilotAddThrottle() {
        var controller = new ManeuverThrottle();
        var controls = new ShipFlightControls();
        controller.accept(sample(1_200, 60, 60, true), 1_200);
        controls.applyManeuverThrottle(update(controller, 1_200, false, 0, 0));

        controller.clearGuidance();
        assertNull(controller.direction());
        assertTrue(controls.releaseManeuverThrottle());
        assertEquals(ThrottleMode.MANUAL, controls.throttleMode());
        assertEquals(0, controls.throttle(), 0);
        assertEquals(0, controls.pilotThrottle(), 0);
        assertFalse(controls.releaseManeuverThrottle());

        controls.tickPilot(0, 1, 0, 0.05, 0.01, 0.25, 0.5);
        assertEquals(0.01, controls.resolveThrottle(0, 0, 0, 0, 0), 0);
        assertFalse(update(controller, 1_201, false, 0.01, 0).ignite());
    }

    @Test
    public void selectedManeuverWithoutGuidanceDisengagesEvenAtZeroThrottle() {
        var controller = new ManeuverThrottle();
        var controls = new ShipFlightControls();
        controls.engageManeuverThrottle(0);
        assertTrue(controls.applyManeuverThrottle(update(controller, 1_200, true, 0, 0)));
        assertEquals(ThrottleMode.MANUAL, controls.throttleMode());
    }

    @Test
    public void pilotThrottleTakesOverAlignmentButKeepsTaperAndCutoff() {
        for (double request : new double[] {1, 0.25}) {
            var controller = new ManeuverThrottle();
            controller.accept(sample(1_200, 60, 60, true), 1_200);
            assertTrue(update(controller, 1_200, false, 0, 0).ignite());
            assertEquals(Phase.ALIGNING, update(controller, 1_201, true, 1, 10).phase());

            controller.takeManualControl();
            var burning = update(controller, 1_202, true, request, 10);
            assertEquals(Phase.BURNING, burning.phase());
            assertEquals(request, burning.throttle(), 0);
            var near = 0.6 + request * 0.5;
            controller.accept(sample(1_203, 60, near, false), 1_203);
            var tapering = update(controller, 1_203, true, request, 10);
            assertEquals(Phase.TAPERING, tapering.phase());
            assertTrue(tapering.throttle() < request);
            controller.accept(sample(1_204, 60, 0.5, false), 1_204);
            var complete = update(controller, 1_204, true, request, 10);
            assertEquals(Phase.COMPLETE, complete.phase());
            assertTrue(complete.clearThrottle());
        }
    }

    @Test
    public void attitudeCancellationStopsAutomaticThrustAndLetsThePilotResume() {
        var controller = new ManeuverThrottle();
        var controls = new ShipFlightControls();
        controller.accept(sample(1_200, 60, 60, true), 1_200);
        controls.applyManeuverThrottle(update(controller, 1_200, false, 0, 0));
        controls.cancelAutomaticManeuver(controller);
        assertEquals(ThrottleMode.MANEUVER, controls.throttleMode());
        assertEquals(0, controls.pilotThrottle(), 0);
        assertEquals(0, controls.throttle(), 0);
        assertEquals(Phase.CANCELLED, update(controller, 1_201, true, 0, 10).phase());

        controls.tickPilot(0, 1, 0, 0.05, 0.01, 0.25, 0.5);
        var resumed = update(controller, 1_202, true, controls.pilotThrottle(), 10);
        assertEquals(Phase.BURNING, resumed.phase());
        assertEquals(0.01, resumed.throttle(), 0);
        assertFalse(resumed.ignite());
    }

    @Test
    public void cancelledTimeCanBeReusedAfterThePilotClearsTheNode() {
        var controller = new ManeuverThrottle();
        controller.accept(sample(1_100, 60, 60, true), 1_100);
        controller.cancel();
        controller.clearGuidance();
        controller.accept(sample(1_200, 60, 60, true), 1_200);
        var afterTimeout = update(controller, 1_200, false, 0, 0);
        assertEquals(Phase.CANCELLED, afterTimeout.phase());
        assertFalse(afterTimeout.ignite());

        controller.clearGuidance();
        controller.forgetNode();
        assertTrue(controller.accept(sample(1_201, 60, 60, true), 1_201));
        assertTrue(update(controller, 1_201, false, 0, 0).ignite());
        assertFalse(update(controller, 1_202, true, 1, 0).ignite());
    }

    @Test
    public void unavailableThrustReplacesReadyAndAlignmentWithoutCancellingTheBurn() {
        var controller = new ManeuverThrottle();
        controller.accept(new Guidance(UP, new Vector3d(UP).mul(60), 1_199, Double.NaN, 65, 60, true), 1_199);
        assertEquals(Phase.NO_THRUST, update(controller, 1_199, false, 0, 0, 0).phase());
        controller.accept(sample(1_200, 60, 60, true), 1_200);
        var unavailable = update(controller, 1_200, false, 0, 10, 0);
        assertEquals(Phase.NO_THRUST, unavailable.phase());
        assertFalse(unavailable.ignite());
        assertTrue(update(controller, 1_201, false, 0, 0).ignite());
        assertEquals(Phase.NO_THRUST, update(controller, 1_202, true, 1, 10, 0).phase());
        assertEquals(Phase.BURNING, update(controller, 1_203, true, 1, 0).phase());

        var manual = new ManeuverThrottle();
        manual.accept(sample(1_200, 60, 60, false), 1_200);
        assertEquals(Phase.NO_THRUST, update(manual, 1_200, true, 0, 0, 0).phase());
        var requested = update(manual, 1_201, true, 1, 0, 0);
        assertEquals(Phase.NO_THRUST, requested.phase());
        assertEquals(0, requested.throttle(), 0);
        assertFalse(requested.clearThrottle());
    }

    @Test
    public void automaticBurnResumesAfterStagingWithThePreviousImpulseHistory() {
        var controller = new ManeuverThrottle();
        var before = new ShipFlightControls();
        controller.accept(new Guidance(UP, new Vector3d(UP).mul(60), 1_200, 60, 60.05, 60, true), 1_200);
        before.applyManeuverThrottle(update(controller, 1_200, false, 0, 0));
        controller.record(1_201, new Vector3d(UP).mul(30));
        var dry = update(controller, 1_201, true, before.pilotThrottle(), 0, 0);
        before.applyManeuverThrottle(dry);
        assertEquals(Phase.NO_THRUST, dry.phase());
        assertEquals(30, controller.remaining(), 0);

        var after = new ShipFlightControls();
        after.inheritManeuverThrottle(before);
        assertEquals(ThrottleMode.MANEUVER, after.throttleMode());
        assertEquals(1, after.pilotThrottle(), 0);
        var resumed = update(controller, 1_202, true, after.pilotThrottle(), 0);
        after.applyManeuverThrottle(resumed);
        assertEquals(Phase.BURNING, resumed.phase());
        assertFalse(resumed.ignite());
        assertEquals(30, controller.remaining(), 0);
        controller.record(1_203, new Vector3d(UP).mul(29.5));
        var complete = update(controller, 1_203, true, after.pilotThrottle(), 0);
        assertEquals(Phase.COMPLETE, complete.phase());
        assertEquals(0.5, controller.remaining(), 0);
    }

    @Test
    public void automaticBurnAlignsOncePausesWithHysteresisAndCanBeCancelled() {
        var controller = new ManeuverThrottle();
        var sample = sample(1, 60, 60, true);
        controller.accept(sample, 1);
        assertTrue(update(controller, 1, false, 0, 30).align());
        assertFalse(update(controller, 2, false, 0, 30).align());

        update(controller, 1_199, false, 0, 30);
        controller.accept(sample(1_200, 60, 60, true), 1_200);
        var ignition = update(controller, 1_200, false, 0, 2);
        assertTrue(ignition.ignite());
        assertEquals(1, ignition.throttle(), 0);
        assertEquals(Phase.BURNING, update(controller, 1_201, true, 1, 4).phase());
        assertEquals(Phase.ALIGNING, update(controller, 1_202, true, 1, 100).phase());
        assertEquals(Phase.ALIGNING, update(controller, 1_203, true, 1, 4).phase());
        assertEquals(0.5, update(controller, 1_204, true, 0.5, 2).throttle(), 0);

        controller.cancel();
        var cancelled = update(controller, 1_205, false, 0, 0);
        assertEquals(Phase.CANCELLED, cancelled.phase());
        assertFalse(cancelled.ignite());
    }

    @Test
    public void crossingIgnitionDuringWarpMissesOnlyThatNode() {
        var controller = new ManeuverThrottle();
        controller.accept(sample(1_199, 60, 60, true), 1_199);
        assertEquals(Phase.WAITING, update(controller, 1_199, false, 0, 0).phase());
        controller.accept(sample(1_201, 60, 60, true), 1_201);
        var missed = update(controller, 1_201, false, 0, 0);
        assertEquals(Phase.MISSED, missed.phase());
        assertFalse(missed.ignite());

        controller.accept(new Guidance(UP, new Vector3d(UP).mul(60), 13_399, 670, 675, 60, true), 13_399);
        var waiting = update(controller, 13_399, false, 0, 0);
        assertTrue(waiting.align());
        assertEquals(Phase.WAITING, waiting.phase());
        assertTrue(update(controller, 13_400, false, 0, 0).ignite());
    }

    @Test
    public void directionFollowsResidualThenLocksNearCompletion() {
        var controller = new ManeuverThrottle();
        controller.accept(sample(1_200, 60, 60, false), 1_200);
        update(controller, 1_200, true, 1, 0);
        var residual = new Vector3d(2, 20, 0);
        controller.accept(new Guidance(UP, residual, 1_201, 60, 65, 60, false), 1_201);
        update(controller, 1_201, true, 1, 0);
        var direction = residual.normalize(new Vector3d());
        assertEquals(direction, controller.direction());

        controller.accept(sample(1_202, 60, 5, false), 1_202);
        update(controller, 1_202, true, 1, 0);
        controller.accept(sample(1_203, 60, 9, false), 1_203);
        update(controller, 1_203, true, 1, 0);
        assertEquals(direction, controller.direction());
    }

    @Test
    public void historySubtractsWorldImpulseOnlyAfterTheSampleAndKeepsTwoSeconds() {
        var history = new ManeuverThrottle.ImpulseHistory();
        history.record(1, new Vector3d(4, 0, 0));
        history.record(2, new Vector3d(0, 4, 0));
        history.record(41, new Vector3d(0, 0, 4));
        var measured = new Vector3d(10, 10, 10);
        assertEquals(new Vector3d(10, 6, 6), history.correct(0, measured));
        assertEquals(new Vector3d(10, 10, 6), history.correct(2, measured));
        assertEquals(measured, history.correct(41, measured));
    }

    @Test
    public void rcsOnlyPlansUseTheDirectionalLimitAndAnIndependentIgnitionTime() {
        assertEquals(Method.RCS, ManeuverThrottle.plan(0.5, 0.025, 20, true).method());
        assertEquals(Method.MAIN_ENGINE_RCS, ManeuverThrottle.plan(0.501, 0.025, 20, true).method());
        assertEquals(Method.MAIN_ENGINE_RCS, ManeuverThrottle.plan(0.1, 0.5, 0, true).method());
        assertEquals(Method.MAIN_ENGINE, ManeuverThrottle.plan(0.1, 0.5, 20, false).method());

        var controller = new ManeuverThrottle();
        var lateral = new Vector3d(1, 0, 0);
        var rcs = new Rcs(true, true, 20, 0.05, false, (direction, pure) -> direction.dot(lateral) > 0.99 ? 0.5 : 0);
        controller.accept(new Guidance(lateral, lateral.mul(0.5, new Vector3d()), 1_289, Double.NaN, 65, 0.5, true), 1_289);
        var waiting = updateRcs(controller, 1_289, false, 0, false, rcs);
        assertEquals(Phase.WAITING, waiting.phase());
        assertEquals(64.5, controller.ignitionSeconds(), 0);
        assertEquals(1, controller.plan().rcsSeconds(), 0);
        var burn = updateRcs(controller, 1_290, false, 0, false, rcs);
        assertTrue(burn.ignite());
        assertEquals(lateral, burn.translation());
        assertEquals(0, burn.throttle(), 0);
        assertEquals(Phase.BURNING, burn.phase());
    }

    @Test
    public void rcsFinishesTheVectorResidualAtTheOriginalEngineCutoff() {
        var controller = new ManeuverThrottle();
        controller.accept(sample(1_200, 5, 5, false), 1_200);
        assertEquals(1, updateRcs(controller, 1_200, true, 1, true, suppliedRcs(false)).throttle(), 0);
        var residual = new Vector3d(0.07, 0.10, 0.03);
        controller.accept(new Guidance(UP, residual, 1_201, 60, 65, 5, false), 1_201);
        var correction = updateRcs(controller, 1_201, true, 1, true, suppliedRcs(false));
        assertEquals(Method.MAIN_ENGINE_RCS, controller.plan().method());
        assertEquals(0, correction.throttle(), 0);
        assertTrue(correction.clearThrottle());
        assertEquals(0, residual.normalize(new Vector3d()).distance(correction.translation().normalize(new Vector3d())), 1e-9);

        controller.record(1_202, residual.mul(0.5, new Vector3d()));
        var taper = updateRcs(controller, 1_202, true, 0, true, suppliedRcs(false));
        assertEquals(Phase.TAPERING, taper.phase());
        assertTrue(taper.translation().length() < correction.translation().length());
        controller.record(1_203, residual.mul(0.2, new Vector3d()));
        var complete = updateRcs(controller, 1_203, true, 0, true, suppliedRcs(false));
        assertEquals(Phase.COMPLETE, complete.phase());
        assertEquals(0, complete.translation().length(), 0);
        assertEquals(residual.length() * 0.3, controller.remaining(), 1e-9);
    }

    @Test
    public void translationKeysPermanentlyTakeOverWhileManualImpulsesStillUpdateTheReadout() {
        var controller = new ManeuverThrottle();
        controller.accept(sample(1_200, 0.5, 0.5, false), 1_200);
        assertTrue(updateRcs(controller, 1_200, true, 1, true, suppliedRcs(false)).translation().length() > 0);
        assertEquals(Phase.MANUAL_RCS, updateRcs(controller, 1_201, true, 0, true, suppliedRcs(true)).phase());
        controller.record(1_202, new Vector3d(0.02, 0.3, 0));
        var manual = updateRcs(controller, 1_202, true, 0, true, suppliedRcs(false));
        assertEquals(Phase.MANUAL_RCS, manual.phase());
        assertEquals(0, manual.translation().length(), 0);
        assertEquals(0, controller.residualVelocity().distance(new Vector3d(-0.02, 0.2, 0)), 1e-9);

        controller.cancel();
        assertEquals(Phase.CANCELLED, updateRcs(controller, 1_203, false, 0, true, suppliedRcs(false)).phase());
        assertEquals(Method.RCS, controller.plan().method());
        assertEquals(0, updateRcs(controller, 1_203, true, 1, true, suppliedRcs(false)).throttle(), 0);
        controller.accept(new Guidance(UP, new Vector3d(0, 0.5, 0), 1_204, 61, 66, 0.5, false), 1_204);
        assertTrue(updateRcs(controller, 1_204, true, 1, true, suppliedRcs(false)).translation().length() > 0);
    }

    @Test
    public void smallNodesWaitForRcsAndCanResumeWithMainEnginesOff() {
        var controller = new ManeuverThrottle();
        controller.accept(sample(1_200, 0.1, 0.1, false), 1_200);
        var blocked = updateRcs(controller, 1_200, true, 1, false, NO_RCS);
        assertEquals(Phase.NEEDS_RCS, blocked.phase());
        assertFalse(blocked.clearThrottle());
        assertEquals(0, blocked.throttle(), 0);
        assertEquals(0, blocked.translation().length(), 0);
        var resumed = updateRcs(controller, 1_201, true, 1, false, suppliedRcs(false));
        assertEquals(0, resumed.throttle(), 0);
        assertTrue(resumed.translation().length() > 0);
        var expired = updateRcs(controller, 1_220, true, 0, false, suppliedRcs(false));
        assertEquals(Phase.INTERRUPTED, expired.phase());
        assertEquals(0, expired.translation().length(), 0);
    }

    private static Phase ignition(Guidance sample, double now, boolean warp, boolean fresh, boolean engines, double angle) {
        return ManeuverThrottle.ignitionPhase(sample.nodeSeconds(), sample.ignitionSeconds(), now, warp, fresh, engines,
                angle, IGNITION_ANGLE, true);
    }

    private static Guidance sample(long tick, double deltaV, double residual, boolean automatic) {
        return new Guidance(UP, new Vector3d(UP).mul(residual), tick, 60, 65, deltaV, automatic);
    }

    private static ManeuverThrottle.Decision update(ManeuverThrottle controller, int tick, boolean selected,
            double requested, double degrees) {
        return update(controller, tick, selected, requested, degrees, ACCELERATION);
    }

    private static ManeuverThrottle.Decision update(ManeuverThrottle controller, int tick, boolean selected,
            double requested, double degrees, double acceleration) {
        double angle = Math.toRadians(degrees);
        return controller.update(tick, tick, false, true, selected, requested, true, false,
                new Vector3d(Math.sin(angle), Math.cos(angle), 0), acceleration, IGNITION_ANGLE, BURN_ANGLE, NO_RCS);
    }

    private static Rcs suppliedRcs(boolean manualTranslation) {
        return new Rcs(true, true, 20, 0.05, manualTranslation, (direction, pure) -> 0.2);
    }

    private static ManeuverThrottle.Decision updateRcs(ManeuverThrottle controller, int tick, boolean selected,
            double requested, boolean enginesOn, Rcs rcs) {
        return controller.update(tick, tick, false, true, selected, requested, enginesOn, false,
                UP, ACCELERATION, IGNITION_ANGLE, BURN_ANGLE, rcs);
    }
}
