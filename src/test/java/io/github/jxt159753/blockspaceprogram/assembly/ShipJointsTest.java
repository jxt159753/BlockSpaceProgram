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
import io.netty.buffer.Unpooled;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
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
import org.junit.BeforeClass;
import org.junit.Test;

public class ShipJointsTest {
    private static BlockState hinge;
    private static BlockState bearing;
    private static BlockState separator;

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
            separator = Registry.register(registry, "bsp_test:joint_separator",
                    new PartConnectorBlock(BlockBehaviour.Properties.of(), PartConnector.Kind.SEPARATION)).defaultBlockState();
        } finally {
            registry.freeze();
        }
    }

    @Test
    public void doorUsesOneActiveLinkAcrossTheEntirePlane() {
        var layout = build(door());
        assertNull(layout.error());
        var design = layout.design();
        var joint = ShipJoints.connections(design).getFirst();
        assertEquals(1, joint.number());
        assertEquals(Direction.EAST, joint.joint().axis());
        assertEquals(new Vec3(1.5, 2, 0.5), joint.joint().origin());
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
        assertTrue(result.jointHighlights().contains(new ShipDesign.CutFace(new BlockPos(1, 1, -1), Direction.NORTH)));
        assertTrue(result.jointHighlights().contains(new ShipDesign.CutFace(new BlockPos(0, 2, -1), Direction.SOUTH)));
        assertNotNull(result.design());
        var packet = new AssemblyNetworking.State(1, 1, result.design(), "", 0, result.error(), 0, 0,
                Map.of(), Map.of(), List.of(), Map.of(), result.jointHighlights());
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
        assertEquals(new Vec3(1.5, 2, 0.5), joint.origin());

        var misaligned = new BlockPos(2, 1, 0);
        blocks.put(misaligned, JointBlock.Hinge.turnAxis(hinge));
        assertEquals("joint_alignment", problem(build(blocks)));
        blocks.put(misaligned, separator);
        assertEquals("joint_separator", problem(build(blocks)));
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
                Map.of(), 384, ShipDesign.MAX_HULL_NODES, false, false, UnaryOperator.identity(), (marker, shell, cells, blocked) -> {});
    }

    private static String problem(HullAssembly.Layout layout) {
        assertNotNull(layout.error());
        return ((TranslatableContents) layout.error().getContents()).getKey().replace("assembly.blockspaceprogram.", "");
    }
}
