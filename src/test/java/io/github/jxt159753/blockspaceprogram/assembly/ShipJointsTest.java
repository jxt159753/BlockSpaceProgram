package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.mojang.serialization.JsonOps;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor.Grid;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor.Settings;
import io.github.jxt159753.blockspaceprogram.part.JointBlock;
import io.github.jxt159753.blockspaceprogram.part.JointPerformance;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock;
import io.github.jxt159753.blockspaceprogram.part.SlideRailBlock;
import io.netty.buffer.Unpooled;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import org.joml.Vector3d;
import org.junit.BeforeClass;
import org.junit.Test;

public class ShipJointsTest {
    private static BlockState hinge;
    private static BlockState bearing;
    private static BlockState separator;
    private static BlockState strut;
    private static BlockState rail;
    private static BlockState carriage;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        var registry = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        registry.unfreeze();
        try {
            hinge = Registry.register(registry, "bsp_test:joint_hinge",
                    new JointBlock.Hinge(BlockBehaviour.Properties.of())).defaultBlockState();
            bearing = Registry.register(registry, "bsp_test:joint_bearing",
                    new JointBlock(BlockBehaviour.Properties.of())).defaultBlockState();
            strut = Registry.register(registry, "bsp_test:strut",
                    new JointBlock.Strut(BlockBehaviour.Properties.of())).defaultBlockState();
            rail = Registry.register(registry, "bsp_test:rail", new SlideRailBlock(BlockBehaviour.Properties.of()))
                    .defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
            carriage = Registry.register(registry, "bsp_test:carriage",
                    new JointBlock.Carriage(BlockBehaviour.Properties.of())).defaultBlockState();
            separator = Registry.register(registry, "bsp_test:joint_separator",
                    new PartConnectorBlock(BlockBehaviour.Properties.of(), PartConnector.Kind.SEPARATION)).defaultBlockState();
        } finally {
            registry.freeze();
        }
    }

    @Test
    public void bearingCarriesASidewaysStrutAndItsPayloadThroughTheTurn() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        blocks.put(BlockPos.ZERO, bearing);
        blocks.put(BlockPos.ZERO.above(), JointBlock.withFacing(strut, Direction.EAST));
        blocks.put(BlockPos.ZERO.above().east(), Blocks.IRON_BLOCK.defaultBlockState());
        var layout = build(blocks);
        assertNull(layout.error());
        var design = layout.design();
        assertTrue(design.isValidLayout());
        assertEquals(3, ShipJoints.segments(design).size());
        var joints = ShipJoints.connections(design);
        assertEquals(2, joints.size());
        var turn = joints.getFirst();
        var slide = joints.getLast();
        assertTrue(turn.joint().bearing());
        assertEquals(new Vec3(0.5, 1, 0.5), turn.joint().origin());
        assertEquals(new Vec3(1, 1.5, 0.5), slide.joint().origin());
        assertEquals(turn.active(), slide.base());
        assertEquals(turn.active(), slide.motorNode(design));
        assertEquals(Direction.EAST, slide.joint().axis());
        assertTrue(new JointPreview(design, turn).moves(slide.active()));
        assertFalse(new JointPreview(design, slide).moves(turn.active()));

        // The tip moves east before the turn, and north after a positive quarter turn about Y.
        var tip = new Vector3d(1.5, 1.5, 0.5);
        var straight = JointFrames.inShip(design, List.of(0.0, 2.0));
        var turned = JointFrames.inShip(design, List.of(90.0, 2.0));
        var retracted = JointFrames.inShip(design, List.of(90.0, 0.0));
        assertEquals(0, straight.at(slide.active()).point(tip).distance(3.5, 1.5, 0.5), 1e-9);
        assertEquals(0, turned.at(slide.active()).point(tip).distance(0.5, 1.5, -2.5), 1e-9);
        assertEquals(0, retracted.at(slide.active()).point(tip).distance(0.5, 1.5, -0.5), 1e-9);
        assertEquals(0, turned.at(turn.base()).point(tip).distance(tip), 1e-9);
    }

    @Test
    public void hingeAtTheStrutTipUsesTheRotatedAxisAndTheExtendedPivot() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        blocks.put(BlockPos.ZERO, bearing);
        blocks.put(BlockPos.ZERO.above(), JointBlock.withFacing(strut, Direction.EAST));
        blocks.put(BlockPos.ZERO.above().east(), hinge);
        blocks.put(BlockPos.ZERO.above(2).east(), Blocks.IRON_BLOCK.defaultBlockState());
        var layout = build(blocks);
        assertNull(layout.error());
        var design = layout.design();
        var joints = ShipJoints.connections(design);
        assertEquals(3, joints.size());
        var wrist = joints.getLast();
        assertEquals(joints.get(1).active(), wrist.base());
        var pose = JointFrames.inShip(design, List.of(90.0, 2.0, 90.0));
        var pivot = JointFrames.pivot(wrist.joint());
        assertEquals(0, pose.at(wrist.base()).point(pivot).distance(0.5, 1.5, -2.5), 1e-9);
        assertEquals(0, pose.at(wrist.active()).point(pivot).distance(0.5, 1.5, -2.5), 1e-9);
        var load = pose.at(wrist.active()).point(new Vector3d(1.5, 2.5, 0.5));
        assertEquals(0, load.distance(1.5, 1.5, -2.5), 1e-9);
    }

    @Test
    public void quarterTurnsKeepTheHingedBlockOnGridForEveryMounting() {
        for (var facing : Direction.values()) {
            for (var axis : Direction.Axis.values()) {
                if (axis == facing.getAxis()) continue;
                var state = JointBlock.withFacing(hinge, facing).setValue(BlockStateProperties.AXIS, axis);
                var cell = BlockPos.ZERO.relative(facing);
                var layout = build(Map.of(BlockPos.ZERO, state, cell, Blocks.IRON_BLOCK.defaultBlockState()));
                assertNull(layout.error());
                var design = layout.design();
                var link = ShipJoints.connections(design).getFirst();
                var preview = new JointPreview(design, link);
                var load = new Vector3d(cell.getX() + 0.5, cell.getY() + 0.5, cell.getZ() + 0.5);
                var side = link.joint().axis().getNormal().cross(facing.getNormal());
                for (int sign : new int[]{-1, 1}) {
                    double angle = sign * 90.0;
                    var expected = new Vector3d(0.5 + sign * side.getX(), 0.5 + sign * side.getY(), 0.5 + sign * side.getZ());
                    var frames = JointFrames.inShip(design, List.of(angle));
                    assertEquals(0, frames.at(link.active()).point(load).distance(expected), 1e-9);
                    preview.move(angle);
                    assertEquals(0, preview.frame().point(load).distance(expected), 1e-9);
                    assertTrue(preview.collisions().isEmpty());
                }
            }
        }
    }

    @Test
    public void parallelStrutsShareTheWholeCutWithoutRequiringACommonLine() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int x = 0; x < 3; x++) {
            blocks.put(new BlockPos(x, 0, 0), x == 1 ? Blocks.STONE.defaultBlockState() : strut);
            blocks.put(new BlockPos(x, 1, 0), Blocks.IRON_BLOCK.defaultBlockState());
        }
        var layout = build(blocks);
        assertNull(layout.error());
        var links = ShipJoints.connections(layout.design());
        assertEquals(1, links.size());
        var joint = links.getFirst().joint();
        assertEquals(Direction.UP, joint.axis());
        assertEquals(2, joint.blocks().size());
        assertEquals(100_000, joint.performance().maxEffort(), 0);
        assertEquals(400, joint.performance().power(), 0);
        assertEquals(0.5, joint.speed(), 0);
        assertEquals(3, joint.target(), 0);
        assertEquals(0, joint.performance().clampTarget(-1), 0);
        assertTrue(layout.design().isValidLayout());

        var down = JointBlock.withFacing(strut, Direction.DOWN);
        var reversed = build(Map.of(BlockPos.ZERO, down, BlockPos.ZERO.below(), Blocks.STONE.defaultBlockState()));
        assertEquals(Direction.DOWN, ShipJoints.connections(reversed.design()).getFirst().joint().axis());
    }

    @Test
    public void slidingDoorCutsAtTheBackAndStoresItsTravelInTheShip() {
        var blocks = track();
        for (int x = 4; x <= 5; x++) {
            blocks.put(new BlockPos(x, 0, 1), Blocks.IRON_BLOCK.defaultBlockState());
            blocks.put(new BlockPos(x, 1, 1), Blocks.IRON_BLOCK.defaultBlockState());
        }
        var layout = build(blocks);
        assertNull(layout.error());
        var design = layout.design();
        var link = ShipJoints.connections(design).getFirst();
        var joint = link.joint();
        assertEquals(4, design.links().get(link.link()).cutFaces().size());
        assertEquals(link.active(), link.motorNode(design));
        assertEquals(4, design.nodes().get(link.active()).hull().size());
        assertEquals(12, design.nodes().get(link.base()).hull().size());
        assertEquals(List.of(new BlockPos(4, 1, 0)), joint.blocks());
        assertEquals(Direction.EAST, joint.axis());
        assertEquals(JointPerformance.CARRIAGE.withTravel(-4, 5, 5), joint.performance());
        assertEquals(5, joint.target(), 0);
        assertTrue(design.isValidLayout());
        var saved = ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, design).getOrThrow();
        assertEquals(design, ShipDesign.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow());
    }

    @Test
    public void carriagesNeedMatchingRailsAndUseTheFartherEndOfTheirSharedRange() {
        var blocks = track();
        blocks.put(new BlockPos(5, 1, 0), carriage);
        blocks.put(new BlockPos(7, 0, 0), rail.setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
        var layout = build(blocks);
        assertNull(layout.error());
        var joint = ShipJoints.connections(layout.design()).getFirst().joint();
        assertEquals(100_000, joint.performance().maxEffort(), 0);
        assertEquals(1, joint.speed(), 0);
        assertEquals(-4, joint.target(), 0);
        assertEquals(1, joint.performance().max().orElseThrow(), 0);

        // An ineligible carriage inside a valid cut is just part of the door.
        blocks.put(new BlockPos(4, 1, 0), JointBlock.Axial.turnAxis(carriage));
        var single = ShipJoints.connections(build(blocks).design()).getFirst().joint();
        assertEquals(1, single.blocks().size());
        assertEquals(-5, single.target(), 0);
        blocks.put(new BlockPos(5, 0, 0), Blocks.STONE.defaultBlockState());
        var plain = build(blocks);
        assertNull(plain.error());
        assertEquals(1, plain.design().nodes().size());
        assertTrue(ShipJoints.connections(plain.design()).isEmpty());
        assertEquals(Direction.DOWN, JointBlock.output(carriage));
        assertEquals(Direction.Axis.Y, JointBlock.withFacing(carriage, Direction.EAST).getValue(BlockStateProperties.AXIS));
    }

    @Test
    public void trackStopsAtAnotherHullNodeEvenWhenRailsContinueInTheSameDirection() {
        var blocks = track();
        blocks.put(new BlockPos(2, -1, 0), separator.setValue(BlockStateProperties.FACING, Direction.EAST));
        blocks.put(new BlockPos(3, -1, 0), Blocks.STONE.defaultBlockState());
        var layout = build(blocks);
        assertNull(layout.error());
        var joint = ShipJoints.connections(layout.design()).getFirst().joint();
        assertEquals(-1, joint.performance().min().orElseThrow(), 0);
        assertEquals(5, joint.performance().max().orElseThrow(), 0);
        assertTrue(layout.design().isValidLayout());
    }

    @Test
    public void verticalTrackUsesThePositiveAxisEvenWhenTheCarriageIsInTheFirstNode() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var side = JointBlock.withFacing(carriage, Direction.WEST);
        blocks.put(BlockPos.ZERO, side);
        for (int y = -1; y <= 1; y++) {
            blocks.put(new BlockPos(1, y, 0), rail.setValue(BlockStateProperties.AXIS, Direction.Axis.Y));
        }
        var layout = build(blocks);
        assertNull(layout.error());
        var link = ShipJoints.connections(layout.design()).getFirst();
        assertEquals(Direction.UP, link.joint().axis());
        assertEquals(1, link.joint().target(), 0);
        assertEquals(1, layout.design().nodes().get(link.active()).hull().size());
        assertEquals(3, layout.design().nodes().get(link.base()).hull().size());
        assertTrue(layout.design().isValidLayout());
    }

    @Test
    public void editingOnlyTheTrackRecalculatesLimitsAndPreservesExplicitSettings() {
        var source = build(track()).design();
        var grid = new Grid(source);
        var edits = Map.of(new BlockPos(6, 0, 0), Blocks.STONE.defaultBlockState());
        var result = AssemblyHullEditor.apply(grid, Settings.fromBlueprint(grid), edits, 32);
        assertNull(result.error());
        var joint = ShipJoints.connections(result.design()).getFirst().joint();
        assertEquals(JointPerformance.CARRIAGE.withTravel(-4, 1, -4), joint.performance());
        assertEquals(-4, joint.target(), 0);

        var link = source.links().getFirst();
        var old = link.joint();
        var preset = new ShipJoint(old.firstIsBase(), old.axis(), old.origin(), old.blocks(), old.performance(), 3, 0.4, 2);
        var custom = new Grid(new ShipDesign(source.nodes(), List.of(link.withJoint(preset)), source.stageCount()));
        var updated = AssemblyHullEditor.apply(custom, Settings.fromBlueprint(custom), edits, 32);
        var retained = ShipJoints.connections(updated.design()).getFirst().joint();
        assertEquals(1, retained.target(), 0);
        assertEquals(0.4, retained.speed(), 0);
        assertEquals(2, retained.controlGroup());
    }

    private static Map<BlockPos, BlockState> track() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int x = 0; x < 10; x++) {
            blocks.put(new BlockPos(x, 0, 0), rail);
        }
        blocks.put(new BlockPos(4, 1, 0), carriage);
        blocks.put(new BlockPos(5, 1, 0), Blocks.IRON_BLOCK.defaultBlockState());
        return blocks;
    }

    @Test
    public void doorUsesOneActiveLinkAcrossTheEntirePlane() {
        var layout = build(door());
        assertNull(layout.error());
        var design = layout.design();
        var joint = ShipJoints.connections(design).getFirst();
        assertEquals(1, joint.number());
        assertEquals(Direction.EAST, joint.joint().axis());
        assertEquals(new Vec3(1.5, 1.5, 0.5), joint.joint().origin());
        assertEquals(2, ShipJoints.segments(design).size());
        assertEquals(9, design.nodes().get(joint.active()).hull().size());
        var link = design.links().get(joint.link());
        assertEquals(9, link.cutFaces().size());
        assertFalse(link.separable());
        assertEquals(-1, link.separationStage());
        assertEquals(StagePerformance.tankGroups(design)[joint.base()], StagePerformance.tankGroups(design)[joint.active()]);
        assertTrue(layout.interstages().isEmpty());
    }

    @Test
    public void sidePillarShowsTheContactPathAroundTheJoint() {
        var blocks = door();
        blocks.put(new BlockPos(1, 1, -1), Blocks.IRON_BLOCK.defaultBlockState());
        blocks.put(new BlockPos(1, 1, -2), Blocks.IRON_BLOCK.defaultBlockState());
        blocks.put(new BlockPos(1, 2, -2), Blocks.IRON_BLOCK.defaultBlockState());
        blocks.put(new BlockPos(0, 2, -2), Blocks.IRON_BLOCK.defaultBlockState());
        blocks.put(new BlockPos(0, 2, -1), Blocks.IRON_BLOCK.defaultBlockState());
        var result = build(blocks);
        assertEquals("joint_bypass", problem(result));
        assertTrue(result.diagnostics().getFirst().faces().contains(new ShipDesign.CutFace(new BlockPos(1, 1, -1), Direction.NORTH)));
        assertTrue(result.diagnostics().getFirst().faces().contains(new ShipDesign.CutFace(new BlockPos(0, 2, -1), Direction.SOUTH)));
        assertNotNull(result.design());
        var packet = new AssemblyNetworking.State(1, 1, result.design(), "", 0, result.error(), 0, 0,
                Map.of(), Map.of(), result.diagnostics(), Map.of());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            AssemblyNetworking.State.CODEC.encode(buffer, packet);
            assertEquals(packet, AssemblyNetworking.State.CODEC.decode(buffer));
        } finally {
            buffer.release();
        }
    }

    @Test
    public void pillarFlushWithTheDoorContinuesTheCutPlane() {
        var blocks = door();
        blocks.put(new BlockPos(1, 1, -1), Blocks.IRON_BLOCK.defaultBlockState());
        blocks.put(new BlockPos(1, 2, -1), Blocks.IRON_BLOCK.defaultBlockState());
        var layout = build(blocks);
        assertNull(layout.error());
        assertEquals(10, layout.design().links().getFirst().cutFaces().size());
    }

    @Test
    public void coaxialHingesCombineAndInvalidMarkersShowTheCut() {
        var blocks = door();
        for (int x = 0; x < 3; x++) {
            blocks.put(new BlockPos(x, 1, 0), hinge);
        }
        var combined = build(blocks);
        assertNull(combined.error());
        assertEquals(1, ShipJoints.connections(combined.design()).size());
        var joint = ShipJoints.connections(combined.design()).getFirst().joint();
        assertEquals(300_000, joint.performance().maxEffort(), 0);
        assertEquals(600, joint.performance().power(), 0);
        assertEquals(3, joint.blocks().size());
        assertEquals(new Vec3(1.5, 1.5, 0.5), joint.origin());

        var misaligned = new BlockPos(2, 1, 0);
        blocks.put(misaligned, JointBlock.Hinge.turnAxis(hinge));
        assertEquals("joint_alignment", problem(build(blocks)));
        blocks.put(misaligned, separator);
        assertEquals("joint_separator", problem(build(blocks)));
    }

    @Test
    public void faceToFaceHingesHaveParallelButDistinctAxes() {
        var blocks = door();
        blocks.put(new BlockPos(1, 2, 0), JointBlock.withFacing(hinge, Direction.DOWN));
        assertEquals("joint_alignment", problem(build(blocks)));
    }

    @Test
    public void twoSeparateCutPatchesCannotLinkTheSameRigidSegments() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int x = 0; x < 3; x++) {
            blocks.put(new BlockPos(x, 0, 1), Blocks.STONE.defaultBlockState());
            blocks.put(new BlockPos(x, 1, -1), Blocks.STONE.defaultBlockState());
        }
        for (int x : List.of(0, 2)) {
            blocks.put(new BlockPos(x, 0, 0), bearing);
            blocks.put(new BlockPos(x, 1, 0), Blocks.STONE.defaultBlockState());
        }
        assertEquals("joint_cycle", problem(build(blocks)));
        blocks.put(new BlockPos(2, 0, 0), separator);
        assertEquals("joint_bypass", problem(build(blocks)));
    }

    @Test
    public void crossingSeparatorDoesNotSplitACoaxialJointBetweenTheSameRigidSegments() {
        var blocks = door();
        for (int x = 0; x < 3; x++) {
            blocks.put(new BlockPos(x, 1, 0), hinge);
        }
        blocks.put(new BlockPos(0, 0, 1), separator.setValue(BlockStateProperties.FACING, Direction.EAST));
        var layout = build(blocks);
        assertNull(layout.error());
        assertEquals(4, layout.design().hullNodeCount());
        assertEquals(2, ShipJoints.segments(layout.design()).size());
        assertEquals(1, ShipJoints.connections(layout.design()).size());
        assertEquals(300_000, ShipJoints.connections(layout.design()).getFirst().joint().performance().maxEffort(), 0);
        assertTrue(layout.design().isValidLayout());
    }

    @Test
    public void bearingsWithEmptyOutputsDoNotCountTowardTheLimit() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int x = 0; x < 34; x++) {
            blocks.put(new BlockPos(x, 0, 0), Blocks.STONE.defaultBlockState());
            if ((x & 1) == 0) {
                blocks.put(new BlockPos(x, 1, 0), bearing);
                blocks.put(new BlockPos(x, 2, 0), Blocks.STONE.defaultBlockState());
            }
        }
        assertEquals("joint_limit", problem(build(blocks)));
        blocks.remove(new BlockPos(32, 2, 0));
        var result = build(blocks);
        assertNull(result.error());
        var joints = ShipJoints.connections(result.design());
        assertEquals(IntStream.rangeClosed(1, 16).boxed().toList(), joints.stream().map(ShipJoints.Connection::number).toList());
        assertEquals(17, ShipJoints.segments(result.design()).size());
    }

    @Test
    public void codecsKeepActualPerformanceAndAllowLayoutsWithoutJoints() {
        var design = build(door()).design();
        var saved = ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, design).getOrThrow();
        assertEquals(design, ShipDesign.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow());
        var draft = new AssemblyDraft(design, false);
        assertEquals(draft, AssemblyDraft.SERIALIZER.read(new AttachmentHolder() {},
                AssemblyDraft.SERIALIZER.write(draft, RegistryAccess.EMPTY), RegistryAccess.EMPTY));
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            ShipDesign.FLIGHT_STREAM_CODEC.encode(buffer, design);
            assertEquals(design, ShipDesign.FLIGHT_STREAM_CODEC.decode(buffer));
        } finally {
            buffer.release();
        }
        var profile = JointPerformance.CODEC.encodeStart(JsonOps.INSTANCE, JointPerformance.HINGE).getOrThrow().getAsJsonObject();
        profile.addProperty("min", 180);
        assertTrue(JointPerformance.CODEC.parse(JsonOps.INSTANCE, profile).error().isPresent());
        profile.addProperty("kind", "linear");
        profile.addProperty("min", 0);
        profile.addProperty("max", 1);
        profile.addProperty("default_target", 0.5);
        profile.addProperty("max_force", 1000);
        profile.remove("max_torque");
        assertEquals(1000, JointPerformance.CODEC.parse(JsonOps.INSTANCE, profile).getOrThrow().maxEffort(), 0);

        var stone = build(Map.of(BlockPos.ZERO, Blocks.STONE.defaultBlockState())).design();
        assertEquals(stone, ShipDesign.CODEC.parse(NbtOps.INSTANCE, ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, stone).getOrThrow())
                .getOrThrow());
    }

    @Test
    public void editingAndRotatingABlueprintKeepsTheMatchingJointSettings() {
        var source = build(Map.of(BlockPos.ZERO, hinge, BlockPos.ZERO.above(), Blocks.STONE.defaultBlockState())).design();
        var link = source.links().getFirst();
        var joint = link.joint();
        var preset = new ShipJoint(joint.firstIsBase(), joint.axis(), joint.origin(), joint.blocks(),
                joint.performance(), 42, 12, 3);
        source = new ShipDesign(source.nodes(), List.of(link.withJoint(preset)), source.stageCount());
        var result = AssemblyHullEditor.apply(new Grid(source), Settings.fromBlueprint(new Grid(source)),
                Map.of(BlockPos.ZERO.west(), Blocks.STONE.defaultBlockState()), 32);
        assertNull(result.error());
        var rebuilt = ShipJoints.connections(result.design()).getFirst().joint();
        assertEquals(preset.target(), rebuilt.target(), 0);
        assertEquals(12, rebuilt.speed(), 0);
        assertEquals(3, rebuilt.controlGroup());

        var target = build(Map.of(BlockPos.ZERO, Blocks.STONE.defaultBlockState())).design();
        var grid = new Grid(target);
        var request = new BlueprintInsertion.Request(BlockPos.ZERO, Direction.EAST, Direction.DOWN, 1, 1);
        var blueprint = new BlueprintInsertion.Source(source);
        var preview = BlueprintInsertion.preview(grid, blueprint, request, true, 32, RegistryAccess.EMPTY);
        assertNull(preview.error());
        var pose = preview.copies().getFirst();
        var inserted = BlueprintInsertion.insert(grid, Settings.fromBlueprint(grid), blueprint, request, 32, RegistryAccess.EMPTY);
        assertNull(inserted.error());
        var moving = ShipJoints.connections(inserted.design()).getFirst().joint();
        var axis = pose.rotation().rotate(preset.axis());
        assertEquals(axis.getAxis(), moving.axis().getAxis());
        assertEquals(pose.point(preset.origin()), moving.origin());
        assertEquals(axis == moving.axis() ? 42 : -42, moving.target(), 0);
        assertEquals(3, moving.controlGroup());
        assertTrue(inserted.design().isValidLayout());
    }

    @Test
    public void jointSettingsRejectForgedRangesAndSurviveReopening() {
        var design = build(door()).design();
        assertEquals(design, JointControl.settings(design, 1, -91, 15, 1, 0));
        assertEquals(design, JointControl.settings(design, 1, 60, 31, 1, 0));
        assertEquals(design, JointControl.settings(design, 1, 60, 15, 5, 0));
        assertEquals(design, JointControl.settings(design, 1, 60, 15, 1, 3));
        assertEquals(design, JointControl.settings(design, 1, Double.NaN, 15, 1, 0));
        var edited = JointControl.settings(design, 1, 60, 15, 1, 0);
        var link = ShipJoints.connections(edited).getFirst().joint();
        assertEquals(60, link.target(), 0);
        assertEquals(15, link.speed(), 0);
        assertEquals(1, link.controlGroup());
        assertEquals(edited, ShipDesign.CODEC.parse(NbtOps.INSTANCE,
                ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, edited).getOrThrow()).getOrThrow());
    }

    @Test
    public void previewDetectsFoldedDoorWithoutBlockingTheSavedPose() {
        var design = build(door()).design();
        var link = ShipJoints.connections(design).getFirst();
        var preview = new JointPreview(design, link);
        assertTrue(preview.moves(link.active()));
        assertFalse(preview.moves(link.base()));
        assertTrue(preview.collisions().isEmpty());
        preview.move(-90);
        assertTrue(preview.collisions().isEmpty());
        preview.move(90);
        assertFalse(preview.collisions().isEmpty());
        preview.move(0);
        assertTrue(preview.collisions().isEmpty());
        assertTrue(design.isValidLayout());
    }

    @Test
    public void groupToggleUsesCommandedPresetAndSendsOnlyChangedStates() {
        var design = JointControl.settings(build(door()).design(), 1, 60, 15, 1, 0);
        var links = ShipJoints.connections(design);
        var stowed = new ShipJoints.Reading(1, 0, 0, 15, 0, false, false);
        var deploying = new ShipJoints.Reading(1, 30, 60, 15, 0, true, false);
        assertTrue(JointControl.toPreset(links, List.of(stowed)));
        assertFalse(JointControl.toPreset(links, List.of(deploying)));
        var unchanged = new ShipJoints.Reading(2, 10, 10, 5, 0, false, false);
        var delta = JointNetworking.changes(33, List.of(stowed, unchanged), List.of(deploying, unchanged));
        assertFalse(delta.replace());
        assertEquals(List.of(deploying), delta.changes());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            JointNetworking.Update.CODEC.encode(buffer, delta);
            assertEquals(delta, JointNetworking.Update.CODEC.decode(buffer));
        } finally {
            buffer.release();
        }
    }

    @Test
    public void signedBearingSpeedSurvivesBlueprintCodecAndAxisReversal() {
        var design = build(Map.of(BlockPos.ZERO, bearing, BlockPos.ZERO.above(), Blocks.STONE.defaultBlockState())).design();
        assertEquals(design, JointControl.settings(design, 1, 90, 20, 3, 6));
        var edited = JointControl.settings(design, 1, 90, 20, 3, -3);
        var joint = ShipJoints.connections(edited).getFirst().joint();
        assertEquals(-3, joint.spinRpm(), 0);
        var persisted = ShipJoint.CODEC.encodeStart(JsonOps.INSTANCE, joint).getOrThrow().getAsJsonObject();
        assertEquals(joint, ShipJoint.CODEC.parse(JsonOps.INSTANCE, persisted).getOrThrow());
        persisted.remove("spin_rpm");
        assertEquals(0, ShipJoint.CODEC.parse(JsonOps.INSTANCE, persisted).getOrThrow().spinRpm(), 0);
        assertEquals(3, joint.withSettingsFrom(joint, false, true, false).spinRpm(), 0);
    }

    private static Map<BlockPos, BlockState> door() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (var block : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(2, 2, 2))) {
            blocks.put(block.immutable(), Blocks.IRON_BLOCK.defaultBlockState());
        }
        blocks.put(new BlockPos(1, 1, 0), hinge);
        return blocks;
    }

    private static HullAssembly.Layout build(Map<BlockPos, BlockState> blocks) {
        return HullAssembly.build(blocks, BlockPos.ZERO, Vec3.atCenterOf(BlockPos.ZERO), HullAssembly.AttachedParts.EMPTY,
                Map.of(), 384, ShipDesign.MAX_HULL_NODES, false, false, (marker, shell, cells, blocked) -> {});
    }

    private static String problem(HullAssembly.Layout layout) {
        assertNotNull(layout.error());
        return ((TranslatableContents) layout.error().getContents()).getKey().replace("assembly.blockspaceprogram.", "");
    }
}
