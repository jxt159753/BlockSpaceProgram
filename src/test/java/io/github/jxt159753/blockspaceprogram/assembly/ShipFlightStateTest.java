package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.BakedPart;
import io.github.jxt159753.blockspaceprogram.part.BlockPartProperties;
import io.github.jxt159753.blockspaceprogram.part.EnginePerformance;
import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import io.github.jxt159753.blockspaceprogram.part.PartRcsThruster;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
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
        var initial = state.attitudeRcs(10, center, 0);
        assertEquals(400, initial.positive().y(), 0.05);
        assertSame(initial, state.attitudeRcs(11, new Vector3d(center).add(0.1, 0, 0), 0));

        var torque = new Vector3d(0, 400, 0);
        var command = state.rcsCommand(11, center, new Vector3d(), torque, 0);
        assertEquals(2, command.firings().size());
        state.burn(0, 0, 0.05, new Vector3d(), new Vector3d(), command.firings(), new Vector3d(), new Vector3d(),
                ShipFlightState.PowerStep.OFF);
        assertEquals(0, state.remainingElectric(), 0);
        assertSame(initial, state.attitudeRcs(11, center, 0));
        assertEquals(0, state.attitudeRcs(12, center, 0).positive().y(), 0);
        var remaining = state.rcsCommand(12, center, new Vector3d(), torque, 0);
        assertEquals(1, remaining.firings().size());
        assertEquals(1, remaining.firings().getFirst().thruster().part());
    }

    private static ShipDesign.Node node(int index, int stage, List<PartEngine> engines, List<PartRcsThruster> rcs) {
        var sample = BakedPart.bake(Map.of(BlockPos.ZERO, Blocks.STONE.defaultBlockState())).orElseThrow();
        var props = new BlockPartProperties(60, Map.of(ResourceLocation.parse("blockspaceprogram:fuel"), 100.0),
                0, 0, 0, 1, 0, 100, 0, 8);
        var part = new BakedPart(sample.geometry(), props, sample.centerOfMass(), sample.inertia(),
                engines.isEmpty() ? Set.of() : Set.of(PartType.ENGINE), 1, List.of(), engines, Optional.empty(),
                Optional.empty(), List.of(), rcs);
        return new ShipDesign.Node(part, new PartPose(new BlockPos(index * 4, 0, 0), PartPose.ROOT.rotation()), stage);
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
