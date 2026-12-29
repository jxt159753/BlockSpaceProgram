package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipEngineControl.Change;
import io.github.jxt159753.blockspaceprogram.assembly.ShipEngineControl.Status;
import io.github.jxt159753.blockspaceprogram.assembly.ShipEngineControl.Target;
import io.github.jxt159753.blockspaceprogram.assembly.ShipFlightControl.AttitudeMode;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import io.github.jxt159753.blockspaceprogram.part.EnginePerformance;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import io.github.jxt159753.blockspaceprogram.part.PartRcsThruster;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightInput.PITCH_DOWN;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightInput.ROLL_RIGHT;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightInput.TRANSLATE_UP;
import static io.github.jxt159753.blockspaceprogram.assembly.ShipFlightInput.YAW_LEFT;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ShipFlightStateTest {
    private static final double STEP = 0.05;
    private static final double IMPULSE_EPSILON = 0.002;
    private static final Vector3dc QUAD_CENTER = new Vector3d(2.5, 0.5, 2.5);

    @BeforeClass
    public static void bootstrap() throws ReflectiveOperationException {
        ShipDockingTest.bootstrap();
    }

    @AfterClass
    public static void unloadConfig() {
        ShipDockingTest.unloadConfig();
    }

    @Test
    public void orbitalBuildPublishesCurrentAmountsInRetainedNodeOrder() {
        var design = new ShipDesign(List.of(node(0, -1, List.of(), List.of()), node(1, -1, List.of(), List.of()),
                node(2, -1, List.of(), List.of())), List.of(link(1, true), link(2, false)), 2);
        var initial = new ShipPropellantData(ShipPropellantData.encode(new double[]{100, 100, 0}),
                ShipPropellantData.encode(new double[]{0, 20, 0}));
        var prepared = new ShipFlightState(design, initial, bits(2), 0);
        // Source node 1 was discarded when decoding an invalid shell. Node 3 is damaged.
        var latest = new CompoundTag();
        new ShipPropellantData(ShipPropellantData.encode(new double[]{72, 0, 64, 50}),
                ShipPropellantData.encode(new double[]{15, 0, 32, 50})).write(latest);
        var source = new ShipDesign.SourceNodes(4, List.of(0, 2, 3));
        prepared.refreshPropellant(ShipPropellantData.read(latest, source));
        assertEquals(ShipPropellantData.encode(new double[]{72, 64, 0}), prepared.savePropellant().fuel());
        assertEquals(ShipPropellantData.encode(new double[]{15, 32, 0}), prepared.savePropellant().electric());
    }

    @Test
    public void groundImpactSpreadsAcrossNodesOnceWithoutChainingOrRepeating() {
        var design = new ShipDesign(List.of(node(0, -1, List.of(), List.of()), node(1, -1, List.of(), List.of()),
                node(2, -1, List.of(), List.of())), List.of(link(1, false), link(2, false)), 1);
        var state = new ShipFlightState(design, ShipPropellantData.EMPTY, new BitSet(), 0);
        var local = new Vector3d(0.5, 0, 0.5);
        var world = new Vector3d(10.5, 80, 100.5);
        state.recordGroundImpact(0, world, local, 16);
        state.recordGroundImpact(0, new Vector3d(10, 80, 100), local, 8);
        state.recordPenetration(new ShipImpact.Penetration(local, new Vector3d(0, 1, 0), 1.6));
        var hits = state.applyDamage();
        assertEquals(2, hits.size());
        assertEquals(world, hits.getFirst().impactPoint());
        assertEquals(1.2, hits.getFirst().groundRadius(), 1e-9);
        assertEquals(new ShipFlightState.DamagedNode(1, 100, null, 0), hits.getLast());
        assertEquals(bits(0, 1), state.damagedParts());
        assertEquals(100, state.remainingFuel(), 0);
        assertEquals(100, state.remainingElectric(), 0);
        state.recordGroundImpact(0, world, local, 16);
        assertTrue(state.applyDamage().isEmpty());
    }

    @Test
    public void templateImpactsOnlySpreadOnTerrainAndKeepThePartCenter() {
        var design = new ShipDesign(List.of(node(0, -1, List.of(), List.of()), node(1, -1, List.of(), List.of())),
                List.of(link(1, false)), 1);
        var origin = new BlockPos(80, 40, -20);
        var point = new Vector3d(80.5, 40, -19.5);
        var state = new ShipFlightState(design, ShipPropellantData.EMPTY, new BitSet(), 0);
        assertEquals(16, state.recordPartImpact(origin, origin, point, 24, true), 0);
        var hits = state.applyDamage();
        assertEquals(2, hits.size());
        assertNull(hits.getFirst().impactPoint());
        assertEquals(1.2, hits.getFirst().groundRadius(), 1e-9);

        var other = new ShipFlightState(design, ShipPropellantData.EMPTY, new BitSet(), 0);
        other.recordPartImpact(origin, origin, point, 24, false);
        assertEquals(List.of(new ShipFlightState.DamagedNode(0, 100, null, 0)), other.applyDamage());
    }

    @Test
    public void refillsOnlyIntactNodesAcrossStagesAndReportsAddedPropellant() {
        var design = new ShipDesign(List.of(
                node(0, -1, List.of(), List.of()),
                node(1, -1, List.of(), List.of()),
                node(2, -1, List.of(), List.of())), List.of(link(1, true), link(2, false)), 2);
        var fuel = ShipPropellantData.encode(new double[]{60, 0, 80});
        var charge = ShipPropellantData.encode(new double[]{0, 50, 75});
        var state = new ShipFlightState(design, new ShipPropellantData(fuel, charge), bits(2), 0);

        assertEquals(new ShipFlightControl.Propellant(140, 150), state.refillPropellant());
        var saved = state.savePropellant();
        assertEquals(ShipPropellantData.encode(new double[]{100, 100, 0}), saved.fuel());
        assertEquals(ShipPropellantData.encode(new double[]{100, 100, 0}), saved.electric());
        assertEquals(new ShipFlightControl.Propellant(0, 0), state.refillPropellant());
    }

    @Test
    public void groundPortsShareHeadroomAndDebitOnlyWhatIntactBatteriesReceive() {
        var design = new ShipDesign(List.of(
                node(0, -1, List.of(), List.of()),
                node(1, -1, List.of(), List.of()),
                node(2, -1, List.of(), List.of())), List.of(link(1, true), link(2, false)), 2);
        var initial = new ShipPropellantData(ShipPropellantData.encode(new double[]{60, 0, 0}),
                ShipPropellantData.encode(new double[]{0, 50, 75}));
        var state = new ShipFlightState(design, initial, bits(2), 0);
        assertEquals(75, state.chargeFromGround(75), 0);
        assertEquals(ShipPropellantData.encode(new double[]{50, 75, 0}), state.savePropellant().electric());
        assertEquals(75, state.chargeFromGround(200), 0);
        assertEquals(ShipPropellantData.encode(new double[]{100, 100, 0}), state.savePropellant().electric());
        assertEquals(0, state.chargeFromGround(200), 0);
        assertEquals(0, state.generation(), 0);
        assertEquals(60, state.remainingFuel(), 0);
    }

    @Test
    public void recordsEngineImpulsesInNodeAndOutletOrder() {
        var chemical = engine(Direction.EAST, 0);
        var electric = engine(Direction.DOWN, 100);
        var design = new ShipDesign(List.of(
                node(0, 0, List.of(chemical, electric), List.of()),
                node(1, 0, List.of(chemical), List.of()),
                node(2, 1, List.of(chemical), List.of()),
                node(3, 0, List.of(chemical), List.of()),
                node(4, 0, Collections.nCopies(64, electric), List.of()),
                node(5, 0, List.of(electric, engine(Direction.DOWN, 0)), List.of())),
                List.of(link(5, false), link(4, false), link(3, false), link(2, false), link(1, true)), 2);
        assertEquals(List.of(0, 5, 4, 3, 2, 1), design.tree(Set.of()).stream().map(ShipDesign.Branch::node).toList());
        var fuel = ShipPropellantData.encode(new double[]{100, 0, 100, 100, 100, 100});
        var charge = ShipPropellantData.encode(new double[6]);
        var state = new ShipFlightState(design, new ShipPropellantData(fuel, charge), bits(3), 0);
        var burn = state.burn(1, 0, STEP, 0, 0, null);

        // Node 1 has no fuel in its segment. Nodes 2 and 3 are waiting for ignition and damaged, respectively.
        // Only indices 0 and 70 are chemical engines with both ignition and fuel.
        assertEquals(bits(0, 70), state.firingEngines());
        assertEquals(new Vector3d(-50, 50, 0), burn.impulse());

        state.burn(0, 0, STEP, 0, 0, null);
        assertTrue(state.firingEngines().isEmpty());
    }

    @Test
    public void engineLimitsScaleThrustFuelAndPowerAtTheSelectedThrottle() {
        var chemical = engine(Direction.DOWN, 0);
        var electric = engine(Direction.DOWN, 100);
        var design = new ShipDesign(List.of(node(0, 0, List.of(chemical, electric, chemical), List.of())), List.of(), 1);
        var state = new ShipFlightState(design, ShipPropellantData.EMPTY, new BitSet(), 0);
        long layout = state.fuelTransfer().layout();
        assertTrue(state.configureEngines(layout, List.of(new Change(Target.ENGINE, 2, null, 30),
                new Change(Target.ENGINE, 3, false, null))));
        assertEquals(1300, state.availableThrust(0).y, 1e-9);
        var burn = state.burn(0.5, 0, 1, 0, 0, null);
        assertEquals(650, burn.impulse().y, 1e-9);
        assertEquals(100 - StagePerformance.fuelFlow(650, 250), state.remainingFuel(), 1e-9);
        assertEquals(85, state.remainingElectric(), 1e-9);
        assertEquals(bits(0, 1), state.firingEngines());

        var reading = state.engineReading(true, 0, 100, 10, new Vector3d(0.5, 0.5, 0.5), new Quaterniond(),
                AttitudeRateController.JetTorque.NONE);
        assertEquals(List.of(Status.WORKING, Status.WORKING, Status.OFF), reading.engines().stream().map(ShipEngineControl.Engine::status).toList());
        assertEquals(1300, reading.balance().thrust(), 1e-9);
        assertEquals(1.3, reading.balance().thrustToWeight(), 1e-9);
        assertEquals(0, reading.balance().imbalance(), 1e-9);
    }

    @Test
    public void engineSettingsSurviveSaveDockingAndFragmentRemapping() {
        var engine = engine(Direction.DOWN, 0);
        var single = new ShipDesign(List.of(node(0, 0, List.of(engine, engine), List.of())), List.of(), 1);
        var primary = new ShipFlightState(single, ShipPropellantData.EMPTY, new BitSet(), 0);
        var incoming = new ShipFlightState(single, ShipPropellantData.EMPTY, new BitSet(), 0);
        var tag = new CompoundTag();
        assertEquals(new ShipEngineSettings.Setting(true, 100), ShipEngineSettings.read(tag, single).get(0, 1));
        assertTrue(primary.configureEngines(primary.fuelTransfer().layout(), List.of(new Change(Target.ENGINE, 2, false, 40))));
        assertTrue(incoming.configureEngines(incoming.fuelTransfer().layout(), List.of(new Change(Target.NODE, 0, null, 30),
                new Change(Target.ENGINE, 1, true, 100))));

        var docked = new ShipDesign(List.of(single.nodes().getFirst(), node(1, 0, List.of(engine, engine), List.of())),
                List.of(link(1, true)), 2);
        var combined = primary.docked(docked, incoming, new BitSet(), ShipDockingState.EMPTY);
        combined.engineSettings().write(tag);
        assertEquals(8, tag.getIntArray("EngineSettings").length);
        var restored = ShipEngineSettings.read(tag, docked);
        assertEquals(new ShipEngineSettings.Setting(false, 40), restored.get(0, 1));
        assertEquals(new ShipEngineSettings.Setting(true, 30), restored.get(1, 1));

        var detached = combined.fragment(single, List.of(1), new int[]{-1, 0}, 0, ShipDockingState.EMPTY);
        assertEquals(new ShipEngineSettings.Setting(true, 30), detached.engineSettings().get(0, 1));
        assertEquals(new ShipEngineSettings.Setting(true, 100), detached.engineSettings().get(0, 0));
    }

    @Test
    public void engineBatchesRejectStaleLayoutsAndInvalidTargetsWithoutPartialEdits() {
        var engine = engine(Direction.DOWN, 0);
        var design = new ShipDesign(List.of(node(0, 0, List.of(engine, engine), List.of()),
                node(1, 1, List.of(engine), List.of())), List.of(link(1, true)), 2);
        var state = new ShipFlightState(design, ShipPropellantData.EMPTY, new BitSet(), 0);
        long layout = state.fuelTransfer().layout();
        var disableSegment = new Change(Target.SEGMENT, 1, false, null);
        assertFalse(state.configureEngines(layout + 1, List.of(disableSegment)));
        assertFalse(state.configureEngines(layout, List.of(disableSegment, new Change(Target.ENGINE, 4, false, null))));
        assertEquals(2000, state.availableThrust(0).y, 1e-9);
        assertTrue(state.configureEngines(layout, List.of(disableSegment, new Change(Target.SEGMENT, 2, null, 30))));
        assertEquals(0, state.availableThrust(0).y, 1e-9);
        state.setStage(1, ShipDockingState.EMPTY);
        assertEquals(300, state.availableThrust(0).y, 1e-9);
    }

    @Test
    public void vacuumBurnUsesOnlyEnabledEngineCapacityAtTheLimitedOutput() {
        var engine = engine(Direction.DOWN, 0);
        var node = node(0, 0, List.of(engine, engine), List.of());
        var full = new VacuumPropulsion.Builder(1);
        StagePerformance.addVacuumEngines(full, 0, node);
        var settings = ShipEngineSettings.EMPTY.with(Map.of(new ShipEngineSettings.Key(0, 0), new ShipEngineSettings.Setting(false, 100),
                new ShipEngineSettings.Key(0, 1), new ShipEngineSettings.Setting(true, 30)));
        var limited = new VacuumPropulsion.Builder(1);
        StagePerformance.addControlledVacuumEngines(limited, 0, node, 0, true, false, settings);
        var before = full.build(160, new double[]{100}, 0).estimate(30);
        var after = limited.build(160, new double[]{100}, 0).estimate(30);
        assertEquals(30, after.deltaV(), 1e-9);
        assertEquals(before.fuel(), after.fuel(), 1e-9);
        assertEquals(before.seconds() * 2 / 0.3, after.seconds(), 1e-9);
    }

    @Test
    public void balanceUsesTheRestoringTorqueOfEachPilotAxis() {
        var pilotToShip = new Quaterniond().rotateZ(Math.PI / 2);
        var jets = new AttitudeRateController.JetTorque(new Vector3d(0, 0, 20), new Vector3d());
        var balance = ShipEngineControl.balance(new Vector3d(-100, 0, 0), new Vector3d(0, 5, -60), pilotToShip, 10, 5, 10, jets);
        assertEquals(0, balance.angle(), 1e-9);
        assertEquals(2, balance.imbalance(), 1e-9);
        var unavailable = ShipEngineControl.balance(new Vector3d(1, 0, 0), new Vector3d(0, 0, 1), new Quaterniond(),
                10, 5, 0, jets);
        assertEquals(Double.POSITIVE_INFINITY, unavailable.imbalance(), 0);
    }

    @Test
    public void recordsOnlyRcsNozzlesThatApplyImpulse() {
        var electric = thruster(Direction.NORTH, 20);
        var chemical = thruster(Direction.DOWN, 0);
        var design = new ShipDesign(List.of(
                node(0, -1, List.of(), List.of(electric, chemical)),
                node(1, -1, List.of(), List.of(chemical)),
                node(2, -1, List.of(), List.of(chemical))),
                List.of(link(2, false), link(1, true)), 2);
        var fuel = ShipPropellantData.encode(new double[]{100, 0, 100});
        var charge = ShipPropellantData.encode(new double[3]);
        var state = new ShipFlightState(design, new ShipPropellantData(fuel, charge), bits(2), 0);
        var center = new Vector3d(0.5, 0.5, 0.5);
        var command = steering(state, center, TRANSLATE_UP, true, AttitudeMode.MANUAL, new Vector3d());
        var burn = state.burn(0, 0, STEP, 0, 0, command);
        assertArrayEquals(new double[]{0, 1, 0, 0}, state.rcsOpenings(), 0);
        assertEquals(new Vector3d(0, 20, 0), burn.rcsImpulse());

        state.burn(0, 0, STEP, 0, 0, null);
        assertArrayEquals(new double[4], state.rcsOpenings(), 0);
    }

    @Test
    public void batteryDepletionUpdatesTheCachedJetAuthorityWithinTheStep() {
        var electric = thruster(Direction.NORTH, 20);
        var chemical = thruster(Direction.SOUTH, 0);
        var design = new ShipDesign(List.of(
                node(0, -1, List.of(), List.of(electric)),
                node(1, -1, List.of(), List.of(chemical))), List.of(link(1, false)), 1);
        var fuel = ShipPropellantData.encode(new double[]{100, 100});
        var charge = ShipPropellantData.encode(new double[]{0.1, 0});
        var state = new ShipFlightState(design, new ShipPropellantData(fuel, charge), new BitSet(), 0);
        var center = new Vector3d(1, 0.5, 0.5);
        var initial = state.attitudeRcs(0);
        assertEquals(400, initial.positive().y(), 0.05);

        var command = steering(state, center, YAW_LEFT, true, AttitudeMode.MANUAL, new Vector3d());
        var burn = state.burn(0, 0, STEP, 0, 0, command);
        assertTrue(burn.depletion().electric());
        assertEquals(0, state.remainingElectric(), 0);
        assertEquals(0, state.attitudeRcs(0).positive().y(), 0);
        assertEquals(2, angularImpulse(burn, center).y, IMPULSE_EPSILON);
        assertTrue(burn.rcsImpulse().length() < IMPULSE_EPSILON);
    }

    @Test
    public void fuelRcsTakesOverPitchYawAndRollWhenTheWheelHasNoPower() {
        var design = quadDesign(4_000, 200, 0);
        int[] keys = {PITCH_DOWN, YAW_LEFT, ROLL_RIGHT};
        for (int axis = 0; axis < keys.length; axis++) {
            var desired = new Vector3d().setComponent(axis, 1_200 * STEP);
            var powered = quadFlight(design, 100);
            var burn = manualBurn(powered, keys[axis], 0, true);
            assertEquals(0, desired.distance(burn.wheelImpulse()), 1e-9);
            assertEquals(0, burn.rcsImpulse().lengthSquared(), 0);
            assertEquals(100, powered.remainingFuel(), 0);
            assertEquals(90, powered.remainingElectric(), 1e-9);
            assertArrayEquals(new double[16], powered.rcsOpenings(), 0);

            var empty = quadFlight(design, 0);
            var fallback = manualBurn(empty, keys[axis], 0, true);
            assertEquals(0, fallback.wheelImpulse().lengthSquared(), 0);
            assertEquals(0, desired.distance(angularImpulse(fallback, QUAD_CENTER)), IMPULSE_EPSILON);
            assertEquals(0, fallback.rcsImpulse().length(), IMPULSE_EPSILON);
            assertTrue(empty.remainingFuel() < 100);
            assertRcsSettlement(design, empty, fallback, 100);
        }
    }

    @Test
    public void preservesTranslationAcrossPowerStatesAndHonorsTheRcsSwitch() {
        var design = quadDesign(4_000, 200, 0);
        for (var state : List.of(quadFlight(design, 100), quadFlight(design, 0), quadFlight(quadDesign(0, 0, 0), 0))) {
            var burn = manualBurn(state, TRANSLATE_UP, 0, true);
            assertEquals(0, burn.rcsImpulse().distance(new Vector3d(0, 1_400 * STEP, 0)), IMPULSE_EPSILON);
            assertEquals(0, angularImpulse(burn, QUAD_CENTER).length(), IMPULSE_EPSILON);
        }

        var disabled = quadFlight(design, 0);
        var burn = manualBurn(disabled, TRANSLATE_UP | YAW_LEFT, 0, false);
        assertEquals(0, burn.rcsImpulse().lengthSquared(), 0);
        assertEquals(0, angularImpulse(burn, QUAD_CENTER).lengthSquared(), 0);
        assertEquals(100, disabled.remainingFuel(), 0);
        assertArrayEquals(new double[16], disabled.rcsOpenings(), 0);
    }

    @Test
    public void assemblyShowsFullThrustGimbalMomentWithoutChangingAxialThrust() {
        var design = gimbalDesign(0);
        var readings = ShipRcs.launchReadings(design, 0);
        double expected = 0.5 * 1_000 * Math.sin(Math.toRadians(5));
        assertEquals(expected, readings.gimbalTorque().x(), 1e-6);
        assertEquals(expected, readings.gimbalTorque().z(), 1e-6);
        assertEquals(0, readings.gimbalTorque().y(), 1e-6);
        assertEquals(0, readings.translation().length);
        assertEquals(1_000, StagePerformance.calculate(design).getFirst().thrust().y(), 0);
    }

    @Test
    public void gimbalFollowsActualThrottleAndEngineStateWithRcsOff() {
        var center = new Vector3d(0.5, 8, 0.5);
        var design = gimbalDesign(0);
        var state = new ShipFlightState(design, ShipPropellantData.EMPTY, bits(), 0);
        var settings = state.engineReading(true, 0, 160, 9.8, center, new Quaterniond(), AttitudeRateController.JetTorque.NONE);
        assertEquals(5, settings.engines().getFirst().gimbalDegrees(), 0);
        var steering = steering(state, center, PITCH_DOWN, false, AttitudeMode.MANUAL, new Vector3d(), 400_000);
        for (double throttle : new double[]{1, 0.25, 0, 0.75}) {
            var burn = state.burn(throttle, 0, STEP, 0, 0, steering);
            assertGimbal(burn, center, throttle);
        }
        assertTrue(state.configureEngines(settings.layout(), List.of(new Change(Target.ENGINE, 1, true, 40))));
        assertGimbal(state.burn(0.5, 0, STEP, 0, 0, steering), center, 0.2);
        assertTrue(state.configureEngines(settings.layout(), List.of(new Change(Target.ENGINE, 1, false, null))));
        assertGimbal(state.burn(1, 0, STEP, 0, 0, steering), center, 0);
        var damaged = new ShipFlightState(design, ShipPropellantData.EMPTY, bits(0), 0);
        assertGimbal(damaged.burn(1, 0, STEP, 0, 0, steering), center, 0);
        var waiting = new ShipFlightState(design, ShipPropellantData.EMPTY, bits(), -1);
        assertGimbal(waiting.burn(1, 0, STEP, 0, 0, steering), center, 0);
    }

    @Test
    public void gimbalStopsWithFuelFlowAndScalesWithElectricThrust() {
        var center = new Vector3d(0.5, 8, 0.5);
        var electric = quadFlight(gimbalDesign(100), 0);
        var steering = steering(electric, center, PITCH_DOWN, false, AttitudeMode.MANUAL, new Vector3d(), 400_000);
        assertGimbal(electric.burn(1, 0, STEP, 0, 0, steering), center, 0);
        assertGimbal(electric.burn(1, 0, STEP, 30, 0, steering), center, 0.3);
        var fuel = ShipPropellantData.encode(new double[]{StagePerformance.fuelFlow(1_000, 250) * STEP / 2});
        var almostEmpty = new ShipFlightState(gimbalDesign(0),
                new ShipPropellantData(fuel, ShipPropellantData.EMPTY.electric()), bits(), 0);
        assertGimbal(almostEmpty.burn(1, 0, STEP, 0, 0, steering), center, 0.5);
        assertGimbal(almostEmpty.burn(1, 0, STEP, 0, 0, steering), center, 0);
    }

    @Test
    public void aerodynamicControlRequiresNeitherThrottleNorPowerButUnattendedDampingUsesWheelsOnly() {
        var state = quadFlight(quadDesign(0, 0, 0), 0);
        var command = steering(state, QUAD_CENTER, PITCH_DOWN, false, AttitudeMode.MANUAL, new Vector3d(), 400_000);
        var actuator = RcsAllocator.Actuator.single(0, QUAD_CENTER.add(0, 2, 0, new Vector3d()), new Vector3d(0, 0, 100));
        for (boolean damp : new boolean[]{false, true}) {
            var steering = new ShipFlightState.Steering(false, command.center(), command.translation(),
                    command.wheel(), command.usage(), command.acceleration(), damp, List.of(actuator));
            var burn = state.burn(0, 0, STEP, 0, 0, steering);
            assertEquals(damp ? 0 : STEP * 100, burn.sideImpulse().z(), IMPULSE_EPSILON);
            assertEquals(0, burn.rcsImpulse().length(), 0);
            assertEquals(0, burn.wheelImpulse().length(), 0);
            assertEquals(100, state.remainingFuel(), 0);
        }
    }

    private static ShipDesign gimbalDesign(double power) {
        var engine = new PartEngine(outlet(Direction.DOWN), new EnginePerformance(1_000, 250, 200, 5), power);
        return new ShipDesign(List.of(node(0, 0, List.of(engine), List.of())), List.of(), 1);
    }

    private static void assertGimbal(ShipFlightState.Burn burn, Vector3dc center, double opening) {
        double axial = 1_000 * STEP * opening;
        double side = axial * Math.sin(Math.toRadians(5));
        assertEquals(axial, burn.impulse().y(), IMPULSE_EPSILON);
        assertEquals(0, burn.rcsImpulse().length(), 0);
        assertEquals(0, burn.wheelImpulse().length(), 0);
        assertEquals(-side, burn.sideImpulse().z(), IMPULSE_EPSILON);
        var moment = burn.sideMoment().sub(center.cross(burn.sideImpulse(), new Vector3d()));
        assertEquals(8 * side, moment.x(), IMPULSE_EPSILON);
        assertEquals(0, moment.y(), IMPULSE_EPSILON);
        assertEquals(0, moment.z(), IMPULSE_EPSILON);
    }

    @Test
    public void partialGenerationSharesSteeringAndFullGenerationRestoresWheelPriority() {
        var design = quadDesign(4_000, 200, 0);
        var state = quadFlight(design, 0);
        var partial = manualBurn(state, YAW_LEFT, 100, true);
        assertEquals(30, partial.wheelImpulse().y(), 1e-9);
        assertEquals(60, angularImpulse(partial, QUAD_CENTER).y(), IMPULSE_EPSILON);
        assertEquals(100, state.power().demand(), 1e-9);
        assertRcsSettlement(design, state, partial, 100);
        double fuel = state.remainingFuel();
        assertTrue(fuel < 100);

        var restored = manualBurn(state, YAW_LEFT, 200, true);
        assertEquals(60, restored.wheelImpulse().y(), 1e-9);
        assertEquals(0, restored.rcsImpulse().lengthSquared(), 0);
        assertEquals(fuel, state.remainingFuel(), 0);
        assertArrayEquals(new double[16], state.rcsOpenings(), 0);
    }

    @Test
    public void changesFromWheelToFuelRcsMidStepWhileTranslating() {
        var design = quadDesign(4_000, 200, 0);
        var state = quadFlight(design, 5);
        var burn = manualBurn(state, YAW_LEFT | TRANSLATE_UP, 0, true);
        assertTrue(burn.depletion().electric());
        assertEquals(0, state.remainingElectric(), 0);
        assertEquals(100, state.power().demand(), 1e-8);
        assertEquals(30, burn.wheelImpulse().y(), 1e-9);
        assertEquals(0, angularImpulse(burn, QUAD_CENTER).distance(new Vector3d(0, 60, 0)), IMPULSE_EPSILON);
        assertEquals(0, burn.rcsImpulse().distance(new Vector3d(0, 70, 0)), IMPULSE_EPSILON);
        assertRcsSettlement(design, state, burn, 100);

        double fuel = state.remainingFuel();
        var next = manualBurn(state, YAW_LEFT | TRANSLATE_UP, 0, true);
        assertEquals(0, next.wheelImpulse().lengthSquared(), 0);
        assertEquals(0, angularImpulse(next, QUAD_CENTER).distance(new Vector3d(0, 60, 0)), IMPULSE_EPSILON);
        assertRcsSettlement(design, state, next, fuel);
    }

    @Test
    public void electricJetsObserveTheBusLimitAndRemoteControlGetsPowerFirst() {
        var design = quadDesign(0, 0, 50);
        var state = quadFlight(design, 0);
        var command = steering(state, QUAD_CENTER, TRANSLATE_UP, true, AttitudeMode.MANUAL, new Vector3d());
        var partial = state.burn(0, 0, STEP, 100, 20, command);
        assertEquals(28, partial.rcsImpulse().y(), IMPULSE_EPSILON);
        assertEquals(100, state.power().demand(), 1e-8);
        assertRcsSettlement(design, state, partial, 100);

        double fuel = state.remainingFuel();
        var empty = state.burn(0, 0, STEP, 0, 0, command);
        assertEquals(0, empty.rcsImpulse().lengthSquared(), 0);
        assertEquals(fuel, state.remainingFuel(), 0);
        assertArrayEquals(new double[16], state.rcsOpenings(), 0);
    }

    @Test
    public void fuelJetsBrakeRotationButStopWhenRemoteControlLosesPowerMidStep() {
        var design = quadDesign(4_000, 200, 0);
        var local = quadFlight(design, 0);
        var brake = steering(local, QUAD_CENTER, 0, true, AttitudeMode.KILL_ROTATION, new Vector3d(0, 1, 0));
        var braking = local.burn(0, 0, STEP, 0, 0, brake);
        assertEquals(-60, angularImpulse(braking, QUAD_CENTER).y(), IMPULSE_EPSILON);
        assertEquals(0, braking.wheelImpulse().lengthSquared(), 0);

        var remote = quadFlight(quadDesign(0, 0, 0), 0.5);
        var turn = steering(remote, QUAD_CENTER, YAW_LEFT, true, AttitudeMode.MANUAL, new Vector3d());
        var cutoff = remote.burn(0, 0, STEP, 0, 20, turn);
        assertEquals(30, angularImpulse(cutoff, QUAD_CENTER).y(), IMPULSE_EPSILON);
        assertTrue(cutoff.depletion().electric());
        assertEquals(0, remote.remainingElectric(), 0);
    }

    @Test
    public void seatsSharePartialPowerAfterControlWithoutCreatingEnergy() {
        var state = quadFlight(quadDesign(0, 0, 0), 5);
        var energy = new double[2];
        var seats = SeatPower.combine(List.of(new SeatPower(400, j -> energy[0] += j),
                new SeatPower(200, j -> energy[1] += j)));
        state.burn(0, 0, 0.05, 160, 40, null, seats);
        assertEquals(0, state.remainingElectric(), 1e-9);
        assertEquals(5 + (160 - 40) * 0.05, energy[0] + energy[1], 1e-9);
        assertEquals(2 * energy[1], energy[0], 1e-9);
        state.burn(0, 0, 0.05, 30, 40, null, seats);
        assertEquals(11, energy[0] + energy[1], 1e-9);
    }

    @Test
    public void seatedChargeStopsAtBatteryDepletion() {
        var state = quadFlight(quadDesign(0, 0, 0), 15);
        var energy = new double[1];
        var seats = new SeatPower(400, j -> energy[0] += j);
        for (int i = 0; i < 20; ++i) state.burn(0, 0, 0.05, 0, 0, null, seats);
        assertEquals(15, energy[0], 1e-9);
        assertEquals(0, state.remainingElectric(), 0);
    }

    private static ShipDesign quadDesign(double wheelTorque, double wheelPower, double jetPower) {
        var sample = PartFixtures.box(new BlockPos(5, 1, 5));
        var props = new BlockPartProperties(60, Map.of(ResourceLocation.parse("blockspaceprogram:fuel"), 100.0),
                0, 0, 0, 1, 0, 100, 0, 8, wheelTorque, 0, 0, wheelPower);
        var jets = new ArrayList<PartRcsThruster>();
        var rating = new PartRcsThruster.Performance(350, 220, jetPower);
        for (var facing : Direction.Plane.HORIZONTAL) {
            var center = sample.centerOfMass().relative(facing, 2);
            for (var exhaust : Direction.values()) {
                if (exhaust.getAxis() != facing.getAxis()) {
                    jets.add(new PartRcsThruster(new PartEngine.Outlet(center.relative(exhaust, 0.5), exhaust), rating));
                }
            }
        }
        var part = new Part(sample.size(), props, sample.centerOfMass(), sample.inertia(), Set.of(), List.of(), List.of(),
                Optional.empty(), Optional.empty(), List.of(), jets, List.of());
        return new ShipDesign(List.of(new ShipDesign.Node(part, PartPose.ROOT, -1)), List.of(), 1);
    }

    private static ShipFlightState quadFlight(ShipDesign design, double charge) {
        return new ShipFlightState(design, new ShipPropellantData(ShipPropellantData.encode(new double[]{100}),
                ShipPropellantData.encode(new double[]{charge})), new BitSet(), 0);
    }

    private static ShipFlightState.Burn manualBurn(ShipFlightState state, int keys, double generation, boolean rcsEnabled) {
        return state.burn(0, 0, STEP, generation, 0,
                steering(state, QUAD_CENTER, keys, rcsEnabled, AttitudeMode.MANUAL, new Vector3d()));
    }

    private static ShipFlightState.Steering steering(ShipFlightState state, Vector3dc center, int keys,
            boolean rcsEnabled, AttitudeMode mode, Vector3dc spin) {
        return steering(state, center, keys, rcsEnabled, mode, spin, 800);
    }

    private static ShipFlightState.Steering steering(ShipFlightState state, Vector3dc center, int keys,
            boolean rcsEnabled, AttitudeMode mode, Vector3dc spin, double momentOfInertia) {
        var controls = new ShipFlightControls();
        controls.setRcs(rcsEnabled);
        var inertia = new Matrix3d().scaling(momentOfInertia);
        var rotation = new Quaterniond();
        var wheel = new AttitudeRateController.Authority(inertia, rotation, state.wheelTorque(), AttitudeRateController.JetTorque.NONE);
        var usage = new AttitudeRateController.WheelUsage(state.wheelPower(), inertia.invert(new Matrix3d()), wheel);
        var attitude = controls.prepareAttitude(keys, rotation, new Vector3d(), new Vector3d(), spin, STEP,
                new AttitudeRateController.Limits(0.1, 1), rotation, mode);
        return new ShipFlightState.Steering(rcsEnabled, center, controls.resolveTranslation(keys), wheel, usage, attitude);
    }

    private static Vector3d angularImpulse(ShipFlightState.Burn burn, Vector3dc center) {
        return new Vector3d(burn.rcsMoment()).sub(center.cross(burn.rcsImpulse(), new Vector3d())).add(burn.wheelImpulse());
    }

    private static void assertRcsSettlement(ShipDesign design, ShipFlightState state, ShipFlightState.Burn burn, double startingFuel) {
        var force = new Vector3d();
        var moment = new Vector3d();
        double used = 0;
        for (var thruster : ShipRcs.mounts(design, StagePerformance.tankGroups(design))) {
            double openSeconds = state.rcsOpenings()[thruster.index()] * STEP;
            force.fma(thruster.thrust() * openSeconds, thruster.direction());
            moment.fma(thruster.thrust() * openSeconds, thruster.moment());
            used += thruster.fuelFlow() * openSeconds;
        }
        assertEquals(0, force.distance(burn.rcsImpulse()), 1e-9);
        assertEquals(0, moment.distance(burn.rcsMoment()), 1e-9);
        assertEquals(startingFuel - used, state.remainingFuel(), 1e-9);
    }

    @Test
    public void manualRcsProducesBothSignsOfEachTorqueAtTheLiveCenterOfMass() {
        var design = quadDesign();
        var state = new ShipFlightState(design, ShipPropellantData.EMPTY, new BitSet(), 0);
        var expected = new Vector3d(1_400, 2_800, 1_400);
        int[] positiveKeys = {PITCH_DOWN, YAW_LEFT, ROLL_RIGHT};
        int[] negativeKeys = {ShipFlightInput.PITCH_UP, ShipFlightInput.YAW_RIGHT, ShipFlightInput.ROLL_LEFT};
        var geometricCenter = new Vector3d(0.5, 0.5, 0.5);
        var cached = state.attitudeRcs(0);
        for (var center : List.of(geometricCenter, new Vector3d(0.5, 0.6, 0.5), new Vector3d(0.6, 0.6, 0.6))) {
            var restored = new ShipFlightState(design, state.savePropellant(), new BitSet(), 0);
            var torque = restored.attitudeRcs(0);
            assertEquals(0, torque.positive().distance(expected), 1);
            assertEquals(0, torque.negative().distance(expected), 1);
            assertEquals(cached, torque);
            for (int axis = 0; axis < 3; axis++) {
                for (int sense : new int[]{-1, 1}) {
                    int keys = (sense > 0 ? positiveKeys : negativeKeys)[axis];
                    var command = steering(state, center, keys, true, AttitudeMode.MANUAL, new Vector3d(), 10_000);
                    var burn = state.burn(0, 0, STEP, 0, 0, command);

                    assertSame(cached, state.attitudeRcs(0));
                    var actualTorque = angularImpulse(burn, center).div(STEP);
                    var expectedTorque = new Vector3d().setComponent(axis, sense * expected.get(axis));
                    assertEquals(0, actualTorque.distance(expectedTorque), 1);
                    assertEquals(0, burn.rcsImpulse().length() / STEP, 0.01);
                    assertTrue(Arrays.stream(state.rcsOpenings()).anyMatch(opening -> opening > 0.9));
                }
            }
        }
    }

    @Test
    public void rcsAuthorityRefreshesAfterFuelLossRefillAndStaging() {
        var design = quadDesign();
        var fuel = ShipPropellantData.encode(new double[]{100, 0.001, 0.001, 0.001});
        var state = new ShipFlightState(design, new ShipPropellantData(fuel, ShipPropellantData.EMPTY.electric()),
                new BitSet(), 0);
        var full = state.attitudeRcs(0);
        assertEquals(2_800, full.positive().y(), 1);

        var center = new Vector3d(0.5, 0.5, 0.5);
        var command = steering(state, center, TRANSLATE_UP, true, AttitudeMode.MANUAL, new Vector3d());
        state.burn(0, 0, STEP, 0, 0, command);
        var remainingFuel = state.savePropellant().fuel();
        assertTrue(remainingFuel.getDouble(0) > 0);
        for (int node = 1; node < design.nodes().size(); node++) {
            assertEquals(0, remainingFuel.getDouble(node), 0);
        }
        var singleQuad = state.attitudeRcs(0);
        assertEquals(AttitudeRateController.JetTorque.NONE, singleQuad);

        var fragmentDesign = new ShipDesign(List.of(design.nodes().getFirst()), List.of(), 1);
        var fragment = state.fragment(fragmentDesign, List.of(0), new int[]{0, -1, -1, -1}, 0, ShipDockingState.EMPTY);
        assertEquals(singleQuad, fragment.attitudeRcs(0));

        state.refillPropellant();
        assertEquals(full, state.attitudeRcs(0));

        var damaged = new ShipFlightState(design, state.savePropellant(), bits(1, 2, 3), 0);
        damaged.refillPropellant();
        assertEquals(singleQuad, damaged.attitudeRcs(0));
    }

    private static ShipDesign quadDesign() {
        return new ShipDesign(List.of(
                node(new BlockPos(2, 0, 0), -1, List.of(), quad(Direction.Axis.X)),
                node(new BlockPos(-2, 0, 0), -1, List.of(), quad(Direction.Axis.X)),
                node(new BlockPos(0, 0, 2), -1, List.of(), quad(Direction.Axis.Z)),
                node(new BlockPos(0, 0, -2), -1, List.of(), quad(Direction.Axis.Z))),
                List.of(link(1, true), link(2, true), link(3, true)), 2);
    }

    private static List<PartRcsThruster> quad(Direction.Axis mountingAxis) {
        var performance = new PartRcsThruster.Performance(350, 220, 0);
        return Arrays.stream(Direction.values()).filter(exhaust -> exhaust.getAxis() != mountingAxis)
                .map(exhaust -> new PartRcsThruster(outlet(exhaust), performance)).toList();
    }

    private static ShipDesign.Node node(int index, int stage, List<PartEngine> engines, List<PartRcsThruster> rcs) {
        return node(new BlockPos(index, 0, 0), stage, engines, rcs);
    }

    private static ShipDesign.Node node(BlockPos position, int stage, List<PartEngine> engines, List<PartRcsThruster> rcs) {
        var sample = PartFixtures.box(new BlockPos(1, 1, 1));
        var props = new BlockPartProperties(60, Map.of(ResourceLocation.parse("blockspaceprogram:fuel"), 100.0),
                0, 0, 0, 1, 0, 100, 0, 8);
        var part = new Part(sample.size(), props, sample.centerOfMass(), sample.inertia(),
                engines.isEmpty() ? Set.of() : Set.of(PartType.ENGINE), List.of(), engines, Optional.empty(),
                Optional.empty(), List.of(), rcs, List.of());
        return new ShipDesign.Node(part, new PartPose(position.multiply(4), PartPose.ROOT.rotation()), stage);
    }

    private static ShipDesign.Link link(int node, boolean separates) {
        var first = new ShipDesign.Endpoint(0, -1, Direction.EAST, new Vec3(1, 0.5, 0.5));
        var second = new ShipDesign.Endpoint(node, -1, Direction.WEST, new Vec3(0, 0.5, 0.5));
        return new ShipDesign.Link(first, second, true, separates, separates ? 1 : -1);
    }

    private static PartEngine engine(Direction exhaust, double power) {
        return new PartEngine(outlet(exhaust), new EnginePerformance(1_000, 250, 200), power);
    }

    private static PartRcsThruster thruster(Direction exhaust, double power) {
        return new PartRcsThruster(outlet(exhaust), new PartRcsThruster.Performance(400, 200, power));
    }

    private static PartEngine.Outlet outlet(Direction exhaust) {
        return new PartEngine.Outlet(new Vec3(0.5, 0.5, 0.5).relative(exhaust, 0.5), exhaust);
    }

    private static BitSet bits(int... indices) {
        var bits = new BitSet();
        for (int index : indices) {
            bits.set(index);
        }
        return bits;
    }
}
