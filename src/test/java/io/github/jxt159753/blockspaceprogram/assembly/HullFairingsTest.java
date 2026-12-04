package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.CutFace;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Endpoint;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Link;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign.Node;
import io.github.jxt159753.blockspaceprogram.part.FairingPanelBlock;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.github.jxt159753.blockspaceprogram.part.SeparatorTankBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

public class HullFairingsTest {
    private static MappedRegistry<Block> registry;
    private static Map<TagKey<Block>, List<Holder<Block>>> originalTags;
    private static BlockState core;
    private static BlockState panel;
    private static BlockState separator;
    private static BlockState smoothPanel;
    private static BlockState noseCone;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        core = Blocks.SMOOTH_STONE.defaultBlockState();
        panel = Blocks.OAK_PLANKS.defaultBlockState();
        registry = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        registry.unfreeze();
        try {
            separator = Registry.register(registry, "bsp_test:fairing_fixture_separator",
                    new SeparatorTankBlock(BlockBehaviour.Properties.of())).defaultBlockState();
            smoothPanel = Registry.register(registry, "bsp_test:smooth_fairing_fixture",
                    new FairingPanelBlock(BlockBehaviour.Properties.of())).defaultBlockState()
                    .setValue(FairingPanelBlock.SHAPE, Shape.SMOOTH);
            noseCone = Registry.register(registry, "bsp_test:fairing_fixture_nose",
                    new NoseConeBlock(BlockBehaviour.Properties.of())).defaultBlockState();
        } finally {
            registry.freeze();
        }
        originalTags = new HashMap<>();
        registry.getTagNames().forEach(tag -> originalTags.put(tag, registry.getTag(tag).orElseThrow().stream().toList()));
        originalTags.putIfAbsent(HullFairings.PANELS, List.of());
        var tags = new HashMap<>(originalTags);
        tags.put(HullFairings.PANELS, List.of(panel.getBlock().builtInRegistryHolder(),
                smoothPanel.getBlock().builtInRegistryHolder()));
        registry.bindTags(tags);
    }

    @AfterClass
    public static void restoreTags() {
        registry.bindTags(originalTags);
    }

    @Test
    public void evenFairingLeavesBothCoreCutsIntact() {
        var rocket = rocket(6, 2);
        var bare = new LinkedHashMap<>(rocket);
        bare.values().removeIf(HullFairings::isPanel);
        var original = HullAssembly.split(bare);
        var partition = HullAssembly.split(rocket);
        assertEquals(5, partition.regions().size());
        assertEquals(5, partition.cuts().size());
        assertEquals(original.regions(), partition.regions().subList(0, 3));
        original.cuts().forEach((pair, faces) ->
                assertEquals(List.copyOf(faces), List.copyOf(partition.cuts().get(pair))));
        assertEquals(List.of(68, 68), partition.regions().subList(3, 5).stream().map(Map::size).toList());
        var design = design(partition);
        var fairing = HullFairings.groups(design).getFirst();
        assertEquals(Direction.UP, fairing.axis());
        assertEquals(new Vec3(3, 2, 3), fairing.base());
        assertEquals(List.of(10, 10, 20), fairing.links().stream()
                .map(index -> design.links().get(index).cutFaces().size()).sorted().toList());
        assertNull(partition.bypass());
    }

    @Test
    public void evenFairingCanSwapItsCutAndEjectionAxes() {
        var structure = rocket(6, 2);
        var defaultDesign = design(HullAssembly.split(structure));
        var switchedDesign = design(HullAssembly.split(structure, BlockPos.ZERO, Map.of(new BlockPos(0, 2, 0), Axis.Z)));
        assertFairingDirection(defaultDesign, Direction.UP, Axis.Z);
        assertFairingDirection(switchedDesign, Direction.UP, Axis.X);
    }

    @Test
    public void blueprintInsertionRotatesTheSavedFairingSeam() {
        var original = design(HullAssembly.split(rocket(6, 2), BlockPos.ZERO, Map.of(new BlockPos(0, 2, 0), Axis.Z)));
        assertFairingDirection(original, Direction.UP, Axis.X);
        var current = AssemblyHullEditor.apply(new AssemblyHullEditor.Grid(ShipDesign.EMPTY), AssemblyHullEditor.Settings.EMPTY,
                Map.of(BlockPos.ZERO, core), 1024);
        var request = new BlueprintInsertion.Request(BlockPos.ZERO, Direction.UP, Direction.DOWN, 1, 1);
        var result = BlueprintInsertion.insert(new AssemblyHullEditor.Grid(current.design()), current.settings(),
                new BlueprintInsertion.Source(original), request, 1024, RegistryAccess.EMPTY);
        assertNull(result.error());
        assertFairingDirection(result.design(), Direction.UP, Axis.Z);
        var fairing = HullFairings.groups(result.design()).getFirst();
        assertTrue(fairing.links().stream().allMatch(link -> result.design().links().get(link).separationStage() == 0));
    }

    @Test
    public void oddFairingRotatesOntoTheOtherLobeExceptForTheAxisWithEitherSeam() {
        var structure = rocket(5, 0);
        for (var seam : List.of(Axis.X, Axis.Z)) {
            var partition = HullAssembly.split(structure, BlockPos.ZERO, Map.of(new BlockPos(0, 2, 0), seam));
            var first = partition.regions().get(partition.owners().get(new BlockPos(2, 8, 2))).keySet();
            int opposite = partition.owners().get(new BlockPos(0, 2, 0));
            var second = partition.regions().get(opposite).keySet();
            var onAxis = first.stream().filter(pos -> pos.getX() == 2 && pos.getZ() == 2).toList();
            assertEquals(51, first.size());
            assertEquals(48, second.size());
            assertEquals(first.size() - second.size(), onAxis.size());
            var rotated = first.stream().filter(pos -> !onAxis.contains(pos))
                    .map(pos -> new BlockPos(4 - pos.getX(), pos.getY(), 4 - pos.getZ()))
                    .collect(Collectors.toSet());
            assertEquals(second, rotated);
            var positive = seam == Axis.X ? new BlockPos(0, 2, 4) : new BlockPos(4, 2, 0);
            assertTrue(first.contains(positive));
        }
    }

    @Test
    public void horizontalFairingCanEjectSidewaysOrVertically() {
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        rocket(6, 0).forEach((pos, state) -> structure.put(new BlockPos(pos.getY(), pos.getX(), pos.getZ()),
                state.getBlock() == separator.getBlock() ? state.setValue(BlockStateProperties.FACING, Direction.EAST) : state));
        var defaultDesign = design(HullAssembly.split(structure));
        assertFairingDirection(defaultDesign, Direction.EAST, Axis.Z);
        var id = HullFairings.groups(defaultDesign).getFirst().id(defaultDesign);
        var switchedDesign = design(HullAssembly.split(structure, BlockPos.ZERO, Map.of(id, Axis.Z)));
        assertFairingDirection(switchedDesign, Direction.EAST, Axis.Y);
    }

    @Test
    public void missingFairingIdUsesTheDefaultSeam() {
        var structure = rocket(6, 2);
        var defaultSplit = HullAssembly.split(structure);
        var id = new BlockPos(0, 2, 0);
        assertEquals(defaultSplit, HullAssembly.split(structure, BlockPos.ZERO, Map.of(id.above(), Axis.Z)));
        assertEquals(defaultSplit, HullAssembly.split(structure, BlockPos.ZERO, Map.of(id, Axis.Y)));
    }

    @Test
    public void switchingOneFairingKeepsBothStagesWhenTheNodeIndicesChange() {
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        layer(structure, 0, 0, 8, 0, core, false);
        for (int offset : List.of(0, 5)) {
            for (int x = offset; x < offset + 3; x++) {
                structure.put(new BlockPos(x, 1, 0), panel);
            }
            structure.put(new BlockPos(offset, 1, 1), panel);
            structure.put(new BlockPos(offset + 2, 1, 1), panel);
        }

        var original = design(HullAssembly.split(structure));
        var previous = HullFairings.groups(original);
        assertEquals(3, previous.getFirst().nodes().size());
        var staged = new ShipDesign(original.nodes(), original.links(), 5)
                .moveSeparator(previous.getFirst().links().getFirst(), 2)
                .moveSeparator(previous.getLast().links().getFirst(), 3);

        var rebuilt = design(HullAssembly.split(structure, BlockPos.ZERO, Map.of(previous.getFirst().id(original), Axis.Z)));
        var next = HullFairings.groups(rebuilt);
        assertEquals(2, next.getFirst().nodes().size());
        assertEquals(previous.getLast().id(original), next.getLast().id(rebuilt));
        var retained = HullFairings.retainStages(staged, rebuilt, previous.getFirst(), next.getFirst());
        assertEquals(5, retained.stageCount());
        assertTrue(stages(retained, next.getFirst()).stream().allMatch(stage -> stage == 2));
        assertTrue(stages(retained, next.getLast()).stream().allMatch(stage -> stage == 3));
    }

    private static void assertFairingDirection(ShipDesign design, Direction axis, Axis side) {
        var fairing = HullFairings.groups(design).getFirst();
        assertEquals(axis, fairing.axis());
        assertEquals(List.of(68, 68), fairing.nodes().stream().map(index -> design.nodes().get(index).hull().size()).toList());
        var betweenLobes = fairing.links().stream().map(design.links()::get)
                .filter(link -> link.other(fairing.support()) == -1).flatMap(link -> link.cutFaces().stream()).toList();
        assertEquals(20, betweenLobes.size());
        assertTrue(betweenLobes.stream().allMatch(face -> face.normal().getAxis() == side));
        var ejections = fairing.ejections(design);
        var directions = ejections.stream().map(ejection -> {
            var direction = ejection.direction();
            return side.choose(direction.x, direction.y, direction.z);
        }).sorted().toList();
        assertEquals(-1.0, directions.getFirst(), 1.0e-9);
        assertEquals(1.0, directions.getLast(), 1.0e-9);
    }

    @Test
    public void separateComponentsAreAssignedToTheSameLobe() {
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        layer(structure, 0, 0, 3, 0, core, false);
        for (int x = 0; x < 3; x++) {
            structure.put(new BlockPos(x, 1, 0), panel);
        }
        var left = new BlockPos(0, 1, 1);
        var right = new BlockPos(2, 1, 1);
        structure.put(left, panel);
        structure.put(right, panel);
        var partition = HullAssembly.split(structure);
        var design = design(partition);
        var fairing = HullFairings.groups(design).getFirst();
        assertEquals(3, fairing.nodes().size());
        int[] lobes = new int[design.nodes().size()];
        fairing.assignLobes(design, lobes);
        assertNotEquals(partition.owners().get(left), partition.owners().get(right));
        assertEquals(lobes[partition.owners().get(left)], lobes[partition.owners().get(right)]);
        assertNotEquals(lobes[partition.owners().get(left)], lobes[partition.owners().get(left.north())]);
    }

    @Test
    public void payloadContactIsRejectedAndMarked() {
        var partition = HullAssembly.split(rocket(6, 4));
        var preview = design(partition);
        var fairing = HullFairings.groups(preview).getFirst();
        assertEquals("hull_fairing_multiple_supports", fairing.error());
        assertTrue(fairing.warnings().stream().anyMatch(face -> face.normal().getAxis().isHorizontal()));
        assertTrue(HullAssembly.defaultStages(preview).isValidLayout());
    }

    @Test
    public void unsupportedFairingMarksAnExposedFace() {
        var preview = design(HullAssembly.split(Map.of(BlockPos.ZERO, panel, BlockPos.ZERO.above(), panel)));
        var fairing = HullFairings.groups(preview).getFirst();
        assertEquals("hull_fairing_no_support", fairing.error());
        assertEquals(List.of(new CutFace(BlockPos.ZERO, Direction.DOWN)), fairing.warnings());
        assertTrue(HullAssembly.defaultStages(preview).isValidLayout());
    }

    @Test
    public void smoothPanelSkinsAndNosesTravelWithBothLobesThroughStorageAndSeparation() {
        var rocket = new LinkedHashMap<BlockPos, BlockState>();
        layer(rocket, 0, 0, 5, 0, core, false);
        layer(rocket, 0, 1, 5, 0, smoothPanel, true);
        layer(rocket, 0, 2, 5, 0, smoothPanel, false);
        layer(rocket, 1, 3, 3, 1, smoothPanel, false);
        var corner = new BlockPos(0, 1, 0);
        var marker = new BlockPos(2, 4, 2);
        rocket.put(corner, smoothPanel.setValue(FairingPanelBlock.COLOR, DyeColor.BLUE));
        rocket.put(marker, noseCone.setValue(NoseConeBlock.COLOR, DyeColor.RED));
        for (var seam : List.of(Axis.X, Axis.Z)) {
            var partition = HullAssembly.split(rocket, BlockPos.ZERO, Map.of(corner, seam));
            var design = design(partition);
            var group = HullFairings.groups(design).getFirst();
            assertTrue(group.valid());
            assertEquals(2, group.nodes().size());
            assertEquals(Set.of(marker), partition.absorbedNoses());
            assertTrue(group.nodes().contains(partition.owners().get(marker)));
            var saved = ShipDesign.FLIGHT_CODEC.encodeStart(NbtOps.INSTANCE, design).getOrThrow();
            var restored = ShipDesign.FLIGHT_CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
            assertEquals(design.nodes(), restored.nodes());
            var covered = new HashSet<BlockPos>();
            SmoothFairingHulls.forEachCovered(restored, covered::add);
            assertEquals(50, covered.size());
            assertFalse(covered.contains(new BlockPos(2, 1, 2)));
            assertFalse(covered.contains(marker));
            var cut = Set.copyOf(group.links());
            for (int index : group.nodes()) {
                var lobe = restored.nodes().get(index);
                var wall = lobe.fairingSlices().getFirst();
                var taper = lobe.fairingSlices().get(1);
                var nose = lobe.fairingSlices().getLast().nose().orElseThrow();
                assertFalse(wall.bottomCap());
                assertFalse(wall.topCap());
                assertEquals(DyeColor.BLUE.getTextureDiffuseColor(), wall.color());
                assertEquals(2.5, taper.lowerRadius(), 0);
                assertEquals(1.5, taper.upperRadius(), 0);
                assertEquals(4.5, nose.height(), 0);
                assertEquals(DyeColor.RED, nose.appearance().color());
                assertEquals(HullFairings.ejectionAxis(Direction.UP, seam), wall.side().getAxis());
                assertEquals(0, wall.split(), 0);
                var fragment = restored.subset(List.of(index), cut, new BlockPos(0, 1, 0));
                assertEquals(lobe.fairingSlices(), fragment.nodes().getFirst().fairingSlices());
            }
        }
    }

    @Test
    public void partAttachmentIsRejectedAtTheFairingFace() {
        var partition = HullAssembly.split(rocket(6, 2));
        var block = new BlockPos(0, 2, 0);
        var preview = attach(design(partition), partition.owners().get(block), block, Direction.WEST);
        var fairing = HullFairings.groups(preview).getFirst();
        assertEquals("hull_fairing_part", fairing.error());
        assertEquals(List.of(new CutFace(block, Direction.WEST)), fairing.warnings());
        assertTrue(HullAssembly.defaultStages(preview).isValidLayout());
    }

    @Test
    public void equalContactNormalsCannotPickAnAxis() {
        var corner = Map.of(BlockPos.ZERO, core, BlockPos.ZERO.east(), core, BlockPos.ZERO.above(), core,
                new BlockPos(1, 1, 0), panel, new BlockPos(1, 1, 1), panel);
        var fairing = HullFairings.groups(design(HullAssembly.split(corner))).getFirst();
        assertEquals("hull_fairing_axis_tie", fairing.error());
        assertEquals(2, fairing.warnings().size());
    }

    @Test
    public void fairingStageIsInsertedAfterItsTankGroupIgnitesAndMovesAsOne() {
        var partition = HullAssembly.split(rocket(6, 2));
        var raw = design(partition);
        raw = attach(raw, partition.owners().get(BlockPos.ZERO), BlockPos.ZERO, Direction.WEST, PartType.ENGINE);
        var upper = BlockPos.ZERO.above();
        raw = attach(raw, partition.owners().get(upper), upper, Direction.WEST, PartType.ENGINE);
        var payload = new BlockPos(2, 3, 2);
        raw = attach(raw, partition.owners().get(payload), payload, Direction.UP, PartType.COMMAND_POD);
        var staged = HullAssembly.defaultStages(rootAtLastNode(raw));
        assertTrue(staged.isValid());
        var fairing = HullFairings.groups(staged).getFirst();
        assertEquals(4, staged.stageCount());
        assertEquals(List.of(0, 1), staged.nodes().stream().map(Node::engineStage).filter(stage -> stage >= 0).toList());
        assertEquals(List.of(1, 3), IntStream.range(0, staged.links().size()).filter(index -> !fairing.links().contains(index))
                .mapToObj(staged.links()::get).map(Link::separationStage).filter(stage -> stage >= 0).toList());
        assertEquals(List.of(2, 2, 2), stages(staged, fairing));

        var moved = staged.moveSeparator(fairing.links().getLast(), 3);
        var request = confirmation(moved, moved.links().stream().map(Link::separationStage).toList());
        var accepted = request.apply(staged);
        assertNotNull(accepted);
        assertEquals(List.of(3, 3, 3), stages(accepted, fairing));
        var saved = ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, accepted).getOrThrow();
        assertEquals(accepted, ShipDesign.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow());

        var mismatched = new ArrayList<>(accepted.links().stream().map(Link::separationStage).toList());
        mismatched.set(fairing.links().getLast(), 1);
        assertNull(confirmation(accepted, mismatched).apply(staged));
    }

    @Test
    public void fairingWithoutEngineInItsTankGroupPrecedesTheParachute() {
        var partition = HullAssembly.split(rocket(6, 0));
        var raw = attach(design(partition), partition.owners().get(BlockPos.ZERO), BlockPos.ZERO, Direction.WEST,
                PartType.ENGINE, PartType.COMMAND_POD, PartType.PARACHUTE);
        var staged = HullAssembly.defaultStages(rootAtLastNode(raw));
        var fairing = HullFairings.groups(staged).getFirst();
        assertEquals(List.of(2, 2, 2), stages(staged, fairing));
        assertEquals(3, staged.nodes().getFirst().parachuteStage());
    }

    private static List<Integer> stages(ShipDesign design, HullFairings.Group fairing) {
        return fairing.links().stream().map(design.links()::get).map(Link::separationStage).toList();
    }

    private static AssemblyNetworking.ConfirmHull confirmation(ShipDesign design, List<Integer> separators) {
        return new AssemblyNetworking.ConfirmHull(0, 0, design.stageCount(), design.nodes().stream()
                .map(node -> new AssemblyNetworking.NodeStages(node.engineStage(), node.parachuteStage())).toList(), separators, Map.of());
    }

    private static ShipDesign design(HullAssembly.Partition partition) {
        var nodes = IntStream.range(0, partition.regions().size()).mapToObj(index ->
                Node.hull(HullRegion.capture(partition.regions().get(index), BlockPos.ZERO), BlockPos.ZERO)
                        .withFairingSlices(partition.fairingSlices().getOrDefault(index, List.of()))).toList();
        var links = new ArrayList<Link>();
        partition.cuts().forEach((pair, cut) -> {
            var face = cut.iterator().next();
            links.add(new Link(new Endpoint(pair.first(), -1, face.normal(), face.center()),
                    new Endpoint(pair.second(), -1, face.normal().getOpposite(), face.center()), true, true, 0, List.copyOf(cut)));
        });
        return new ShipDesign(nodes, links, 1);
    }

    private static ShipDesign attach(ShipDesign design, int node, BlockPos block, Direction normal, PartType... types) {
        var sample = PartFixtures.box(new BlockPos(1, 1, 1));
        var part = new Part(sample.size(), sample.properties(), sample.centerOfMass(), sample.inertia(),
                Set.of(types), List.of(), List.of(), Optional.empty(), Optional.empty(), List.of(), List.of(), List.of());
        var pose = new PartPose(block.relative(normal).multiply(4), PartPose.ROOT.rotation());
        var anchor = new CutFace(block, normal).center();
        var nodes = new ArrayList<>(design.nodes());
        var links = new ArrayList<>(design.links());
        links.add(new Link(new Endpoint(node, -1, normal, anchor),
                new Endpoint(nodes.size(), -1, normal.getOpposite(), pose.localPoint(anchor)), true, false, -1));
        nodes.add(Node.placed(part, pose));
        return new ShipDesign(nodes, links, 1);
    }

    private static ShipDesign rootAtLastNode(ShipDesign design) {
        var order = new ArrayList<>(IntStream.range(0, design.nodes().size()).boxed().toList());
        order.addFirst(order.removeLast());
        return design.subset(order, Set.of(), BlockPos.ZERO);
    }

    private static Map<BlockPos, BlockState> rocket(int width, int payload) {
        var result = new LinkedHashMap<BlockPos, BlockState>();
        layer(result, 0, 0, width, 0, core, false);
        layer(result, 0, 1, width, 0, core, false);
        result.put(BlockPos.ZERO, separator.setValue(BlockStateProperties.FACING, Direction.UP));
        if (payload != 0) {
            int inset = (width - payload) / 2;
            layer(result, inset, 2, payload, inset, core, false);
            layer(result, inset, 3, payload, inset, core, false);
            result.put(new BlockPos(inset, 2, inset), separator.setValue(BlockStateProperties.FACING, Direction.DOWN));
        }
        for (int y = 2; y < 6; y++) {
            layer(result, 0, y, width, 0, panel, true);
        }
        for (int inset = 0; inset < 3; inset++) {
            layer(result, inset, 6 + inset, width - 2 * inset, inset, panel, false);
        }
        return result;
    }

    private static void layer(Map<BlockPos, BlockState> result, int x0, int y, int width, int z0, BlockState state,
            boolean ring) {
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < width; z++) {
                if (!ring || x == 0 || z == 0 || x == width - 1 || z == width - 1) {
                    result.put(new BlockPos(x0 + x, y, z0 + z), state);
                }
            }
        }
    }
}
