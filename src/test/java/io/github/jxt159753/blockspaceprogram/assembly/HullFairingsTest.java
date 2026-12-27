package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.part.FairingBaseBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import io.github.jxt159753.blockspaceprogram.part.PartConnectorBlock;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public class HullFairingsTest {
    private static BlockState base;
    private static BlockState separator;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        var registry = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        registry.unfreeze();
        try {
            base = Registry.register(registry, "bsp_test:envelope_base",
                    new FairingBaseBlock(BlockBehaviour.Properties.of())).defaultBlockState();
            separator = Registry.register(registry, "bsp_test:envelope_separator",
                    new PartConnectorBlock(BlockBehaviour.Properties.of(), PartConnector.Kind.SEPARATION)).defaultBlockState();
        } finally {
            registry.freeze();
        }
    }

    @Test
    public void worldPartGraphRequiresTheLeaderAndACompleteBoundedTree() {
        var members = IntStream.range(0, ShipDesign.MAX_PARTS)
                .mapToObj(index -> new WorldAssembly.Member(new UUID(0, index + 1), 0, -1, RecoveryPlan.NONE)).toList();
        var links = IntStream.range(1, members.size()).mapToObj(index -> new ShipDesign.Link(
                new ShipDesign.Endpoint(index - 1, -1, Direction.UP, new Vec3(0.5, 1, 0.5)),
                new ShipDesign.Endpoint(index, -1, Direction.DOWN, new Vec3(0.5, 0, 0.5)), true, false, -1)).toList();
        var group = new WorldAssembly.Group(members, links, 1);
        var leader = members.getFirst().id();
        var tag = new CompoundTag();
        tag.putInt("Size", members.size());
        tag.putIntArray("Markers", new int[0]);
        assertNull(PlacedPartEntity.readGraph(tag, leader)); // Older server.
        tag.put("Graph", WorldAssembly.Group.CODEC.encodeStart(NbtOps.INSTANCE, group).getOrThrow());
        assertEquals(group, PlacedPartEntity.readGraph(tag, leader));
        assertNull(PlacedPartEntity.readGraph(tag, members.getLast().id()));
        tag.putInt("Size", ShipDesign.MAX_PARTS + 1);
        assertNull(PlacedPartEntity.readGraph(tag, leader));
        tag.putInt("Size", members.size());
        var edges = tag.getCompound("Graph").getList("links", Tag.TAG_COMPOUND);
        edges.getCompound(0).getCompound("first").putInt("node", ShipDesign.MAX_PARTS);
        assertNull(PlacedPartEntity.readGraph(tag, leader));
        edges.remove(0);
        assertNull(PlacedPartEntity.readGraph(tag, leader));
    }

    @Test
    public void worldFairingMatchesAssemblyWithHullAndAttachedPartAtNonzeroOrigin() {
        var origin = new BlockPos(-34, 100, 259);
        var marker = origin.above();
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        deck().forEach((cell, state) -> blocks.put(origin.offset(cell), state));
        blocks.put(marker, base);
        var hull = Blocks.IRON_BLOCK.defaultBlockState();
        for (int y = 1; y <= 10; y++) {
            blocks.put(marker.above(y), hull);
        }
        for (var pos : BlockPos.betweenClosed(marker.offset(-2, 11, -2), marker.offset(2, 14, 2))) {
            blocks.put(pos.immutable(), hull);
        }
        var material = ShellMaterial.get(ShellMaterial.Kind.FAIRING);
        var styles = NoseConeStyles.server();
        var bare = HullAssembly.worldFairings(blocks, origin, HullAssembly.AttachedParts.EMPTY, material, styles, Map.of());
        assertNull(bare.get(marker).error());
        var previous = bare.get(marker).shell();
        var assembled = layout(blocks, origin, true).design();
        assertEquals(previous, assembled.nodes().getLast().shell());
        assertEquals(1.5, previous.profile().rings().getFirst().radius(), 0);

        var part = ShipDesign.Node.placed(PartFixtures.box(new BlockPos(1, 1, 1)),
                new PartPose(new BlockPos(0, 16 * 4, 0), PartPose.ROOT.rotation()));
        var contacts = HullAssembly.hullContacts(part, origin, List.of(), 0).stream()
                .filter(face -> blocks.containsKey(face.block())).toList();
        assertEquals(1, contacts.size());
        var attached = new HullAssembly.AttachedParts(new ShipDesign(List.of(part), List.of(), 1), Map.of(0, contacts));
        var next = HullAssembly.worldFairings(blocks, origin, attached, material, styles, bare);
        var layout = HullAssembly.build(blocks, origin, Vec3.atCenterOf(origin), attached, Map.of(), 384,
                ShipDesign.MAX_HULL_NODES, false, true, (markerPos, node, cells, blocked) -> {});
        assertNull(layout.error());
        assertEquals(layout.design().nodes().getLast().shell(), next.get(marker).shell());
        assertEquals(previous.profile().height() + 1, next.get(marker).shell().profile().height(), 1.0e-8);
        blocks.put(origin.below(), hull);
        assertSame(next.get(marker), HullAssembly.worldFairings(blocks, origin, attached, material, styles, next).get(marker));
    }

    @Test
    public void worldUsesSuppliedMaterialsAndStylesAndReportsErrorsAtTheCorrectBase() {
        var blocks = deck();
        var marker = BlockPos.ZERO.above();
        blocks.put(marker, base);
        blocks.put(marker.above(), Blocks.IRON_BLOCK.defaultBlockState());
        var material = new ShellMaterial(17, 0, 830, 0, 0, Double.POSITIVE_INFINITY);
        var styles = new NoseConeStyles.Settings(Map.of(NoseConeBlock.Style.OGIVE,
                new NoseConeStyles.Values(2.5, 0.67)), 5, 0);
        var initial = HullAssembly.worldFairings(blocks, marker, HullAssembly.AttachedParts.EMPTY, material, styles, Map.of());
        var shell = initial.get(marker).shell();
        assertEquals(830, shell.heatResistance(), 0);
        assertEquals(0.67, shell.dragCoefficient(), 0);
        assertEquals(8.75, shell.profile().rings().getLast().y(), 1.0e-8);
        blocks.put(marker.east(), base.setValue(BlockStateProperties.FACING, Direction.NORTH));
        var next = HullAssembly.worldFairings(blocks, marker, HullAssembly.AttachedParts.EMPTY, material, styles, initial);
        assertSame(initial.get(marker), next.get(marker));
        assertNull(next.get(marker.east()).shell());
        assertEquals(layout(blocks, marker, true).diagnostics().getFirst().message(), next.get(marker.east()).error());
    }

    @Test
    public void switchingTheSeamKeepsTheTwoLobesInOneStage() {
        var initial = rocket(Map.of(), base);
        var group = HullFairings.groups(initial).getFirst();
        assertEquals(BlockPos.ZERO, group.id());
        assertDirections(initial, group, Axis.Z);
        var staged = new ShipDesign(initial.nodes(), initial.links(), initial.stageCount() + 1)
                .moveSeparator(group.links().getFirst(), initial.stageCount());
        assertEquals(List.of(initial.stageCount(), initial.stageCount()), stages(staged, group));
        var nodes = new ArrayList<>(staged.nodes());
        var plan = new RecoveryPlan(RecoveryPlan.Target.HOME, 50);
        nodes.set(0, nodes.getFirst().withRecovery(plan));
        staged = new ShipDesign(nodes, staged.links(), staged.stageCount());

        var switched = rocket(Map.of(group.id(), Axis.Z), base);
        var next = HullFairings.groups(switched).getFirst();
        assertDirections(switched, next, Axis.X);
        var retained = HullFairings.retainStages(staged, switched, group, next);
        assertEquals(staged.stageCount(), retained.stageCount());
        assertEquals(plan, retained.nodes().getFirst().recovery());
        assertEquals(stages(staged, group), stages(retained, next));

        var settings = AssemblyHullEditor.Settings.fromBlueprint(new AssemblyHullEditor.Grid(retained));
        assertEquals(Map.of(group.id(), Axis.Z), settings.seams());
    }

    @Test
    public void blueprintInsertionRotatesTheEnvelopeAndKeepsItsStage() {
        var incoming = rocket(Map.of(BlockPos.ZERO, Axis.Z), base);
        var group = HullFairings.groups(incoming).getFirst();
        int stage = incoming.stageCount();
        incoming = new ShipDesign(incoming.nodes(), incoming.links(), stage + 1)
                .moveSeparator(group.links().getFirst(), stage);
        var current = AssemblyHullEditor.apply(new AssemblyHullEditor.Grid(ShipDesign.EMPTY), AssemblyHullEditor.Settings.EMPTY,
                deck(), 1024);
        var request = new BlueprintInsertion.Request(BlockPos.ZERO, Direction.UP, Direction.DOWN, 1, 1);
        var result = BlueprintInsertion.insert(new AssemblyHullEditor.Grid(current.design()), current.settings(),
                new BlueprintInsertion.Source(incoming), request, 1024, RegistryAccess.EMPTY);
        assertNull(result.error());
        var inserted = HullFairings.groups(result.design()).getFirst();
        assertDirections(result.design(), inserted, Axis.Z);
        assertEquals(List.of(stage, stage), stages(result.design(), inserted));
    }

    @Test
    public void bothFairingLobesUseTheSelectedNoseStyleDrag() {
        var styles = NoseConeStyles.server();
        for (var style : NoseConeBlock.Style.values()) {
            var design = rocket(Map.of(), base.setValue(NoseConeBlock.STYLE, style));
            var group = HullFairings.groups(design).getFirst();
            assertEquals(2, group.nodes().size());
            double expectedDrag = styles.values(style).dragCoefficient();
            for (int node : group.nodes()) {
                assertEquals(style.getSerializedName(), expectedDrag, design.nodes().get(node).shell().dragCoefficient(), 0);
            }
        }
    }

    @Test
    public void reportsEachInvalidBaseInDesignCoordinates() {
        var start = new BlockPos(32, 100, -32);
        var east = start.east();
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        blocks.put(start, base.setValue(BlockStateProperties.FACING, Direction.NORTH));
        blocks.put(east, base);
        var result = layout(blocks, start, true);
        var facing = result.diagnostics().get(0);
        var empty = result.diagnostics().get(1);
        assertEquals(2, result.diagnostics().size());
        assertEquals("hull_envelope_up", key(facing));
        assertEquals(List.of(BlockPos.ZERO), facing.cells());
        assertEquals(Vec3.atCenterOf(BlockPos.ZERO), facing.arrow().start());
        assertEquals(Direction.NORTH, facing.arrow().direction());
        assertEquals("hull_envelope_empty", key(empty));
        assertEquals(List.of(BlockPos.ZERO.east()), empty.cells());
        assertEquals(List.of(new CutFace(BlockPos.ZERO.east(), Direction.UP)), empty.faces());
    }

    @Test
    public void highlightsOnlyCargoBelowTheTopAndFramesTheFootprint() {
        var blocks = deck();
        var id = BlockPos.ZERO.above();
        var low = id.east(3);
        blocks.put(id, base);
        var hull = Blocks.IRON_BLOCK.defaultBlockState();
        for (int x = 0; x <= 3; x++) {
            blocks.put(id.above().east(x), hull);
        }
        blocks.put(low, hull);

        var diagnostic = layout(blocks, BlockPos.ZERO, true).diagnostics().getFirst();
        assertEquals("hull_envelope_below", key(diagnostic));
        assertWorldError(blocks, id, diagnostic);
        assertEquals(List.of(low), diagnostic.cells());
        assertEquals(new AssemblyDiagnostic.Frame(new BlockPos(0, 2, 0), new BlockPos(4, 2, 1)), diagnostic.frame());
    }

    @Test
    public void liftHighlightsTheBlockingCellsAndClearsAfterRaisingTheCargo() {
        var blocks = deck();
        var id = BlockPos.ZERO.above();
        var hull = Blocks.IRON_BLOCK.defaultBlockState();
        blocks.put(id, base);
        var cargo = new LinkedHashMap<BlockPos, BlockState>();
        for (var pos : BlockPos.betweenClosed(-2, 2, -2, 2, 2, 2)) {
            cargo.put(pos.immutable(), hull);
        }
        cargo.put(id.above(2), hull);
        cargo.put(id.above(3), hull);
        blocks.putAll(cargo);

        var result = layout(blocks, BlockPos.ZERO, true);
        var diagnostic = result.diagnostics().getFirst();
        assertEquals("hull_envelope_lift", key(diagnostic));
        assertWorldError(blocks, id, diagnostic);
        assertNotNull(diagnostic.ghost());
        assertEquals(Vec3.atBottomCenterOf(id.above()), diagnostic.ghost().axis());
        var blockingLayer = cargo.keySet().stream().filter(cell -> cell.getY() == 2 && !cell.equals(id.above()))
                .collect(Collectors.toSet());
        assertEquals(blockingLayer, Set.copyOf(diagnostic.cells()));
        int lift = diagnostic.arrow().blocks();
        assertEquals(lift, ((TranslatableContents) diagnostic.message().getContents()).getArgs()[0]);
        assertEquals(Vec3.atBottomCenterOf(diagnostic.cells().getFirst()), diagnostic.arrow().start());

        cargo.keySet().forEach(blocks::remove);
        cargo.forEach((cell, state) -> blocks.put(cell.above(lift), state));
        for (int y = 1; y <= lift; y++) {
            blocks.put(id.above(y), hull);
        }
        var cleared = layout(blocks, BlockPos.ZERO, true);
        assertNull(cleared.error());
        assertEquals(1, HullFairings.groups(cleared.design()).size());
    }

    @Test
    public void showsTheShortestSameSectionBypassWithoutCrossingTheCut() {
        var blocks = deck();
        var id = BlockPos.ZERO.above();
        var hull = Blocks.IRON_BLOCK.defaultBlockState();
        blocks.put(id, base);
        var cargo = id.above();
        var path = List.of(cargo, cargo.east(), cargo.east(2), id.east(2), id.below().east(2),
                id.below().east(), id.below(), id);
        path.subList(0, path.size() - 1).forEach(pos -> blocks.put(pos, hull));
        var layout = layout(blocks, BlockPos.ZERO, true);
        var diagnostic = layout.diagnostics().getFirst();
        assertEquals("hull_envelope_same_section", key(diagnostic));
        assertWorldError(blocks, id, diagnostic);
        assertEquals(List.of(new CutFace(id, Direction.UP)), diagnostic.faces());
        assertEquals(path, diagnostic.cells());
        assertEquals(1, layout.diagnostics().size());

        blocks.put(id, separator);
        var bypass = layout(blocks, BlockPos.ZERO, true);
        assertNull(bypass.error());
        var warning = bypass.diagnostics().getFirst();
        assertEquals("hull_bypass_warning", key(warning));
        assertEquals(path.reversed(), warning.cells());
        assertEquals(diagnostic.faces(), warning.faces());
    }

    @Test
    public void aBypassAcrossSeveralSectionsMarksTheOtherCutFaces() {
        var hull = Blocks.IRON_BLOCK.defaultBlockState();
        var blocks = deck();
        blocks.put(BlockPos.ZERO.above(), base);
        blocks.put(new BlockPos(2, 0, 0), separator);
        blocks.put(new BlockPos(2, 1, 0), separator);
        for (int x = 0; x <= 2; x++) {
            blocks.put(new BlockPos(x, 2, 0), hull);
        }
        var diagnostic = layout(blocks, BlockPos.ZERO, true).diagnostics().getFirst();
        assertEquals("hull_envelope_bypass", key(diagnostic));
        assertWorldError(blocks, BlockPos.ZERO.above(), diagnostic);
        assertTrue(diagnostic.cells().isEmpty());
        assertEquals(Set.of(new BlockPos(2, 1, 0), new BlockPos(2, 0, 0)), diagnostic.faces().stream()
                .map(face -> face.normal() == Direction.UP ? face.block() : face.block().below())
                .collect(Collectors.toSet()));
    }

    @Test
    public void marksTheBaseWhenMassIsInvalidOrTheFairingWouldExceedTheNodeLimit() {
        var id = BlockPos.ZERO.above();
        var blocks = deck();
        blocks.put(id, base);
        blocks.put(id.above(), Blocks.IRON_BLOCK.defaultBlockState());
        var initial = layout(blocks, BlockPos.ZERO, true).design();
        var body = initial.subset(List.of(0, 1), Set.of(), BlockPos.ZERO);
        var invalid = EnvelopeFairings.attach(body, blocks, BlockPos.ZERO, Map.of(), HullAssembly.split(blocks),
                new ShellMaterial(Double.MAX_VALUE, 0, 0, 1, 0, Double.POSITIVE_INFINITY), NoseConeStyles.server());
        assertEquals("hull_envelope_dimensions", key(invalid.diagnostics().getFirst()));
        assertEquals(List.of(id), invalid.diagnostics().getFirst().cells());

        blocks = new LinkedHashMap<>();
        blocks.put(BlockPos.ZERO, base);
        for (int y = 1; y < ShipDesign.MAX_ASSEMBLY_NODES - 1; y++) {
            blocks.put(BlockPos.ZERO.above(y), separator);
        }
        var limit = layout(blocks, BlockPos.ZERO, true).diagnostics().getFirst();
        assertEquals("hull_envelope_node_limit", key(limit));
        assertEquals(List.of(BlockPos.ZERO), limit.cells());
    }

    @Test
    public void marksAllCellsInEachDisconnectedHullNode() {
        var hull = Blocks.IRON_BLOCK.defaultBlockState();
        var blocks = Map.of(BlockPos.ZERO, hull, BlockPos.ZERO.east(3), hull,
                BlockPos.ZERO.east(4), hull, BlockPos.ZERO.north(3), hull);
        var result = layout(blocks, BlockPos.ZERO, false);
        assertNull(result.design());
        assertEquals(2, result.diagnostics().size());
        assertTrue(result.diagnostics().stream().allMatch(value -> key(value).equals("hull_disconnected") && value.isError()));
        assertEquals(Set.of(BlockPos.ZERO.east(3), BlockPos.ZERO.east(4), BlockPos.ZERO.north(3)), result.diagnostics().stream()
                .flatMap(value -> value.cells().stream()).collect(Collectors.toSet()));
    }

    @Test
    public void assemblyStateRespectsTheSharedHighlightBudgetAndKeepsErrorsFirst() {
        var info = Component.translatable("assembly.blockspaceprogram.hull_bypass_warning");
        var warning = new AssemblyDiagnostic(AssemblyDiagnostic.Severity.WARNING, info, List.of(BlockPos.ZERO), List.of());
        var faces = IntStream.range(0, MarkerShellAssembly.MAX_HIGHLIGHTS)
                .mapToObj(x -> new CutFace(new BlockPos(x, 0, 0), Direction.UP)).toList();
        var error = new AssemblyDiagnostic(AssemblyDiagnostic.Severity.ERROR,
                Component.translatable("assembly.blockspaceprogram.hull_envelope_bypass"), List.of(), faces);
        var entries = new ArrayList<>(java.util.Collections.nCopies(20, warning));
        entries.add(error);
        var diagnostics = AssemblyDiagnostic.limited(entries);
        assertEquals(16, diagnostics.size());
        assertTrue(diagnostics.getFirst().isError());
        assertEquals(MarkerShellAssembly.MAX_HIGHLIGHTS - 15, diagnostics.getFirst().faces().size());
        assertEquals(warning, diagnostics.getLast());
        var state = new AssemblyNetworking.State(4, 5, ShipDesign.EMPTY, "", 0, null, 0, 0, Map.of(), Map.of(),
                diagnostics, Map.of());
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            AssemblyNetworking.State.CODEC.encode(buffer, state);
            assertEquals(state, AssemblyNetworking.State.CODEC.decode(buffer));
            assertFalse(buffer.isReadable());
        } finally {
            buffer.release();
        }
    }

    @Test
    public void storesDiagnosticGeometryAndRechecksLegacyInvalidDrafts() {
        var blocks = deck();
        var id = BlockPos.ZERO.above();
        blocks.put(id, base);
        var hull = Blocks.IRON_BLOCK.defaultBlockState();
        for (var cell : BlockPos.betweenClosed(-2, 2, -2, 2, 2, 2)) {
            blocks.put(cell.immutable(), hull);
        }
        var result = AssemblyHullEditor.apply(new AssemblyHullEditor.Grid(ShipDesign.EMPTY), AssemblyHullEditor.Settings.EMPTY,
                blocks, 128);
        var draft = new AssemblyDraft(result.design(), false, new AssemblyDraft.Editor(result.settings(), result.diagnostics()));
        var saved = (CompoundTag) AssemblyDraft.SERIALIZER.write(draft, RegistryAccess.EMPTY);
        assertEquals(draft, AssemblyDraft.SERIALIZER.read(null, saved, RegistryAccess.EMPTY));

        var legacy = saved.getCompound("editor");
        legacy.remove("diagnostics");
        legacy.putString("error", "Legacy position-based diagnostic");
        var loaded = AssemblyDraft.SERIALIZER.read(null, saved, RegistryAccess.EMPTY);
        assertFalse(loaded.loadFailed());
        var diagnostic = loaded.editor().diagnostics().getFirst();
        assertEquals("hull_envelope_lift", key(diagnostic));
        assertNotNull(diagnostic.ghost());
        assertEquals(result.diagnostics().getFirst().cells(), diagnostic.cells());
    }

    private static void assertWorldError(Map<BlockPos, BlockState> blocks, BlockPos marker, AssemblyDiagnostic diagnostic) {
        var world = HullAssembly.worldFairings(blocks, marker, HullAssembly.AttachedParts.EMPTY,
                ShellMaterial.get(ShellMaterial.Kind.FAIRING), NoseConeStyles.server(), Map.of());
        assertNull(world.get(marker).shell());
        assertEquals(diagnostic.message(), world.get(marker).error());
    }

    private static String key(AssemblyDiagnostic diagnostic) {
        return ((TranslatableContents) diagnostic.message().getContents()).getKey().replace("assembly.blockspaceprogram.", "");
    }

    private static HullAssembly.Layout layout(Map<BlockPos, BlockState> blocks, BlockPos origin, boolean connected) {
        return HullAssembly.build(blocks, origin, Vec3.atCenterOf(origin), HullAssembly.AttachedParts.EMPTY, Map.of(),
                384, ShipDesign.MAX_ASSEMBLY_NODES, false, connected, (marker, node, cells, blocked) -> {});
    }

    private static void assertDirections(ShipDesign design, HullFairings.Group group, Axis radialAxis) {
        assertEquals(Direction.UP, group.axis());
        assertEquals(2, group.nodes().size());
        assertEquals(2, group.links().size());
        var projections = group.ejections(design).stream().map(ejection -> {
            var direction = ejection.direction();
            return radialAxis.choose(direction.x, direction.y, direction.z);
        }).sorted().toList();
        assertEquals(-1.0, projections.getFirst(), 1.0e-9);
        assertEquals(1.0, projections.getLast(), 1.0e-9);
    }

    private static List<Integer> stages(ShipDesign design, HullFairings.Group group) {
        return group.links().stream().map(index -> design.links().get(index).separationStage()).toList();
    }

    private static ShipDesign rocket(Map<BlockPos, Axis> seams, BlockState fairingBase) {
        var structure = deck();
        var hull = Blocks.IRON_BLOCK.defaultBlockState();
        structure.put(BlockPos.ZERO, fairingBase);
        structure.put(BlockPos.ZERO.above(), hull);
        structure.put(BlockPos.ZERO.above(2), hull);
        var result = HullAssembly.build(structure, BlockPos.ZERO, Vec3.atCenterOf(BlockPos.ZERO),
                HullAssembly.AttachedParts.EMPTY, seams, 384, ShipDesign.MAX_HULL_NODES, false, true,
                (marker, node, cells, blocked) -> {});
        assertNull(result.error());
        assertEquals(1, HullFairings.groups(result.design()).size());
        return result.design();
    }

    private static Map<BlockPos, BlockState> deck() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (var cell : BlockPos.betweenClosed(-1, 0, -1, 1, 0, 1)) {
            blocks.put(cell.immutable(), Blocks.IRON_BLOCK.defaultBlockState());
        }
        return blocks;
    }
}
