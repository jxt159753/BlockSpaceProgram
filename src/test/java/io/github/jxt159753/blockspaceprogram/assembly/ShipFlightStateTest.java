package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.assembly.ShipEngineControl.Change;
import io.github.jxt159753.blockspaceprogram.assembly.ShipEngineControl.Status;
import io.github.jxt159753.blockspaceprogram.assembly.ShipEngineControl.Target;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import io.github.jxt159753.blockspaceprogram.part.EnginePerformance;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import io.github.jxt159753.blockspaceprogram.part.PartRcsThruster;
import io.github.jxt159753.blockspaceprogram.part.PartType;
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
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ShipFlightStateTest {
    @BeforeClass
    public static void bootstrap() throws ReflectiveOperationException {
        ShipDockingTest.bootstrap();
    }

    @AfterClass
    public static void unloadConfig() {
        ShipDockingTest.unloadConfig();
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
        var impulse = new Vector3d();
        state.burn(1, 0, 0.05, impulse, new Vector3d(), List.of(), new Vector3d(), new Vector3d(), ShipFlightState.PowerStep.OFF);

        // Node 1 has no fuel in its segment. Nodes 2 and 3 are waiting for ignition and damaged, respectively.
        // Only indices 0 and 70 are chemical engines with both ignition and fuel.
        assertEquals(bits(0, 70), state.firingEngines());
        assertEquals(new Vector3d(-50, 50, 0), impulse);

        state.burn(0, 0, 0.05, new Vector3d(), new Vector3d(), List.of(), new Vector3d(), new Vector3d(), ShipFlightState.PowerStep.OFF);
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
        var impulse = new Vector3d();
        state.burn(0.5, 0, 1, impulse, new Vector3d(), List.of(), new Vector3d(), new Vector3d(), ShipFlightState.PowerStep.OFF);
        assertEquals(650, impulse.y, 1e-9);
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
        var thrusters = ShipRcs.mounts(design, StagePerformance.tankGroups(design));
        var firings = thrusters.stream().map(thruster -> new ShipRcs.Firing(thruster, 0.5)).toList();
        var impulse = new Vector3d();
        state.burn(0, 0, 0.05, new Vector3d(), new Vector3d(), firings, impulse, new Vector3d(), ShipFlightState.PowerStep.OFF);
        assertArrayEquals(new double[]{0, 0.5, 0, 0}, state.rcsOpenings(), 0);
        assertEquals(new Vector3d(0, 10, 0), impulse);

        state.burn(0, 0, 0.05, new Vector3d(), new Vector3d(), List.of(), new Vector3d(), new Vector3d(), ShipFlightState.PowerStep.OFF);
        assertArrayEquals(new double[4], state.rcsOpenings(), 0);
    }

    @Test
    public void rcsSupplyChangesUpdateAuthorityAndAllocationOnTheNextTick() {
        var electric = thruster(Direction.NORTH, 20);
        var chemical = thruster(Direction.SOUTH, 0);
        var design = new ShipDesign(List.of(
                node(0, -1, List.of(), List.of(electric)),
                node(1, -1, List.of(), List.of(chemical))), List.of(link(1, false)), 1);
        var fuel = ShipPropellantData.encode(new double[]{100, 100});
        var charge = ShipPropellantData.encode(new double[]{0.1, 0});
        var state = new ShipFlightState(design, new ShipPropellantData(fuel, charge), new BitSet(), 0);
        var center = new Vector3d(1, 0.5, 0.5);
        var initial = state.attitudeRcs(10, 0);
        assertEquals(400, initial.positive().y(), 0.05);
        assertSame(initial, state.attitudeRcs(11, 0));

        var torque = new Vector3d(0, 400, 0);
        var command = state.rcsCommand(11, center, new Vector3d(), torque, 0);
        assertEquals(2, command.firings().size());
        state.burn(0, 0, 0.05, new Vector3d(), new Vector3d(), command.firings(), new Vector3d(), new Vector3d(),
                ShipFlightState.PowerStep.OFF);
        assertEquals(0, state.remainingElectric(), 0);
        assertSame(initial, state.attitudeRcs(11, 0));
        assertEquals(0, state.attitudeRcs(12, 0).positive().y(), 0);
        var remaining = state.rcsCommand(12, center, new Vector3d(), torque, 0);
        assertEquals(1, remaining.firings().size());
        assertEquals(1, remaining.firings().getFirst().thruster().part());
    }

    @Test
    public void manualRcsProducesBothSignsOfEachTorqueAtTheLiveCenterOfMass() {
        var design = quadDesign();
        var state = new ShipFlightState(design, ShipPropellantData.EMPTY, new BitSet(), 0);
        var controls = new ShipFlightControls();
        var rotation = new Quaterniond();
        controls.setAttitudeMode(ShipFlightControl.AttitudeMode.MANUAL, rotation);
        controls.setRcs(true);
        var inertia = new Matrix3d().scaling(10_000);
        var limits = new AttitudeRateController.Limits(Math.toRadians(5), Math.toRadians(90));
        var expected = new Vector3d(1_400, 2_800, 1_400);
        int[] positiveKeys = {ShipFlightInput.PITCH_DOWN, ShipFlightInput.YAW_LEFT, ShipFlightInput.ROLL_RIGHT};
        int[] negativeKeys = {ShipFlightInput.PITCH_UP, ShipFlightInput.YAW_RIGHT, ShipFlightInput.ROLL_LEFT};
        var geometricCenter = new Vector3d(0.5, 0.5, 0.5);
        var cached = state.attitudeRcs(0, 0);
        long tick = 1;
        for (var center : List.of(geometricCenter, new Vector3d(0.5, 0.6, 0.5), new Vector3d(0.6, 0.6, 0.6))) {
            var restored = new ShipFlightState(design, state.savePropellant(), new BitSet(), 0);
            var torque = restored.attitudeRcs(tick, 0);
            assertEquals(0, torque.positive().distance(expected), 1);
            assertEquals(0, torque.negative().distance(expected), 1);
            assertEquals(cached, torque);
            for (int axis = 0; axis < 3; axis++) {
                for (int sense : new int[]{-1, 1}) {
                    assertSame(cached, state.attitudeRcs(tick, 0));
                    var authority = new AttitudeRateController.Authority(inertia, rotation, 0, cached);
                    int keys = (sense > 0 ? positiveKeys : negativeKeys)[axis];
                    var requested = inertia.transform(controls.resolveAttitudeAcceleration(keys, rotation,
                            new Vector3d(0, 1, 0), new Vector3d(), new Vector3d(), 0.05, limits, authority));
                    var command = state.rcsCommand(tick++, center, controls.resolveTranslation(keys), requested, 0);
                    var impulse = new Vector3d();
                    var moment = new Vector3d();
                    state.burn(0, 0, 0.05, new Vector3d(), new Vector3d(), command.firings(), impulse, moment,
                            ShipFlightState.PowerStep.OFF);

                    var actualTorque = moment.sub(center.cross(impulse, new Vector3d())).div(0.05);
                    var expectedTorque = new Vector3d().setComponent(axis, sense * expected.get(axis));
                    assertEquals(0, actualTorque.distance(expectedTorque), 1);
                    assertEquals(0, impulse.div(0.05).length(), 0.01);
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
        var full = state.attitudeRcs(0, 0);
        assertEquals(2_800, full.positive().y(), 1);

        var mounts = ShipRcs.mounts(design, StagePerformance.tankGroups(design));
        var firings = mounts.stream().map(mount -> new ShipRcs.Firing(mount, 1)).toList();
        state.burn(0, 0, 0.05, new Vector3d(), new Vector3d(), firings, new Vector3d(), new Vector3d(),
                ShipFlightState.PowerStep.OFF);
        var remainingFuel = state.savePropellant().fuel();
        assertTrue(remainingFuel.getDouble(0) > 0);
        for (int node = 1; node < design.nodes().size(); node++) {
            assertEquals(0, remainingFuel.getDouble(node), 0);
        }
        assertSame(full, state.attitudeRcs(0, 0));
        var singleQuad = state.attitudeRcs(1, 0);
        assertEquals(AttitudeRateController.JetTorque.NONE, singleQuad);

        var fragmentDesign = new ShipDesign(List.of(design.nodes().getFirst()), List.of(), 1);
        var fragment = state.fragment(fragmentDesign, List.of(0), new int[]{0, -1, -1, -1}, 0, ShipDockingState.EMPTY);
        assertEquals(singleQuad, fragment.attitudeRcs(1, 0));

        state.refillPropellant();
        assertSame(singleQuad, state.attitudeRcs(1, 0));
        assertEquals(full, state.attitudeRcs(2, 0));

        var damaged = new ShipFlightState(design, state.savePropellant(), bits(1, 2, 3), 0);
        damaged.refillPropellant();
        assertEquals(singleQuad, damaged.attitudeRcs(2, 0));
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
