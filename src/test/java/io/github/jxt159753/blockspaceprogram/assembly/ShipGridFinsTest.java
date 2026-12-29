package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.serialization.JsonOps;
import io.github.jxt159753.blockspaceprogram.part.GridFinBlock;
import io.github.jxt159753.blockspaceprogram.part.PartSummary;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ShipGridFinsTest {
    private static BlockState fin;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        var blocks = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        blocks.unfreeze();
        try {
            fin = Registry.register(blocks, "bsp_test:grid_fin", new GridFinBlock(BlockBehaviour.Properties.of()))
                    .defaultBlockState();
        } finally {
            blocks.freeze();
        }
    }

    @Test
    public void assemblyCapturesTheInboardLowerEdgeAndRotatesItWithTheHull() {
        for (var facing : Direction.Plane.HORIZONTAL) {
            var summary = design(facing).nodes().getFirst().hull().summary();
            var encoded = PartSummary.CODEC.encodeStart(JsonOps.INSTANCE, summary).getOrThrow();
            var saved = PartSummary.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow();
            assertEquals(summary.gridFins(), saved.gridFins());
            var mount = saved.gridFins().getFirst();
            assertEquals(new Vec3(0.5, 0, 0.5).relative(facing, -0.5), mount.hinge());
            assertEquals(facing.getCounterClockWise(), mount.axis());
            assertEquals(facing, mount.facing());
            assertEquals(1, mount.performance().area(), 0);
            assertEquals(1.5, mount.performance().dragCoefficient(), 0);
            assertEquals(0.6, mount.performance().controlCoefficient(), 0);
            assertEquals(1.5, mount.performance().deploySeconds(), 0);
            var rotation = PartPose.align(Direction.UP, Direction.NORTH, Direction.UP, Direction.EAST);
            var rotated = saved.rotateYaw(rotation).gridFins().getFirst();
            assertEquals(rotation.rotate(facing), rotated.facing());
            assertEquals(rotation.rotate(mount.axis()), rotated.axis());
            assertEquals(0, PartPose.rotate(rotation, mount.hinge()).distanceTo(rotated.hinge()), 1e-9);
        }
    }

    @Test
    public void savedProfileIsIndependentOfDefaultsAndInvalidGeometryIsRejected() {
        var summary = design(Direction.NORTH).nodes().getFirst().hull().summary();
        var encoded = PartSummary.CODEC.encodeStart(JsonOps.INSTANCE, summary).getOrThrow().getAsJsonObject();
        var mount = encoded.getAsJsonArray("grid_fins").get(0).getAsJsonObject();
        var profile = mount.getAsJsonObject("performance");
        profile.addProperty("area", 2.5);
        profile.addProperty("drag_coefficient", 0.75);
        profile.addProperty("control_coefficient", 0);
        profile.addProperty("deploy_seconds", 3);
        var saved = PartSummary.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow();
        var performance = saved.gridFins().getFirst().performance();
        assertEquals(2.5, performance.area(), 0);
        assertEquals(0.75, performance.dragCoefficient(), 0);
        assertEquals(0, performance.controlCoefficient(), 0);
        assertEquals(3, performance.deploySeconds(), 0);
        profile.addProperty("deploy_seconds", 0);
        assertFalse(PartSummary.CODEC.parse(JsonOps.INSTANCE, encoded).isSuccess());
        profile.addProperty("deploy_seconds", 3);
        mount.addProperty("axis", "south");
        assertFalse(PartSummary.CODEC.parse(JsonOps.INSTANCE, encoded).isSuccess());
        encoded.remove("grid_fins");
        assertTrue(PartSummary.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow().gridFins().isEmpty());
    }

    @Test
    public void dockingAndSeparationPreserveTheStrokeOfEachNode() {
        var first = design(Direction.NORTH);
        var second = design(Direction.SOUTH);
        var deploying = new ShipGridFins(first, true);
        var folded = new ShipGridFins(second, false);
        deploying.advance(false, 0.375);
        var combined = new ShipDesign(List.of(first.nodes().getFirst(), ShipDesign.Node.hull(
                second.nodes().getFirst().hull(), BlockPos.ZERO.above())), List.of(), 1);
        var docked = new ShipGridFins(combined, false);
        docked.inherit(deploying, 0);
        docked.inherit(folded, 1);
        assertTrue(docked.deployed());
        assertEquals(0.84375, docked.progress(0), 1e-9);
        assertEquals(0, docked.progress(1), 0);
        docked.advance(true, 0.375);
        var detached = new ShipGridFins(second, false);
        detached.inheritFragment(docked, new int[]{-1, 0});
        assertTrue(detached.deployed());
        assertEquals(0.15625, detached.progress(0), 1e-9);
    }

    @Test
    public void foldedCellKeepsItsSixProjectionsAndDamageRemovesDeployedForces() {
        var design = design(Direction.NORTH);
        var projection = ShipAerodynamics.project(design, i -> false);
        for (var side : AeroProjection.Side.values()) assertEquals(1, projection.area(side), 1e-9);
        var fins = new ShipGridFins(design, false);
        var damage = new BitSet();
        var folded = step(fins, damage, false);
        assertEquals(0, folded.drag().lengthSquared(), 0);
        assertTrue(folded.actuators().isEmpty());
        assertFalse(fins.deployed());
        for (int tick = 0; tick < 50; tick++) step(fins, damage, true);
        assertTrue(fins.deployed());
        var deployed = step(fins, damage, true);
        assertEquals(75, deployed.drag().y(), 1e-9);
        assertEquals(1, deployed.actuators().size());
        assertEquals(0, deployed.actuators().getFirst().part());
        assertEquals(30, deployed.actuators().getFirst().lateral().length(), 1e-9);
        assertEquals(0, step(fins, damage, false).drag().lengthSquared(), 0);
        damage.set(0);
        var broken = step(fins, damage, true);
        assertEquals(0, broken.drag().lengthSquared(), 0);
        assertEquals(0, broken.moment().lengthSquared(), 0);
        assertTrue(broken.actuators().isEmpty());
    }

    @Test
    public void heavyStageGetsMorePitchTorqueThroughTheAllocatorWithoutChangingDrag() {
        var blocks = new HashMap<BlockPos, BlockState>();
        for (var facing : Direction.Plane.HORIZONTAL) {
            blocks.put(BlockPos.ZERO.relative(facing, 3), fin.setValue(BlockStateProperties.HORIZONTAL_FACING, facing));
        }
        var hull = HullRegion.capture(blocks, BlockPos.ZERO);
        var design = new ShipDesign(List.of(ShipDesign.Node.hull(hull, BlockPos.ZERO)), List.of(), 1);
        var fins = new ShipGridFins(design, true);
        var center = new Vector3d(0.5, -8.075, 0.5);
        // Four open fins, 8 m above the mass center. One opposing pair can pitch the stage.
        for (double scale : new double[]{1, GridFinAerodynamics.controlMultiplier(12_000, 4_000, 4)}) {
            var loads = fins.step(true, false, 0.05, 1, new Quaterniond(), new Vector3d(0, -80, 0),
                    new Vector3d(), center, new BitSet(), null, scale);
            assertEquals(4, loads.actuators().size());
            assertEquals(19_200, loads.drag().y(), 1e-8);
            assertEquals(0, loads.moment().length(), 1e-8);
            var torques = loads.actuators().stream().map(fin -> fin.torque(center)).toList();
            var authority = new AttitudeRateController.Authority(new Matrix3d().scaling(300_000),
                    new Quaterniond(), 0, AttitudeRateController.JetTorque.NONE, 1, torques);
            assertEquals(0.1024 * scale, authority.axis(0, 1), 1e-9);
            var allocated = RcsAllocator.allocate(List.of(), new Vector3d(), new Vector3d(200_000, 0, 0),
                    0, loads.actuators(), center);
            assertEquals(30_720 * scale, allocated.torque().x(), 0.1);
            assertEquals(0, allocated.torque().y(), 0.1);
        }
    }

    @Test
    public void changingTargetsMidStrokeDoesNotDesynchronizeClientAndPhysics() {
        var design = design(Direction.SOUTH);
        var flight = new ShipGridFins(design, false);
        var client = new ShipGridFins(design, false);
        for (int tick = 0; tick < 80; tick++) {
            flight.step(true, tick > 30, 0.05, 1, new Quaterniond(), new Vector3d(0, -10, 0),
                    new Vector3d(), new Vector3d(), new BitSet());
            client.advance(flight.deployed(), 0.02);
            client.advance(flight.deployed(), 0.03);
            assertEquals(flight.progress(0), client.progress(0), 1e-9);
        }
        assertEquals(0, client.progress(0), 0);
    }

    @Test
    public void articulatedFinRoutesDragAndControlThroughItsCurrentFrame() {
        var fins = new ShipGridFins(design(Direction.NORTH), true);
        var frame = new JointFrames.Frame(new Vector3d(3, 0, 0), new Quaterniond().rotateY(Math.PI / 2));
        var body = new JointDynamics.Body(frame, 50, new Vector3d(), new Matrix3d());
        var dynamics = new JointDynamics(List.of(body), new int[]{0});
        var result = fins.step(true, false, 0.05, 1, new Quaterniond(), new Vector3d(0, -10, 0),
                new Vector3d(), new Vector3d(), new BitSet(), dynamics, 1);
        var expected = frame.point(fins.mounts().getFirst().center(1));
        assertEquals(0, expected.distance(result.actuators().getFirst().point()), 1e-9);
        assertEquals(75 * 0.05, dynamics.load(0).linear(body).y(), 1e-9);
        assertEquals(30, result.actuators().getFirst().lateral().z(), 1e-9);
    }

    private static ShipDesign design(Direction facing) {
        var hull = HullRegion.capture(Map.of(BlockPos.ZERO, fin.setValue(BlockStateProperties.HORIZONTAL_FACING, facing)),
                BlockPos.ZERO);
        return new ShipDesign(List.of(ShipDesign.Node.hull(hull, BlockPos.ZERO)), List.of(), 1);
    }

    private static ShipGridFins.Forces step(ShipGridFins fins, BitSet damage, boolean atmosphere) {
        return fins.step(atmosphere, false, 0.05, 1, new Quaterniond(), new Vector3d(0, -10, 0),
                new Vector3d(), new Vector3d(), damage);
    }
}
