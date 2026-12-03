package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.github.jxt159753.blockspaceprogram.part.ProceduralTank;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class HullRegionTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void encodesPaletteAndPositionsBeyondTheBakingRange() {
        var origin = new BlockPos(10, 50, 4);
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        blocks.put(origin, Blocks.SMOOTH_STONE.defaultBlockState());
        blocks.put(origin.offset(-20, 15, 35), Blocks.SMOOTH_STONE.defaultBlockState());
        blocks.put(origin.offset(11, -12, -7), Blocks.OAK_DOOR.defaultBlockState().setValue(BlockStateProperties.OPEN, true));
        var region = HullRegion.capture(blocks, origin);
        var encoded = (CompoundTag) HullRegion.CODEC.encodeStart(NbtOps.INSTANCE, region).getOrThrow();
        assertEquals(2, encoded.getList("palette", Tag.TAG_COMPOUND).size());
        assertEquals(3, encoded.getLongArray("positions").length);
        assertEquals(3, encoded.getIntArray("indices").length);

        var decoded = HullRegion.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow();
        var states = new LinkedHashMap<BlockPos, BlockState>();
        decoded.forEach((pos, material) -> states.put(origin.offset(pos), material.state()));
        assertEquals(blocks, states);
        assertEquals(region, decoded);
        assertEquals(region.bounds(), decoded.bounds());
        assertEquals(region.mass(), decoded.mass(), 0);

        encoded.putIntArray("indices", new int[]{0, 8, 1});
        assertTrue(HullRegion.CODEC.parse(NbtOps.INSTANCE, encoded).error().isPresent());
    }

    @Test
    public void readsLegacySavedBlueprintAndFlightLayoutWithoutHullFields() {
        var pod = commandPod();
        var legacyNode = new CompoundTag();
        legacyNode.put("part", Part.CODEC.encodeStart(NbtOps.INSTANCE, pod).getOrThrow());
        legacyNode.put("pose", PartPose.CODEC.encodeStart(NbtOps.INSTANCE, PartPose.ROOT).getOrThrow());
        var legacy = new CompoundTag();
        var nodes = new ListTag();
        nodes.add(legacyNode);
        legacy.put("nodes", nodes);
        legacy.put("links", new ListTag());
        legacy.putInt("stages", 1);

        var expected = new ShipDesign(List.of(new ShipDesign.Node(pod, PartPose.ROOT, -1)), List.of(), 1);
        assertEquals(0, expected.hullBlockCount());
        assertEquals(expected, ShipDesign.CODEC.parse(NbtOps.INSTANCE, legacy).getOrThrow());
        assertEquals(expected, ShipDesign.FLIGHT_CODEC.parse(NbtOps.INSTANCE, legacy).getOrThrow());
        assertEquals(legacy, ShipDesign.FLIGHT_CODEC.encodeStart(NbtOps.INSTANCE, expected).getOrThrow());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        var updated = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            ShipDesign.STREAM_CODEC.encode(buffer, expected);
            ShipDesign.FLIGHT_STREAM_CODEC.encode(updated, expected);
            assertTrue(ByteBufUtil.equals(buffer, updated));
            var legacyNetworkDesign = ShipDesign.STREAM_CODEC.decode(new RegistryFriendlyByteBuf(buffer.duplicate(), RegistryAccess.EMPTY));
            assertEquals(legacyNetworkDesign, ShipDesign.FLIGHT_STREAM_CODEC.decode(buffer));
            assertFalse(buffer.isReadable());
        } finally {
            buffer.release();
            updated.release();
        }
    }

    @Test
    public void preservesHullInBlueprintAndCountsItsMassWithoutConsumingAPartSlot() {
        var codec = ShipDesign.CODEC;
        var podPose = new PartPose(new BlockPos(0, 0, -4), PartPose.ROOT.rotation());
        var pod = new ShipDesign.Node(commandPod(), podPose, -1);
        var hull = HullRegion.capture(Map.of(BlockPos.ZERO, Blocks.SMOOTH_STONE.defaultBlockState()), BlockPos.ZERO);
        var node = ShipDesign.Node.hull(hull, BlockPos.ZERO);
        var connection = new ShipDesign.Link(new ShipDesign.Endpoint(1, -1, Direction.NORTH, new Vec3(0.5, 0.5, 0)),
                new ShipDesign.Endpoint(0, -1, Direction.SOUTH, new Vec3(0.5, 0.5, 1)), true, false, -1);
        var design = new ShipDesign(List.of(pod, node), List.of(connection), 1);
        assertEquals(1, design.partCount());
        assertEquals(pod.dryMass() + hull.mass(), design.fullMass(), 0);
        assertTrue(design.isValidLayout());
        assertTrue(design.isValid());

        Tag saved = codec.encodeStart(NbtOps.INSTANCE, design).getOrThrow();
        assertEquals(ShipDesign.FLIGHT_CODEC.encodeStart(NbtOps.INSTANCE, design).getOrThrow(), saved);
        assertEquals(design, codec.parse(NbtOps.INSTANCE, saved).getOrThrow());
        assertEquals(design, ShipDesign.FLIGHT_CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            ShipDesign.FLIGHT_STREAM_CODEC.encode(buffer, design);
            assertEquals(design, ShipDesign.FLIGHT_STREAM_CODEC.decode(buffer));
            assertFalse(buffer.isReadable());
        } finally {
            buffer.release();
        }

        var legacySaved = ((CompoundTag) saved).copy();
        legacySaved.getList("nodes", Tag.TAG_COMPOUND).getCompound(1).getCompound("hull").remove("summary");
        var legacy = codec.parse(NbtOps.INSTANCE, legacySaved).getOrThrow();
        assertEquals(design.fullMass(), legacy.fullMass(), 0);
        assertEquals(design.links(), legacy.links());
        assertTrue(legacy.nodes().get(1).engines().isEmpty());
        assertEquals(legacy, ShipDesign.FLIGHT_CODEC.parse(NbtOps.INSTANCE, legacySaved).getOrThrow());
    }

    @Test
    public void validatesTemplateSeparatorsOnTheHullFace() {
        var command = new ShipDesign.Node(commandPod(), new PartPose(new BlockPos(0, 0, -4), PartPose.ROOT.rotation()), -1);
        var hull = ShipDesign.Node.hull(HullRegion.capture(Map.of(BlockPos.ZERO, Blocks.SMOOTH_STONE.defaultBlockState()),
                BlockPos.ZERO), BlockPos.ZERO);
        var separator = new PartConnector(PartConnector.Kind.SEPARATION, new Vec3(0, 0.5, 0.5), Direction.WEST, 1, 1);
        var packed = new ShipDesign.Node(commandPod(separator),
                new PartPose(new BlockPos(4, 0, 0), PartPose.ROOT.rotation()), -1);
        var fixed = new ShipDesign.Link(new ShipDesign.Endpoint(1, -1, Direction.NORTH, new Vec3(0.5, 0.5, 0)),
                new ShipDesign.Endpoint(0, -1, Direction.SOUTH, new Vec3(0.5, 0.5, 1)), true, false, -1);
        var hullFace = new ShipDesign.Endpoint(1, -1, Direction.EAST, new Vec3(1, 0.5, 0.5));
        var packedFace = new ShipDesign.Endpoint(2, 0, Direction.WEST, separator.center());
        var nodes = List.of(command, hull, packed);
        var initial = new ShipDesign(nodes, List.of(fixed, new ShipDesign.Link(hullFace, packedFace, true, true, 0)), 1);
        var staged = HullAssembly.defaultStages(initial);
        assertTrue(staged.isValid());
        assertEquals(2, staged.stageCount());
        assertEquals(1, staged.links().getLast().separationStage());
        assertEquals(staged, ShipDesign.CODEC.parse(NbtOps.INSTANCE,
                ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, staged).getOrThrow()).getOrThrow());

        var noActions = new AssemblyNetworking.NodeStages(-1, -1);
        var stages = List.of(noActions, noActions, noActions);
        var confirmed = new AssemblyNetworking.ConfirmHull(1, 1, 3, stages, List.of(-1, 2), Map.of()).apply(staged);
        assertEquals(new ShipDesign(staged.nodes(), staged.moveSeparator(1, 2).links(), 3), confirmed);
        assertTrue(confirmed.isValid());
        assertNull(new AssemblyNetworking.ConfirmHull(1, 1, 2, stages, List.of(-1, 2), Map.of()).apply(staged));
        assertNull(new AssemblyNetworking.ConfirmHull(1, 1, 3, stages, List.of(1, 2), Map.of()).apply(staged));
        assertNull(new AssemblyNetworking.ConfirmHull(1, 1, 3, stages.subList(0, 2), List.of(-1, 2), Map.of()).apply(staged));

        var falseContact = new ShipDesign.Endpoint(2, 0, Direction.WEST, new Vec3(0, 0.25, 0.5));
        var invalid = new ShipDesign(nodes, List.of(fixed, new ShipDesign.Link(hullFace, falseContact, true, true, 1)), 2);
        assertTrue(ShipDesign.FLIGHT_CODEC.encodeStart(NbtOps.INSTANCE, invalid).error().isPresent());
    }

    @Test
    public void preservesBothHullNodesAndTheirDockingLink() {
        var codec = ShipDesign.CODEC;
        var portEast = new PartConnector(PartConnector.Kind.DOCKING, new Vec3(1, 0.5, 0.5), Direction.EAST, 1, 1, 4);
        var portWest = new PartConnector(PartConnector.Kind.DOCKING, new Vec3(0, 0.5, 0.5), Direction.WEST, 1, 1, 4);
        var first = new ShipDesign.Node(commandPod(portEast), PartPose.ROOT, -1);
        var second = new ShipDesign.Node(commandPod(portWest), new PartPose(new BlockPos(4, 0, 0), PartPose.ROOT.rotation()), -1);
        var stone = Blocks.SMOOTH_STONE.defaultBlockState();
        var hull = HullRegion.capture(Map.of(BlockPos.ZERO, stone, BlockPos.ZERO.above(), stone), BlockPos.ZERO);
        var firstHull = ShipDesign.Node.hull(hull, new BlockPos(0, 0, 1));
        var secondHull = ShipDesign.Node.hull(hull, new BlockPos(1, 0, 1));
        var left = new ShipDesign.Link(new ShipDesign.Endpoint(2, -1, Direction.NORTH, new Vec3(0.5, 0.5, 0)),
                new ShipDesign.Endpoint(0, -1, Direction.SOUTH, new Vec3(0.5, 0.5, 1)), true, false, -1);
        var right = left.withNodes(3, 1);
        var dock = new ShipDesign.Link(new ShipDesign.Endpoint(0, 0, Direction.EAST, portEast.center()),
                new ShipDesign.Endpoint(1, 0, Direction.WEST, portWest.center()), false, true, -1);
        var design = new ShipDesign(List.of(first, second, firstHull, secondHull), List.of(left, right, dock), 2);
        Tag saved = codec.encodeStart(NbtOps.INSTANCE, design).getOrThrow();
        var decoded = codec.parse(NbtOps.INSTANCE, saved).getOrThrow();
        assertEquals(design, decoded);
        assertEquals(4, decoded.hullBlockCount());
    }

    @Test
    public void rejectsLegacyPartsInMixedLayoutsWithoutReturningAPartialShip() {
        var hull = blueprintWithHull(Map.of(BlockPos.ZERO, Blocks.SMOOTH_STONE.defaultBlockState()));
        var bottom = hullRequest(BlockPos.ZERO, Direction.DOWN, Direction.UP, -1, 1);
        var design = ShipPlacement.place(hull, PartFixtures.box(new BlockPos(1, 1, 1)), bottom).design();
        var saved = (CompoundTag) ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, design).getOrThrow();
        var nodes = saved.getList("nodes", Tag.TAG_COMPOUND);
        var oldPart = nodes.getCompound(nodes.size() - 1).getCompound("part");
        assertTrue(oldPart.contains("size"));
        oldPart.remove("size");
        oldPart.put("blocks", new ListTag());

        assertTrue(ShipDesign.CODEC.parse(NbtOps.INSTANCE, saved).resultOrPartial().isEmpty());
        assertTrue(ShipDesign.FLIGHT_CODEC.parse(NbtOps.INSTANCE, saved).resultOrPartial().isEmpty());
    }

    @Test
    public void mountsOnAnExposedHullFaceAndChecksFullCoverageAndCollisionCells() {
        var stone = Blocks.SMOOTH_STONE.defaultBlockState();
        var design = blueprintWithHull(Map.of(BlockPos.ZERO, stone, BlockPos.ZERO.east(), stone,
                BlockPos.ZERO.east().below(), stone));
        var bottom = hullRequest(BlockPos.ZERO, Direction.DOWN, Direction.UP, -1, 1);
        var result = ShipPlacement.place(design, commandPod(), bottom);
        assertNull(result.error());
        assertTrue(result.design().isValid());
        assertFalse(result.design().links().getLast().separable());
        assertEquals(PartPose.ROOT, result.design().remove(1).nodes().getFirst().pose());
        assertTrue(result.design().remove(1).isValid());

        var tank = ProceduralTank.create(2, 2, 4, DyeColor.WHITE).bake(ShellMaterial.get(ShellMaterial.Kind.TANK));
        var narrow = ShipPlacement.place(design, tank, bottom);
        assertNull(narrow.error());
        assertEquals(1, narrow.candidates().size());
        var wide = PartFixtures.box(new BlockPos(3, 1, 1));
        assertEquals("hull_collision", ShipPlacement.place(design, wide, bottom).error());
        var covered = hullRequest(BlockPos.ZERO, Direction.EAST, Direction.WEST, -1, 1);
        assertEquals("hull_face_blocked", ShipPlacement.place(design, commandPod(), covered).error());
    }

    @Test
    public void placesHullSymmetryAsOneEditAndRejectsTheWholeGroupWhenBlocked() {
        var stone = Blocks.SMOOTH_STONE.defaultBlockState();
        var east = new BlockPos(2, 0, 0);
        var design = blueprintWithHull(Map.of(BlockPos.ZERO, stone, BlockPos.ZERO.east(), stone, east, stone));
        var booster = commandPod();
        var request = hullRequest(east, Direction.EAST, Direction.WEST, -1, 2);
        var result = ShipPlacement.place(design, booster, request);
        assertNull(result.error());
        assertEquals(List.of(new BlockPos(12, 0, 0), new BlockPos(0, 0, 4)),
                result.candidates().stream().map(node -> node.pose().origin()).toList());
        assertTrue(result.design().isValid());
        assertEquals(3, result.design().links().size());

        var blocker = ShipPlacement.place(design, booster, hullRequest(BlockPos.ZERO, Direction.WEST, Direction.WEST, -1, 1));
        assertNull(blocker.error());
        var blocked = ShipPlacement.place(blocker.design(), booster, request);
        assertEquals("hull_face_blocked", blocked.error());
        assertEquals(blocker.design(), blocked.design());
        assertEquals(result.candidates(), blocked.candidates());
    }

    @Test
    public void canAttachToATemplatePartInAnEmptyCellInsideHullBounds() {
        var stone = Blocks.SMOOTH_STONE.defaultBlockState();
        var design = blueprintWithHull(Map.of(BlockPos.ZERO, stone, BlockPos.ZERO.east(), stone,
                new BlockPos(2, 0, 0), stone, new BlockPos(2, 0, -1), stone));
        var request = new ShipPlacement.Request(0, -1, -1, Direction.EAST, Direction.WEST,
                new Vec3(1, 0.5, -0.5), 0, 1);
        var result = ShipPlacement.place(design, commandPod(), request);
        assertNull(result.error());
        assertTrue(result.design().isValid());
    }

    @Test
    public void savesAndSynchronizes8192HullBlocksWithinTheLayoutBudget() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (var cell : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(31, 7, 31))) {
            blocks.put(cell.immutable(), Blocks.SMOOTH_STONE.defaultBlockState());
        }
        var design = blueprintWithHull(blocks);
        assertEquals(8192, design.hullBlockCount());
        var registries = RegistryAccess.EMPTY;
        var holder = new AttachmentHolder() {};
        var draft = new AssemblyDraft(design, false);
        Tag tag = AssemblyDraft.SERIALIZER.write(draft, registries);
        assertEquals(draft, AssemblyDraft.SERIALIZER.read(holder, tag, registries));

        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
        try {
            buffer.writeNbt(tag);
            assertTrue(buffer.readableBytes() < ShipDesign.MAX_FLIGHT_LAYOUT_BYTES);
            buffer.clear();
            var state = new AssemblyNetworking.State(1, 2, design, "", 0, null, 0, 0, Map.of(), Map.of());
            AssemblyNetworking.State.CODEC.encode(buffer, state);
            assertTrue(buffer.readableBytes() < ShipDesign.MAX_FLIGHT_LAYOUT_BYTES);
            assertEquals(state, AssemblyNetworking.State.CODEC.decode(buffer));
            assertFalse(buffer.isReadable());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void hullPreviewSynchronizesOptionalFairingSeams() {
        var seams = Map.of(new BlockPos(-2, 7, 6), Axis.Z, new BlockPos(1, 2, -5), Axis.Y);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            var state = new AssemblyNetworking.State(1, 2, ShipDesign.EMPTY, "", 0, null, 0, 0, seams, Map.of());
            AssemblyNetworking.State.CODEC.encode(buffer, state);
            assertEquals(state, AssemblyNetworking.State.CODEC.decode(buffer));
            assertFalse(buffer.isReadable());
        } finally {
            buffer.release();
        }
        var requestBuffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (var choices : List.of(Map.<BlockPos, Axis>of(), seams)) {
                var request = new AssemblyNetworking.ConfirmHull(1, 2, 3,
                        List.of(new AssemblyNetworking.NodeStages(0, -1)), List.of(2), choices);
                AssemblyNetworking.ConfirmHull.CODEC.encode(requestBuffer, request);
                assertEquals(request, AssemblyNetworking.ConfirmHull.CODEC.decode(requestBuffer));
                assertFalse(requestBuffer.isReadable());
                requestBuffer.clear();
            }
        } finally {
            requestBuffer.release();
        }
    }

    @Test
    public void chargesForPlacementsInsteadOfOccupiedCells() {
        assertEquals(1, LaunchPayment.blockItemCount(Blocks.SMOOTH_STONE.defaultBlockState()));
        assertEquals(2, LaunchPayment.blockItemCount(Blocks.SMOOTH_STONE_SLAB.defaultBlockState()
                .setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE)));
        assertEquals(3, LaunchPayment.blockItemCount(Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 3)));
        assertEquals(8, LaunchPayment.blockItemCount(Blocks.SNOW.defaultBlockState().setValue(BlockStateProperties.LAYERS, 8)));
        assertEquals(2, LaunchPayment.blockItemCount(Blocks.TURTLE_EGG.defaultBlockState().setValue(BlockStateProperties.EGGS, 2)));
        assertEquals(3, LaunchPayment.blockItemCount(Blocks.SEA_PICKLE.defaultBlockState().setValue(BlockStateProperties.PICKLES, 3)));
        assertEquals(3, LaunchPayment.blockItemCount(Blocks.PINK_PETALS.defaultBlockState().setValue(BlockStateProperties.FLOWER_AMOUNT, 3)));
        assertEquals(2, LaunchPayment.blockItemCount(Blocks.GLOW_LICHEN.defaultBlockState()
                .setValue(BlockStateProperties.UP, true).setValue(BlockStateProperties.DOWN, true)));
        assertEquals(1, LaunchPayment.blockItemCount(Blocks.OAK_DOOR.defaultBlockState()));
        assertEquals(0, LaunchPayment.blockItemCount(Blocks.OAK_DOOR.defaultBlockState()
                .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER)));
        assertEquals(0, LaunchPayment.blockItemCount(Blocks.TALL_GRASS.defaultBlockState()
                .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER)));
    }

    private static ShipDesign blueprintWithHull(Map<BlockPos, BlockState> blocks) {
        return new ShipDesign(List.of(
                new ShipDesign.Node(commandPod(), new PartPose(new BlockPos(0, 0, -4), PartPose.ROOT.rotation()), -1),
                ShipDesign.Node.hull(HullRegion.capture(blocks, BlockPos.ZERO), BlockPos.ZERO)),
                List.of(new ShipDesign.Link(new ShipDesign.Endpoint(1, -1, Direction.NORTH, new Vec3(0.5, 0.5, 0)),
                        new ShipDesign.Endpoint(0, -1, Direction.SOUTH, new Vec3(0.5, 0.5, 1)), true, false, -1)), 2);
    }

    private static ShipPlacement.Request hullRequest(BlockPos block, Direction target, Direction source, int marker, int symmetry) {
        return new ShipPlacement.Request(1, -1, marker, target, source,
                Vec3.atCenterOf(block).relative(target, 0.5), 0, symmetry);
    }

    private static Part commandPod(PartConnector... ports) {
        var sample = PartFixtures.box(new BlockPos(1, 1, 1));
        return new Part(sample.size(), sample.properties(), sample.centerOfMass(), sample.inertia(),
                Set.of(PartType.COMMAND_POD), List.of(ports), List.of(), Optional.empty(), Optional.empty(),
                List.of(), List.of(), List.of());
    }
}
