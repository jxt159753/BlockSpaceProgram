package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.mojang.math.OctahedralGroup;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor.Grid;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor.Operation;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor.Request;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor.Settings;
import io.github.jxt159753.blockspaceprogram.facility.FacilityLimit;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import io.github.jxt159753.blockspaceprogram.part.DockingInterfaceBlock;
import io.github.jxt159753.blockspaceprogram.part.EnginePerformance;
import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock;
import io.github.jxt159753.blockspaceprogram.part.HeatShieldBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartConnector;
import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.github.jxt159753.blockspaceprogram.part.ProceduralTank;
import io.github.jxt159753.blockspaceprogram.part.SeparatorTankBlock;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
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
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import org.joml.Vector3d;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

public class AssemblyHullEditorTest {
    private static MappedRegistry<Block> registry;
    private static Map<TagKey<Block>, List<Holder<Block>>> originalTags;
    private static BlockState fuelTank;
    private static BlockState separator;
    private static BlockState noseCone;
    private static BlockState heatShield;
    private static BlockState dockingMarker;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        registry = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        registry.unfreeze();
        try {
            fuelTank = Registry.register(registry, "bsp_test:editor_fuel_tank",
                    new FuelTankBlock(BlockBehaviour.Properties.of())).defaultBlockState();
            separator = Registry.register(registry, "bsp_test:editor_separator",
                    new SeparatorTankBlock(BlockBehaviour.Properties.of())).defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.UP);
            noseCone = Registry.register(registry, "bsp_test:editor_nose_cone",
                    new NoseConeBlock(BlockBehaviour.Properties.of())).defaultBlockState()
                    .setValue(NoseConeBlock.STYLE, NoseConeBlock.Style.DOME)
                    .setValue(NoseConeBlock.COLOR, DyeColor.CYAN);
            heatShield = Registry.register(registry, "bsp_test:editor_heat_shield",
                    new HeatShieldBlock(BlockBehaviour.Properties.of())).defaultBlockState();
            dockingMarker = Registry.register(registry, "bsp_test:editor_docking_marker",
                    new DockingInterfaceBlock(BlockBehaviour.Properties.of())).defaultBlockState();
        } finally {
            registry.freeze();
        }
        originalTags = new HashMap<>();
        registry.getTagNames().forEach(tag -> originalTags.put(tag, registry.getTag(tag).orElseThrow().stream().toList()));
        originalTags.putIfAbsent(PartType.CONTROL_CORES, List.of());
        var tags = new HashMap<>(originalTags);
        tags.put(PartType.CONTROL_CORES, List.of(Blocks.IRON_BLOCK.builtInRegistryHolder()));
        registry.bindTags(tags);
    }

    @AfterClass
    public static void restoreTags() {
        registry.bindTags(originalTags);
    }

    @Test
    public void draftsAllowAnAnchorWithoutACommandBlock() {
        var first = new Grid(ShipDesign.EMPTY).plan(request(Operation.PLACE, new BlockPos(19, 2, 12), Direction.UP, 1),
                new ItemStack(Items.SMOOTH_STONE), 16);
        assertNull(first.error());
        assertEquals(Map.of(BlockPos.ZERO, Blocks.SMOOTH_STONE.defaultBlockState()), first.blocks());
        var result = build(ShipDesign.EMPTY, Settings.EMPTY, first.blocks());
        assertEquals(BlockPos.ZERO, result.settings().anchor());
        assertFalse(result.design().isValid());
        assertTrue(result.design().isValidLayout());

        var replaced = build(result.design(), result.settings(), Map.of(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState()));
        var above = BlockPos.ZERO.above();
        var withSecondCore = build(replaced.design(), replaced.settings(), Map.of(above, Blocks.IRON_BLOCK.defaultBlockState()));
        var replacedAgain = build(withSecondCore.design(), withSecondCore.settings(), Map.of(BlockPos.ZERO, Blocks.STONE.defaultBlockState()));
        assertTrue(replacedAgain.design().isValid());
        assertEquals(BlockPos.ZERO, replacedAgain.settings().anchor());
        assertEquals(above, Settings.fromBlueprint(new Grid(replacedAgain.design())).anchor());

        var holder = new AttachmentHolder() {};
        var draft = new AssemblyDraft(replacedAgain.design(), false,
                new AssemblyDraft.Editor(replacedAgain.settings(), List.of()));
        var saved = AssemblyDraft.SERIALIZER.write(draft, RegistryAccess.EMPTY);
        assertEquals(draft, AssemblyDraft.SERIALIZER.read(holder, saved, RegistryAccess.EMPTY));
        assertEquals(ShipDesign.EMPTY, build(replacedAgain.design(), replacedAgain.settings(),
                Map.of(BlockPos.ZERO, Blocks.AIR.defaultBlockState())).design());
    }

    @Test
    public void editsBothDoorHalvesTogetherEvenWhenBothTouchOtherHullBlocks() {
        var lower = BlockPos.ZERO.above();
        var upper = lower.above();
        var stone = Blocks.SMOOTH_STONE.defaultBlockState();
        var core = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState(),
                BlockPos.ZERO.east(), stone, lower.east(), stone, upper.east(), stone));
        var plan = new Grid(core.design()).plan(request(Operation.PLACE, BlockPos.ZERO, Direction.UP, 1),
                new ItemStack(Items.OAK_DOOR), 6);
        assertNull(plan.error());
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        assertEquals(Map.of(lower, door, upper, door.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER)),
                plan.blocks());
        var full = build(core.design(), core.settings(), plan.blocks());
        assertTrue(full.design().isValid());
        var cost = LaunchPayment.requiredMaterials(full.design());
        assertEquals(Integer.valueOf(1), cost.get(new LaunchPayment.Material(Items.OAK_DOOR, null)));
        var grid = new Grid(full.design());
        for (var target : List.of(lower, upper)) {
            var replacement = grid.plan(request(Operation.REPLACE, target, Direction.UP, 1), new ItemStack(Items.IRON_DOOR), 6);
            assertNull(replacement.error());
            assertEquals(2, replacement.blocks().size());
            assertTrue(replacement.blocks().values().stream().allMatch(state -> state.is(Blocks.IRON_DOOR)));
            assertTrue(build(full.design(), full.settings(), replacement.blocks()).design().isValid());
            var single = grid.plan(request(Operation.REPLACE, target, Direction.UP, 1), new ItemStack(Items.SMOOTH_STONE), 6);
            assertNull(single.error());
            var edited = build(full.design(), full.settings(), single.blocks());
            assertEquals(stone, new Grid(edited.design()).blocks().get(target));
            assertEquals(5, edited.design().hullBlockCount());
            assertTrue(edited.design().isValid());

            var removal = grid.plan(request(Operation.REMOVE, target, Direction.UP, 1), ItemStack.EMPTY, 6);
            assertNull(removal.error());
            var removed = build(full.design(), full.settings(), removal.blocks());
            assertEquals(core.design(), removed.design());
            var history = new AssemblyHistory();
            history.record(full.design(), removed.design(), new AssemblyDraft.Editor(full.settings(), List.of()),
                    new AssemblyDraft.Editor(removed.settings(), List.of()), "hull_remove");
            assertEquals(full.design(), roundTrip(history.undo().patch(), removed.design()));
            assertNull(history.undo());
            assertEquals(removed.design(), roundTrip(history.redo().patch(), full.design()));
        }
    }

    @Test
    public void checksBothCellsOfEveryDoorCopyAgainstHullPartsAndLimits() {
        var blocks = deck(3);
        var center = new BlockPos(1, 0, 1);
        var request = request(Operation.PLACE, center.east(), Direction.UP, 4);
        var brush = new ItemStack(Items.OAK_DOOR);
        var core = build(ShipDesign.EMPTY, Settings.EMPTY, blocks);
        var grid = new Grid(core.design());
        assertEquals("hull_too_large", failure(grid.plan(request, brush, 16).error()));
        var plan = grid.plan(request, brush, 17);
        assertNull(plan.error());
        assertEquals(8, plan.blocks().size());
        var full = build(core.design(), core.settings(), plan.blocks()).design();
        assertTrue(full.isValid());
        var cost = LaunchPayment.requiredMaterials(full);
        assertEquals(Integer.valueOf(4), cost.get(new LaunchPayment.Material(Items.OAK_DOOR, null)));
        for (var side : Direction.Plane.HORIZONTAL) {
            var pos = center.relative(side).above();
            assertEquals(side, plan.blocks().get(pos).getValue(BlockStateProperties.HORIZONTAL_FACING));
            assertEquals(side, plan.blocks().get(pos.above()).getValue(BlockStateProperties.HORIZONTAL_FACING));
        }
        var replace = request(Operation.REPLACE, center.east(), Direction.UP, 1);
        assertEquals("hull_too_large", failure(grid.plan(replace, brush, 9).error()));
        assertNull(grid.plan(replace, brush, 10).error());
        assertEquals("hull_edit_occupied", failure(new Grid(full).plan(replace, brush, 20).error()));

        blocks.put(center.above(), Blocks.STONE.defaultBlockState());
        blocks.put(center.above(2), Blocks.STONE.defaultBlockState());
        var mast = build(ShipDesign.EMPTY, Settings.EMPTY, blocks);
        var withPart = withEngine(mast.design(), 0, center.above(2), Direction.WEST, 1, 0);
        assertEquals("hull_edit_occupied", failure(new Grid(withPart).plan(request, brush, 20).error()));
        blocks.put(center.above(2).west(), Blocks.STONE.defaultBlockState());
        var blocked = build(ShipDesign.EMPTY, Settings.EMPTY, blocks);
        assertEquals("hull_edit_occupied", failure(new Grid(blocked.design()).plan(request, brush, 20).error()));
    }

    @Test
    public void replacingTheUpperHalfOfTheFirstDoorKeepsTheReplacementAsAnchor() {
        var plan = new Grid(ShipDesign.EMPTY).plan(request(Operation.PLACE, BlockPos.ZERO, Direction.UP, 1),
                new ItemStack(Items.OAK_DOOR), 2);
        assertNull(plan.error());
        var door = build(ShipDesign.EMPTY, Settings.EMPTY, plan.blocks());
        var upper = BlockPos.ZERO.above();
        var replacement = new Grid(door.design()).plan(request(Operation.REPLACE, upper, Direction.UP, 1),
                new ItemStack(Items.IRON_BLOCK), 2);
        assertNull(replacement.error());
        var result = build(door.design(), door.settings(), replacement.blocks());
        assertEquals(upper, result.settings().anchor());
        assertEquals(Map.of(upper, Blocks.IRON_BLOCK.defaultBlockState()), new Grid(result.design()).blocks());
        var hanging = new Grid(result.design()).plan(request(Operation.PLACE, upper, Direction.DOWN, 1),
                new ItemStack(Items.BIRCH_DOOR), 3);
        assertNull(hanging.error());
        assertEquals(DoubleBlockHalf.UPPER, hanging.blocks().get(BlockPos.ZERO)
                .getValue(BlockStateProperties.DOUBLE_BLOCK_HALF));
        assertEquals(DoubleBlockHalf.LOWER, hanging.blocks().get(BlockPos.ZERO.below())
                .getValue(BlockStateProperties.DOUBLE_BLOCK_HALF));
        assertTrue(build(result.design(), result.settings(), hanging.blocks()).design().isValid());
    }

    @Test
    public void aCutCannotSeparateTheFreeUpperHalfFromItsLowerHalf() {
        var lower = Blocks.OAK_DOOR.defaultBlockState();
        var upper = lower.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER);
        var draft = AssemblyHullEditor.apply(new Grid(ShipDesign.EMPTY), Settings.EMPTY, Map.of(BlockPos.ZERO, separator,
                BlockPos.ZERO.above(), Blocks.IRON_BLOCK.defaultBlockState(), BlockPos.ZERO.east(), lower,
                BlockPos.ZERO.east().above(), upper), 10);
        assertEquals(2, draft.design().hullNodeCount());
        assertEquals("hull_unpaired_half", failure(draft.error()));
        assertFalse(draft.design().isSaveableBlueprint());
        assertNull(LaunchPayment.requiredMaterials(draft.design()));
        var repaired = build(draft.design(), draft.settings(), Map.of(BlockPos.ZERO, Blocks.SMOOTH_STONE.defaultBlockState()));
        assertTrue(repaired.design().isValid());
    }

    @Test
    public void loadsLegacyHalvesForRepairButRejectsSavingInsertingAndLaunchingThem() {
        var lower = Blocks.OAK_DOOR.defaultBlockState();
        var upper = lower.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER);
        var core = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState()));
        var target = BlockPos.ZERO.above();
        Supplier<FacilityLimit> limit = () -> new FacilityLimit(1, 10);
        for (var bad : List.of(Map.of(target, lower), Map.of(target, upper),
                Map.of(target, Blocks.TALL_GRASS.defaultBlockState()
                        .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER)),
                Map.of(target, lower, target.above(), upper.setValue(BlockStateProperties.OPEN, true)),
                Map.of(target, lower, target.above(), Blocks.BIRCH_DOOR.defaultBlockState()
                        .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER)))) {
            var draft = AssemblyHullEditor.apply(new Grid(core.design()), core.settings(), bad, 10);
            assertEquals("hull_unpaired_half", failure(draft.error()));
            var tag = ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, draft.design()).getOrThrow();
            var old = ShipDesign.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
            assertNull(AssemblyEditChecks.load(old, RegistryAccess.EMPTY));
            assertFalse(old.isSaveableBlueprint());
            assertFalse(old.isValid());
            assertNull(LaunchPayment.requiredMaterials(old));
            var rejection = AssemblyEditChecks.save(old, AssemblyDraft.Editor.EMPTY, limit, limit);
            assertEquals(List.of(target), rejection.diagnostics().getFirst().cells());
            var request = new BlueprintInsertion.Request(BlockPos.ZERO, Direction.UP, Direction.DOWN, 0, 1);
            var preview = BlueprintInsertion.preview(new Grid(core.design()), new BlueprintInsertion.Source(old),
                    request, true, 10, RegistryAccess.EMPTY);
            assertEquals("hull_unpaired_half", failure(preview.error()));
            assertNull(insert(core.design(), core.settings(), old, request, 10).design());
            var grid = new Grid(old);
            var remove = grid.plan(request(Operation.REMOVE, target, Direction.UP, 1), ItemStack.EMPTY, 10);
            assertFalse(remove.blocks().containsKey(BlockPos.ZERO));
            var repaired = build(old, Settings.fromBlueprint(grid), remove.blocks());
            assertEquals(core.design(), repaired.design());
            assertNull(AssemblyEditChecks.save(repaired.design(), AssemblyDraft.Editor.EMPTY, limit, limit));
        }
    }

    @Test
    public void switchesOnlyTheCenterInTheEditorAndKeepsWorldAssemblyInSync() {
        var cells = new LinkedHashMap<BlockPos, BlockState>();
        var anchor = BlockPos.ZERO;
        cells.put(anchor, Blocks.IRON_BLOCK.defaultBlockState());
        for (int x = 1; x <= 4; x++) {
            for (int z = 0; z < 4; z++) cells.put(new BlockPos(x, 0, z), dockingMarker);
        }
        var draft = AssemblyHullEditor.apply(new Grid(ShipDesign.EMPTY), Settings.EMPTY, cells, 24);
        var grid = new Grid(draft.design());
        var target = new BlockPos(2, 0, 2);
        var request = new Request(Operation.FUNCTION, target, Direction.UP, Direction.UP, Scope.GROUP, DyeColor.WHITE, 1);
        var plan = grid.plan(request, ItemStack.EMPTY, 24);
        assertNull(plan.error());
        assertEquals(4, plan.blocks().size());
        assertTrue(plan.blocks().values().stream().allMatch(DockingInterfaceBlock::isHatch));
        var edited = build(draft.design(), draft.settings(), plan.blocks());
        assertTrue(edited.diagnostics().isEmpty());
        var port = edited.design().nodes().getFirst().hull().summary().dockingPorts().getFirst();
        assertTrue(port.hollow());
        cells.putAll(plan.blocks());
        var world = HullAssembly.build(cells, anchor, Vec3.atCenterOf(anchor), HullAssembly.AttachedParts.EMPTY,
                Map.of(), 384, ShipDesign.MAX_HULL_NODES, true, true, (marker, shell, positions, blocked) -> {});
        assertTrue(world.diagnostics().isEmpty());
        assertEquals(port, world.design().nodes().getFirst().hull().summary().dockingPorts().getFirst());
        var restore = new Grid(edited.design()).plan(request, ItemStack.EMPTY, 24);
        assertEquals(plan.blocks().keySet(), restore.blocks().keySet());
        assertTrue(restore.blocks().values().stream().allMatch(DockingInterfaceBlock::isPort));
        assertNotNull(grid.plan(request(Operation.FUNCTION, anchor, Direction.UP, 1), ItemStack.EMPTY, 24).error());
    }

    @Test
    public void reportsTheSameInvalidDockingGroupInBothAssemblyPaths() {
        var first = BlockPos.ZERO.east();
        var second = first.east();
        var blocks = Map.of(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState(), first, dockingMarker, second, dockingMarker);
        var draft = AssemblyHullEditor.apply(new Grid(ShipDesign.EMPTY), Settings.EMPTY, blocks, 16);
        var diagnostic = draft.diagnostics().getFirst();
        assertTrue(diagnostic.isError());
        assertEquals("assembly.blockspaceprogram.docking_ring_not_square",
                ((TranslatableContents) diagnostic.message().getContents()).getKey());
        assertEquals(Set.of(first, second), Set.copyOf(diagnostic.cells()));
        assertTrue(draft.design().nodes().getFirst().hull().summary().dockingPorts().isEmpty());

        var origin = new BlockPos(12, 80, -7);
        var worldBlocks = new LinkedHashMap<BlockPos, BlockState>();
        blocks.forEach((pos, state) -> worldBlocks.put(origin.offset(pos), state));
        var world = HullAssembly.build(worldBlocks, origin, Vec3.atCenterOf(origin), HullAssembly.AttachedParts.EMPTY,
                Map.of(), 384, ShipDesign.MAX_HULL_NODES, true, true, (marker, shell, cells, blocked) -> {});
        assertEquals(diagnostic, world.diagnostics().getFirst());

        var repaired = build(draft.design(), draft.settings(), Map.of(second, Blocks.AIR.defaultBlockState()));
        assertTrue(repaired.diagnostics().isEmpty());
        assertEquals(new Vec3(1.5, 1, 0.5), repaired.design().nodes().getFirst().hull().summary().dockingPorts().getFirst().center());
    }

    @Test
    public void addsOnePermanentShieldWithoutChangingHullMassOrPartCount() {
        for (int size : new int[]{1, 3, 4, 5}) {
            var blocks = deck(size);
            if (size == 5) {
                blocks.replaceAll((pos, state) -> fuelTank.setValue(FuelTankBlock.TANK_SHAPE, FuelTankBlock.Shape.SMOOTH));
                blocks.put(BlockPos.ZERO.above(), Blocks.IRON_BLOCK.defaultBlockState());
            }
            var initial = build(ShipDesign.EMPTY, Settings.EMPTY, blocks);
            var marker = new BlockPos(size / 2, -1, size / 2);
            var design = build(initial.design(), initial.settings(), Map.of(marker, heatShield)).design();
            assertTrue(design.isValid());
            assertEquals(2, design.nodes().size());
            assertEquals(0, design.partCount());
            assertEquals(blocks.size() + 1, design.hullBlockCount());
            assertEquals(initial.design().fullMass(), design.nodes().getFirst().dryMass(), 0);
            assertFalse(design.links().getFirst().separable());
            assertEquals(Direction.DOWN, design.links().getFirst().first().normal());
            var node = design.nodes().getLast();
            var shell = node.shell();
            assertTrue(MarkerShellAssembly.isShield(node));
            assertEquals(new Vec3(size / 2.0, -1, size / 2.0), node.pose().position());
            assertEquals(size / 2.0, shell.profile().radius(), 0);
            assertEquals(1, shell.profile().height(), 0);
            assertEquals(1600, shell.heatResistance(), 0);
            assertEquals(15 * shell.profile().area(false), shell.mass(), 1e-6);
            assertTrue(MarkerShellAssembly.cells(node).contains(marker));
            assertEquals(heatShield, new Grid(design).blocks().get(marker));
            var tag = ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, design).getOrThrow();
            assertEquals(design, ShipDesign.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow());
            assertEquals(design, roundTrip(AssemblyDesignPatch.between(initial.design(), design), initial.design()));
        }
    }

    @Test
    public void marksDuplicatesAndObstructionsWhilePreservingOtherDraftEdits() {
        var blocks = deck(3);
        var marker = new BlockPos(1, -1, 1);
        var other = marker.east();
        blocks.put(marker, heatShield);
        blocks.put(other, heatShield);
        var duplicate = AssemblyHullEditor.apply(new Grid(ShipDesign.EMPTY), Settings.EMPTY, blocks, 20);
        assertEquals("heat_shields.blockspaceprogram.multiple", ((TranslatableContents) duplicate.error().getContents()).getKey());
        assertEquals(Set.of(marker, other), Set.copyOf(duplicate.diagnostics().getFirst().cells()));
        assertEquals(1, duplicate.design().nodes().size());
        var fits = MarkerShellAssembly.fit(blocks, Set.of(marker, other), Set.of());
        assertTrue(fits.values().stream().allMatch(match -> match.fit().diameter() == 1));
        var blocked = AssemblyHullEditor.apply(new Grid(duplicate.design()), duplicate.settings(),
                Map.of(other, Blocks.STONE.defaultBlockState()), 20);
        assertEquals("heat_shields.blockspaceprogram.blocked", ((TranslatableContents) blocked.error().getContents()).getKey());
        assertEquals(List.of(other), blocked.diagnostics().getFirst().cells());
        assertFalse(blocked.design().isSaveableBlueprint());
        var free = build(blocked.design(), blocked.settings(), Map.of(other, Blocks.AIR.defaultBlockState()));
        assertTrue(free.design().isValid());
        assertEquals(9, MarkerShellAssembly.cells(free.design().nodes().getLast()).size());
        assertNotNull(new Grid(free.design()).plan(request(Operation.PAINT, marker, Direction.DOWN, 1), ItemStack.EMPTY, 20).error());
        assertNotNull(new Grid(free.design()).plan(request(Operation.SHAPE, marker, Direction.DOWN, 1), ItemStack.EMPTY, 20).error());
    }

    @Test
    public void rejectsAPlacedPartIntersectingAShieldAndMarksTheCollisionCell() {
        var blocks = deck(3);
        var marker = new BlockPos(1, -1, 1);
        blocks.put(marker, heatShield);
        var ship = build(ShipDesign.EMPTY, Settings.EMPTY, blocks).design();
        var tank = ProceduralTank.create(4, 4, 4, DyeColor.WHITE).bake(ShellMaterial.get(ShellMaterial.Kind.TANK));
        var hit = Vec3.atBottomCenterOf(marker.above().west());
        var result = ShipPlacement.place(ship, tank, new ShipPlacement.Request(0, -1, -1, Direction.DOWN,
                Direction.UP, hit, 0, 1));
        assertEquals("heat_shield_blocked", result.error());
        assertSame(ship, result.design());
        assertEquals(List.of(marker.west()), result.obstruction().cells());
    }

    @Test
    public void rejectsOversizeShieldsBeforeRasterizingTheirFootprints() {
        var blocks = deck(1);
        for (int i = 1; i < 8000; i++) {
            blocks.put(new BlockPos(i, 0, 0), Blocks.STONE.defaultBlockState());
        }
        blocks.put(BlockPos.ZERO.below(), heatShield);
        var result = AssemblyHullEditor.apply(new Grid(ShipDesign.EMPTY), Settings.EMPTY, blocks, 8192);
        assertEquals("heat_shields.blockspaceprogram.footprint", ((TranslatableContents) result.error().getContents()).getKey());
        assertEquals(1, result.design().nodes().size());
        assertEquals(List.of(BlockPos.ZERO.below()), result.diagnostics().getFirst().cells());
    }

    @Test
    public void loadsAnOldLayerAsStoredWithoutRetrofittingAShell() {
        var blocks = deck(3);
        for (var cell : BlockPos.betweenClosed(0, -1, 0, 2, -1, 2)) {
            blocks.put(cell.immutable(), heatShield);
        }
        var hull = HullRegion.capture(blocks, BlockPos.ZERO);
        var old = new ShipDesign(List.of(ShipDesign.Node.hull(hull, BlockPos.ZERO)), List.of(), 1);
        var nbt = (CompoundTag) ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, old).getOrThrow();
        var data = nbt.getList("nodes", Tag.TAG_COMPOUND).getCompound(0).getCompound("hull");
        for (var entry : data.getList("palette", Tag.TAG_COMPOUND)) {
            var material = (CompoundTag) entry;
            var state = material.getCompound("state");
            if (state.getString("Name").endsWith("heat_shield")) {
                state.remove("Properties");
                material.putDouble("mass", 350);
            }
        }
        var restored = ShipDesign.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow();
        assertEquals(1, restored.nodes().size());
        assertEquals(blocks, new Grid(restored).blocks());
        assertEquals(old.fullMass() + 9 * 350, restored.fullMass(), 0);
        assertTrue(restored.isValid());
    }

    @Test
    public void shieldOwnsImpactsEvenAtTheHiddenMarker() throws ReflectiveOperationException {
        ShipDockingTest.bootstrap();
        try {
            for (int size : new int[]{1, 3}) {
                var blocks = deck(size);
                var marker = new BlockPos(size / 2, -1, size / 2);
                blocks.put(marker, heatShield);
                var design = build(ShipDesign.EMPTY, Settings.EMPTY, blocks).design();
                var state = new ShipFlightState(design, ShipPropellantData.EMPTY, new BitSet(), 0);
                var plot = SmoothTankHulls.plotBlocks(design, state.hull());
                assertTrue(plot.get(marker).state().getValue(HeatShieldBlock.HIDDEN));
                assertEquals(0, plot.get(marker).mass(), 0);
                assertEquals(size * size - 1, state.cells().size());
                var contacts = state.hullImpactBoxes().stream().filter(box -> box.part() == 1).toList();
                assertEquals(size * size, contacts.size());
                var tip = new Vector3d(marker.getX() + 0.5, -1, marker.getZ() + 0.5);
                var face = contacts.stream().filter(box -> box.bounds().minX() == marker.getX()
                        && box.bounds().minZ() == marker.getZ()).findFirst().orElseThrow();
                assertEquals(-1, face.bounds().minY(), 0);
                assertEquals(10, face.resistance(), 0);
                state.recordImpact(face.part(), tip, ShipImpact.excess(4, face.resistance()));
                assertTrue(state.applyDamage().isEmpty());
                double excess = ShipImpact.excess(12, face.resistance());
                state.recordImpact(face.part(), tip, excess);
                state.recordPenetration(new ShipImpact.Penetration(tip, new Vector3d(0, 1, 0),
                        ShipImpact.penetrationDepth(excess, 0.1)));
                assertEquals(List.of(1), state.applyDamage().stream().map(ShipFlightState.DamagedNode::index).toList());
                assertFalse(state.isDamaged(0));
            }
        } finally {
            ShipDockingTest.unloadConfig();
        }
    }

    @Test
    public void windwardShieldCoversTheHullUntilItBurnsThrough() {
        var blocks = deck(3);
        blocks.put(new BlockPos(1, -1, 1), heatShield);
        var design = build(ShipDesign.EMPTY, Settings.EMPTY, blocks).design();
        var aero = ShipAerodynamics.project(design, index -> false);
        assertEquals(0, aero.exposedArea(AeroProjection.Side.NEG_Y, 0), 0);
        assertEquals(9, aero.exposedArea(AeroProjection.Side.NEG_Y, 1), 0);
        assertEquals(3, aero.exposedArea(AeroProjection.Side.POS_X, 0), 0);
        var heating = new ReentryHeating(design, aero, 650, index -> false);
        var down = new Vector3d(0, -1, 0);
        var fuel = new double[2];
        assertTrue(heating.step(down, 1, 1000, 2, 1, fuel).isEmpty());
        assertEquals(ReentryTemperature.equilibrium(1000, 2) / 1600, heating.heatRatio(), 1e-5);
        assertTrue(heating.step(down, 1, 1600, 2, 1, fuel).get(1));
        heating.updateProjection(index -> index == 1);
        assertTrue(heating.step(down, 1, 1000, 2, 1, fuel).get(0));
        var sideways = new ReentryHeating(design, aero, 650, index -> false);
        assertTrue(sideways.step(new Vector3d(1, 0, 0), 1, 1000, 2, 1, fuel).get(0));
    }

    @Test
    public void keepsTheNoseInThePreviewWhenItsSupportIsRemoved() {
        var support = BlockPos.ZERO.above();
        var marker = support.above();
        var stone = Blocks.STONE.defaultBlockState();
        var initial = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(
                BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState(), support, stone, marker, noseCone,
                BlockPos.ZERO.east(), stone, support.east(), stone, marker.east(), stone));

        var edited = AssemblyHullEditor.apply(new Grid(initial.design()), initial.settings(),
                Map.of(support, Blocks.AIR.defaultBlockState()), 16);
        assertNotNull(edited.error());
        assertEquals("nose_cones.blockspaceprogram.no_support", ((TranslatableContents) edited.error().getContents()).getKey());
        var diagnostic = edited.diagnostics().getFirst();
        assertEquals(List.of(marker), diagnostic.cells());
        assertEquals(List.of(new ShipDesign.CutFace(marker, Direction.DOWN)), diagnostic.faces());
        var preview = edited.design();
        assertNotNull(preview);
        assertTrue(preview.isValidLayout());
        assertEquals(preview, roundTrip(AssemblyDesignPatch.between(initial.design(), preview), initial.design()));
        var nose = preview.nodes().getLast();
        assertTrue(MarkerShellAssembly.isNose(nose));
        assertEquals(Vec3.atBottomCenterOf(marker), nose.pose().position());
        assertEquals(0.5, nose.shell().profile().radius(), 0);
        assertEquals(NoseConeBlock.appearance(noseCone), nose.shell().nose().orElseThrow());

        var legacy = preview.remove(preview.nodes().size() - 1);
        assertEquals(preview, MarkerShellAssembly.withUnsupportedPreviews(legacy, new Grid(legacy).blocks()));
        assertEquals(preview, MarkerShellAssembly.withUnsupportedPreviews(preview, new Grid(preview).blocks()));
        assertEquals(initial.design(), build(preview, edited.settings(), Map.of(support, stone)).design());
    }

    @Test
    public void warnsForEachNoseConeOnTheSameDeckWithoutRejectingTheDraft() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var stone = Blocks.STONE.defaultBlockState();
        blocks.put(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState());
        for (var cell : BlockPos.betweenClosed(0, 0, 0, 2, 0, 2)) {
            blocks.putIfAbsent(cell.immutable(), stone);
        }
        var first = new BlockPos(1, 1, 1);
        var second = first.east();
        blocks.put(first, noseCone);
        blocks.put(second, noseCone);
        var result = build(ShipDesign.EMPTY, Settings.EMPTY, blocks);
        assertNull(result.error());
        assertEquals(2, result.diagnostics().size());
        for (var entry : result.diagnostics()) {
            assertEquals(AssemblyDiagnostic.Severity.WARNING, entry.severity());
            assertEquals("nose_cones.blockspaceprogram.multiple", ((TranslatableContents) entry.message().getContents()).getKey());
            assertEquals(Set.of(first, second), Set.copyOf(entry.cells()));
        }
        assertTrue(result.design().isSaveableBlueprint());
    }

    @Test
    public void rejectsATankInTheNoseAndMarksItsCollisionCell() {
        var marker = new BlockPos(1, 1, 1);
        var blocks = deck(3);
        blocks.put(marker, noseCone.setValue(NoseConeBlock.STYLE, NoseConeBlock.Style.OGIVE));
        var design = build(ShipDesign.EMPTY, Settings.EMPTY, blocks).design();
        var cell = marker.east();
        var result = placeTank(design, cell.below(), 1);
        assertEquals("nose_cone_blocked", result.error());
        assertSame(design, result.design());
        assertEquals(List.of(cell), result.obstruction().cells());
        assertEquals(result.obstruction().message(), AssemblyEditChecks.placement(result, RegistryAccess.EMPTY).notice());
    }

    @Test
    public void rejectsTheSymmetricGroupWhenOnlyTheCopyBlocksTheNose() {
        var blocks = deck(3);
        blocks.put(new BlockPos(1, 1, 1), noseCone.setValue(NoseConeBlock.STYLE, NoseConeBlock.Style.CONE));
        // Extend the hull below the deck to shift the symmetry axis without affecting the nose's width.
        blocks.put(new BlockPos(2, -1, 0), Blocks.STONE.defaultBlockState());
        blocks.put(new BlockPos(3, -1, 0), Blocks.STONE.defaultBlockState());
        var design = build(ShipDesign.EMPTY, Settings.EMPTY, blocks).design();
        var corner = new BlockPos(2, 0, 0);
        assertNull(placeTank(design, corner, 1).error());
        var result = placeTank(design, corner, 2);
        assertEquals(2, result.candidates().size());
        assertSame(design, result.design());
        assertEquals(List.of(new BlockPos(1, 1, 2)), result.obstruction().cells());
    }

    @Test
    public void checksStaleDraftsAndRefreshesObstructionsWhenTheTankIsRemovedOrRestored() {
        var deck = build(ShipDesign.EMPTY, Settings.EMPTY, deck(3));
        var marker = new BlockPos(1, 1, 1);
        var cell = marker.east();
        var placement = placeTank(deck.design(), cell.below(), 1);
        assertNull(placement.error());
        var layout = AssemblyHullEditor.apply(new Grid(placement.design()), deck.settings(),
                Map.of(marker, noseCone.setValue(NoseConeBlock.STYLE, NoseConeBlock.Style.OGIVE)), 16);
        var diagnostic = layout.diagnostics().getFirst();
        assertTrue(diagnostic.isError());
        assertEquals(List.of(cell), diagnostic.cells());
        assertFalse(layout.design().isSaveableBlueprint());

        var warning = new AssemblyDiagnostic(AssemblyDiagnostic.Severity.WARNING, Component.literal("Other warning"),
                List.of(BlockPos.ZERO), List.of());
        var stale = new AssemblyDraft(layout.design(), false, new AssemblyDraft.Editor(layout.settings(), List.of(warning)));
        var saved = AssemblyDraft.SERIALIZER.write(stale, RegistryAccess.EMPTY);
        var draft = AssemblyDraft.SERIALIZER.read(new AttachmentHolder() {}, saved, RegistryAccess.EMPTY);
        assertEquals(stale, draft);
        Supplier<FacilityLimit> limit = () -> new FacilityLimit(36, 36);
        var rejection = AssemblyEditChecks.save(draft.design(), draft.editor(), limit, limit);
        assertEquals(List.of(diagnostic, warning), rejection.diagnostics());
        assertNull(AssemblyEditChecks.load(draft.design(), RegistryAccess.EMPTY));
        assertEquals(List.of(diagnostic), AssemblyDraft.Editor.fromBlueprint(new Grid(draft.design())).diagnostics());

        var before = draft.editor().withCurrentShellObstructions(draft.design());
        int tank = draft.design().nodes().indexOf(draft.design().nodes().stream().filter(node -> node.part() != null)
                .findFirst().orElseThrow());
        var repaired = draft.design().remove(tank);
        var after = before.withCurrentShellObstructions(repaired);
        assertEquals(List.of(warning), after.diagnostics());
        assertNull(AssemblyEditChecks.save(repaired, after, limit, limit));
        var otherError = AssemblyDiagnostic.error(Component.literal("Other error"));
        assertEquals(List.of(otherError, warning), new AssemblyDraft.Editor(before.settings(), List.of(diagnostic, otherError, warning))
                .withCurrentShellObstructions(repaired).diagnostics());

        var history = new AssemblyHistory();
        history.record(draft.design(), repaired, before, after, "remove");
        var undo = history.undo();
        var restored = undo.patch().apply(repaired);
        assertEquals(List.of(diagnostic, warning), undo.editor().withCurrentShellObstructions(restored).diagnostics());
        var redo = history.redo();
        assertEquals(List.of(warning), redo.editor().withCurrentShellObstructions(redo.patch().apply(restored)).diagnostics());
    }

    @Test
    public void acceptsACornerOutsideTheContourAndRechecksStyleAndDeckSize() {
        var blocks = deck(3);
        var marker = new BlockPos(1, 1, 1);
        blocks.put(marker, noseCone.setValue(NoseConeBlock.STYLE, NoseConeBlock.Style.CONE));
        var deck = build(ShipDesign.EMPTY, Settings.EMPTY, blocks);
        var corner = new BlockPos(2, 0, 0);
        var placement = placeTank(deck.design(), corner, 1);
        assertNull(placement.error());
        var shell = deck.design().nodes().stream().filter(MarkerShellAssembly::isNose).findFirst().orElseThrow();
        assertTrue(shell.bounds().intersects(new AABB(corner.above())));
        assertFalse(MarkerShellAssembly.cells(shell).contains(corner.above()));

        var context = RegistryAccess.EMPTY.createSerializationContext(NbtOps.INSTANCE);
        var blueprint = ShipDesign.CODEC.encodeStart(context, placement.design()).getOrThrow();
        var loaded = ShipDesign.CODEC.parse(context, blueprint).getOrThrow();
        assertTrue(loaded.isSaveableBlueprint());
        var taller = AssemblyHullEditor.apply(new Grid(loaded), deck.settings(),
                Map.of(marker, noseCone.setValue(NoseConeBlock.STYLE, NoseConeBlock.Style.OGIVE)), 16);
        assertEquals(List.of(corner.above()), taller.diagnostics().getFirst().cells());
        assertFalse(taller.design().isSaveableBlueprint());
        var smaller = build(taller.design(), taller.settings(), Map.of(new BlockPos(0, 0, 2), Blocks.AIR.defaultBlockState()));
        assertTrue(smaller.design().isSaveableBlueprint());
        assertEquals(AssemblyDiagnostic.Severity.WARNING, smaller.diagnostics().getFirst().severity());
    }

    @Test
    public void excludesTheMarkerOnAnEvenDeckFromItsOwnObstructions() {
        var blocks = deck(2);
        blocks.put(BlockPos.ZERO.above(), noseCone.setValue(NoseConeBlock.STYLE, NoseConeBlock.Style.OGIVE));
        var design = build(ShipDesign.EMPTY, Settings.EMPTY, blocks).design();
        assertTrue(design.isSaveableBlueprint());
        var result = placeTank(design, BlockPos.ZERO.east(), 1);
        assertEquals(List.of(BlockPos.ZERO.east().above()), result.obstruction().cells());
    }

    @Test
    public void symmetryRotatesBrushesAndRejectsTheWholeGroupWhenTheGridDoesNotFit() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                blocks.put(new BlockPos(x, 0, z), Blocks.STONE.defaultBlockState());
            }
        }
        blocks.put(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState());
        var layout = build(ShipDesign.EMPTY, Settings.EMPTY, blocks);
        var grid = new Grid(layout.design());
        var brush = new ItemStack(Items.OAK_LOG);
        var plan = grid.plan(request(Operation.PLACE, new BlockPos(2, 0, 1), Direction.EAST, 4), brush, 20);
        assertNull(plan.error());
        assertEquals(4, plan.blocks().size());
        assertEquals(Direction.Axis.X, plan.blocks().get(new BlockPos(3, 0, 1)).getValue(BlockStateProperties.AXIS));
        assertEquals(Direction.Axis.Z, plan.blocks().get(new BlockPos(1, 0, 3)).getValue(BlockStateProperties.AXIS));
        var withCopy = build(layout.design(), layout.settings(), plan.blocks());
        assertNotNull(new Grid(withCopy.design()).plan(request(Operation.PLACE, new BlockPos(2, 0, 1), Direction.EAST, 4), brush, 20).error());

        blocks.keySet().removeIf(pos -> pos.getX() == 2);
        var rectangle = build(ShipDesign.EMPTY, Settings.EMPTY, blocks);
        assertNotNull(new Grid(rectangle.design()).plan(request(Operation.PLACE, new BlockPos(1, 0, 1), Direction.EAST, 4), brush, 20).error());
        assertNotNull(grid.plan(request(Operation.PLACE, BlockPos.ZERO, Direction.UP, 1), new ItemStack(Items.CHEST), 20).error());
        assertNotNull(grid.plan(request(Operation.PLACE, BlockPos.ZERO, Direction.UP, 1), new ItemStack(Items.BEDROCK), 20).error());
    }

    @Test
    public void keepsCutStageAndDropsAnAttachedPartWithDisconnectedBlocks() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        blocks.put(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState());
        blocks.put(BlockPos.ZERO.below(), separator);
        blocks.put(BlockPos.ZERO.below(2), Blocks.STONE.defaultBlockState());
        var layout = build(ShipDesign.EMPTY, Settings.EMPTY, blocks);
        var design = layout.design();
        assertEquals(2, design.hullNodeCount());
        assertEquals(1, design.links().size());

        var below = BlockPos.ZERO.below(2);
        int lower = design.links().getFirst().other(0);
        var request = new ShipPlacement.Request(lower, -1, -1, Direction.DOWN, Direction.UP,
                Vec3.atCenterOf(below).relative(Direction.DOWN, 0.5), 0, 1);
        var attached = ShipPlacement.place(design, enginePart(), request);
        assertNull(attached.error());
        design = new ShipDesign(attached.design().nodes(), attached.design().links(), 4).moveSeparator(0, 3)
                .moveEngine(attached.design().nodes().size() - 1, 2);

        var edited = build(design, layout.settings(), Map.of(BlockPos.ZERO.above(), Blocks.STONE.defaultBlockState()));
        assertEquals(3, edited.design().links().stream().filter(ShipDesign.Link::separable).findFirst().orElseThrow().separationStage());
        assertEquals(2, edited.design().nodes().stream().filter(node -> node.part() != null).findFirst().orElseThrow().engineStage());
        var removed = build(edited.design(), edited.settings(), Map.of(BlockPos.ZERO.below(), Blocks.AIR.defaultBlockState()));
        assertEquals(2, removed.design().hullBlockCount());
        assertEquals(0, removed.design().partCount());

        var history = new AssemblyHistory();
        var editor = new AssemblyDraft.Editor(edited.settings(), List.of());
        assertNotNull(history.record(edited.design(), removed.design(), editor, editor, "remove"));
        assertEquals(edited.design(), roundTrip(history.undo().patch(), removed.design()));
        assertEquals(removed.design(), roundTrip(history.redo().patch(), edited.design()));
    }

    @Test
    public void tankCapsReadTheHullMarkerBeforeAndAfterRebuilding() {
        for (int diameter : List.of(4, 2)) {
            var tank = ProceduralTank.create(diameter, diameter, 4, DyeColor.WHITE)
                    .bake(ShellMaterial.get(ShellMaterial.Kind.TANK));
            for (var hull : List.of(fuelTank, separator.setValue(BlockStateProperties.FACING, Direction.DOWN), separator)) {
                boolean marked = hull == separator;
                var deck = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, hull));
                var placed = placeOnHull(deck.design(), tank, BlockPos.ZERO, Direction.UP, -1, 1);
                assertEquals(1, placed.links().size());
                var link = placed.links().getFirst();
                assertEquals(marked, link.separable());
                assertEquals(marked ? 0 : -1, link.separationStage());
                assertEquals(-1, link.second().marker());
                assertEquals(Vec3.atBottomCenterOf(BlockPos.ZERO.above()), link.first().anchor());
                assertTrue(link.cutFaces().isEmpty());

                var rebuilt = build(placed, deck.settings(), Map.of(BlockPos.ZERO.east(), fuelTank));
                assertEquals(placed.links(), rebuilt.design().links());
                assertTrue(rebuilt.interstages().isEmpty());
            }
        }
    }

    @Test
    public void thePartsOwnSeparatorKeepsItsOverlapRuleOnEitherHullFace() {
        var box = PartFixtures.box(new BlockPos(1, 1, 1));
        for (double x : List.of(0.5, 0.25)) {
            var connector = new PartConnector(PartConnector.Kind.SEPARATION, new Vec3(x, 0, 0.5), Direction.DOWN, 1, 1);
            var part = new Part(box.size(), box.properties(), box.centerOfMass(), box.inertia(), box.types(),
                    List.of(connector), List.of(), Optional.empty(), Optional.empty(), List.of(), List.of(), List.of());
            for (var hull : List.of(fuelTank, separator)) {
                var deck = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, hull));
                var placed = placeOnHull(deck.design(), part, BlockPos.ZERO, Direction.UP, 0, 1);
                assertEquals(x == 0.5, ShipPlacement.fitsHullFace(placed.nodes().getLast(), BlockPos.ZERO, Direction.UP));
                assertEquals(1, placed.links().size());
                var link = placed.links().getFirst();
                assertTrue(link.separable());
                assertEquals(0, link.second().marker());
                assertEquals(connector.center(), link.second().anchor());

                var rebuilt = build(placed, deck.settings(), Map.of(BlockPos.ZERO.south(), fuelTank));
                assertEquals(placed.links(), rebuilt.design().links());
            }
        }
    }

    @Test
    public void symmetryReadsEachContactedHullFaceIndependently() {
        var east = BlockPos.ZERO.east(2);
        var deck = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(
                BlockPos.ZERO, separator.setValue(BlockStateProperties.FACING, Direction.WEST),
                BlockPos.ZERO.east(), fuelTank, east, fuelTank));
        var placed = placeOnHull(deck.design(), enginePart(), east, Direction.EAST, -1, 2);
        assertEquals(2, placed.links().size());
        assertEquals(Direction.EAST, placed.links().getFirst().first().normal());
        assertFalse(placed.links().getFirst().separable());
        assertEquals(Direction.WEST, placed.links().getLast().first().normal());
        assertTrue(placed.links().getLast().separable());

        var rebuilt = build(placed, deck.settings(), Map.of(east.below(), fuelTank));
        assertEquals(placed.links(), rebuilt.design().links());
    }

    @Test
    public void aWidePartUsesOneContactPerHullAndPrefersAMarkedNeighboringFace() {
        var center = BlockPos.ZERO.east();
        var marked = center.east();
        var deck = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(
                BlockPos.ZERO, separator.setValue(BlockStateProperties.FACING, Direction.EAST),
                center, fuelTank, marked, separator));
        var placed = placeOnHull(deck.design(), enginePart(new BlockPos(3, 1, 3)), center, Direction.UP, -1, 1);
        var partLinks = placed.links().stream().filter(link -> link.cutFaces().isEmpty()).toList();
        assertEquals(2, partLinks.size());
        assertEquals(2, partLinks.stream().map(link -> link.first().node()).distinct().count());
        var separation = partLinks.getFirst();
        assertTrue(separation.separable());
        assertEquals(Vec3.atBottomCenterOf(marked.above()), separation.first().anchor());
        assertFalse(partLinks.getLast().separable());

        var rebuilt = build(placed, deck.settings(), Map.of(center.below(), fuelTank));
        // The nodes may be reordered by the rebuild.
        assertEquals(partLinks.stream().map(ShipDesign.Link::separable).toList(), rebuilt.design().links().stream()
                .filter(link -> link.cutFaces().isEmpty()).map(ShipDesign.Link::separable).toList());
        assertEquals(separation.first().anchor(), rebuilt.design().links().stream()
                .filter(link -> link.separable() && link.cutFaces().isEmpty()).findFirst().orElseThrow().first().anchor());
    }

    @Test
    public void savesTheChosenStageAndKeepsOldRigidBlueprintsOnLoad() {
        var deck = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, separator));
        var tank = ProceduralTank.create(4, 4, 4, DyeColor.WHITE).bake(ShellMaterial.get(ShellMaterial.Kind.TANK));
        var placed = placeOnHull(deck.design(), tank, BlockPos.ZERO, Direction.UP, -1, 1);
        var staged = new ShipDesign(placed.nodes(), placed.links(), 4).moveSeparator(0, 3);
        var edited = build(staged, deck.settings(), Map.of(BlockPos.ZERO.east(), Blocks.STONE.defaultBlockState()));
        assertEquals(staged.links(), edited.design().links());
        assertEquals(4, edited.design().stageCount());

        var history = new AssemblyHistory();
        var editor = new AssemblyDraft.Editor(deck.settings(), List.of());
        assertNotNull(history.record(staged, edited.design(), editor, editor, "place"));
        var undone = roundTrip(history.undo().patch(), edited.design());
        assertEquals(staged, undone);
        var redone = roundTrip(history.redo().patch(), undone);
        assertEquals(edited.design(), redone);

        var link = placed.links().getFirst();
        var legacy = new ShipDesign(placed.nodes(),
                List.of(new ShipDesign.Link(link.first(), link.second(), true, false, -1)), 1);
        for (var design : List.of(placed, legacy, redone)) {
            var tag = ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, design).getOrThrow();
            var loaded = ShipDesign.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
            assertEquals(design, loaded);
            assertNull(AssemblyEditChecks.load(loaded, RegistryAccess.EMPTY));
        }
    }

    @Test
    public void aWideEngineConnectsEachHullRegionOnceAndUsesTheMarkedFace() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var stone = Blocks.STONE.defaultBlockState();
        for (var cell : BlockPos.betweenClosed(0, 0, 0, 2, 0, 2)) {
            blocks.put(cell.immutable(), stone);
            blocks.put(cell.above(2), stone);
        }
        var lower = new BlockPos(1, 0, 1);
        var upper = lower.above(2);
        blocks.put(lower, separator);
        blocks.put(upper, Blocks.IRON_BLOCK.defaultBlockState());
        var engine = ShipDesign.Node.placed(enginePart(new BlockPos(3, 1, 3)), new PartPose(new BlockPos(0, 4, 0),
                PartPose.ROOT.rotation()));
        var contacts = HullAssembly.hullContacts(engine, BlockPos.ZERO, List.of(), 0);
        contacts.removeIf(face -> !blocks.containsKey(face.block()));
        var attached = new HullAssembly.AttachedParts(new ShipDesign(List.of(engine), List.of(), 1), Map.of(0, contacts));
        var result = HullAssembly.build(blocks, BlockPos.ZERO, Vec3.atCenterOf(upper), attached, Map.of(), 384,
                ShipDesign.MAX_HULL_NODES, true, false, (marker, shell, cells, blocked) -> {});
        var design = result.design();
        assertNull(result.error());
        assertEquals(2, design.hullNodeCount());
        assertEquals(2, design.links().size());
        assertEquals(2, design.stageCount());
        assertTrue(result.interstages().isEmpty());
        int cut = design.links().getFirst().separable() ? 0 : 1;
        var link = design.links().get(cut);
        assertTrue(link.separable());
        assertEquals(-1, link.second().marker());
        assertEquals(1, link.separationStage());
        assertEquals(Vec3.atCenterOf(lower).relative(Direction.UP, 0.5), link.first().anchor());
        assertEquals(2, design.tree(Set.of(cut)).size());
        assertTrue(design.tree(Set.of(cut)).stream().map(branch -> design.nodes().get(branch.node()))
                .anyMatch(node -> engine.part().equals(node.part()) && node.engineStage() == 1));

        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        ShipDesign loaded;
        try {
            ShipDesign.BLUEPRINT_STREAM_CODEC.encode(buffer, design);
            loaded = ShipDesign.BLUEPRINT_STREAM_CODEC.decode(buffer);
        } finally {
            buffer.release();
        }
        assertEquals(design, loaded);
        var grid = new Grid(loaded);
        var settings = Settings.fromBlueprint(grid);
        var edited = build(loaded, settings, Map.of(lower.east(), Blocks.AIR.defaultBlockState()));
        assertEquals(17, edited.design().hullBlockCount());
        assertEquals(1, edited.design().partCount());
        assertEquals(1, edited.design().links().stream().filter(ShipDesign.Link::separable).count());
        assertEquals(1, edited.design().links().stream().filter(ShipDesign.Link::separable)
                .findFirst().orElseThrow().separationStage());

        var rigid = build(edited.design(), edited.settings(), Map.of(lower, stone)).design();
        assertEquals(2, rigid.links().size());
        assertTrue(rigid.links().stream().noneMatch(ShipDesign.Link::separable));
        assertEquals(1, java.util.Arrays.stream(StagePerformance.tankGroups(rigid)).distinct().count());
    }

    @Test
    public void partialFaceOverlapDoesNotAttachAPlainPart() {
        var offset = new PartPose(new BlockPos(1, 4, 0), PartPose.ROOT.rotation());
        var engine = ShipDesign.Node.placed(enginePart(), offset);
        assertTrue(HullAssembly.hullContacts(engine, BlockPos.ZERO, List.of(), 0).isEmpty());
    }

    @Test
    public void componentBlueprintsRoundTripWithoutBeingLaunchable() {
        var hull = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, Blocks.STONE.defaultBlockState())).design();
        var parts = new ShipDesign(List.of(ShipDesign.Node.placed(enginePart(), PartPose.ROOT)), List.of(), 1);
        for (var design : List.of(hull, parts)) {
            assertTrue(design.isSaveableBlueprint());
            assertFalse(design.hasCommandNode());
            assertFalse(design.isValid());
            var tag = ShipDesign.CODEC.encodeStart(NbtOps.INSTANCE, design).getOrThrow();
            assertEquals(design, ShipDesign.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow());
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
            try {
                ShipDesign.BLUEPRINT_STREAM_CODEC.encode(buffer, design);
                assertEquals(design, ShipDesign.BLUEPRINT_STREAM_CODEC.decode(buffer));
                assertFalse(buffer.isReadable());
            } finally {
                buffer.release();
            }
        }
        assertEquals("insert_requires_hull", failure(BlueprintInsertion.insert(new Grid(hull), Settings.fromBlueprint(new Grid(hull)),
                new BlueprintInsertion.Source(parts), new BlueprintInsertion.Request(BlockPos.ZERO, Direction.UP, Direction.DOWN, 0, 1),
                32, RegistryAccess.EMPTY).error()));
    }

    @Test
    public void stackingUsesOnlyTheContactLayersAndFloorsNegativeOffsets() {
        var origin = BlockPos.ZERO;
        var lower = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(origin, separator,
                origin.below(), Blocks.IRON_BLOCK.defaultBlockState(), origin.below().east(), fuelTank));
        var upper = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(origin, fuelTank, origin.east(), fuelTank,
                origin.above(), Blocks.STONE.defaultBlockState()));
        var layout = new StackedAssembly(lower.design(), OctahedralGroup.IDENTITY, upper.design());
        assertEquals(new BlockPos(-1, 1, 0), layout.offset());
        var result = layout.inspect(Map.of(), 6);
        assertNull(result.error());
        var design = result.snapshot().design();
        assertTrue(design.isValid());
        assertTrue(design.nodes().getFirst().isCommandNode());
        assertEquals(6, design.hullBlockCount());
        assertEquals(2, design.hullNodeCount());
        assertTrue(design.links().getFirst().separable());
        assertEquals("hull_too_large", failure(layout.inspect(Map.of(), 5).error()));
    }

    @Test
    public void stackRotatesOnlyTheBoosterAndAcceptsAnUpperDownwardSeparator() {
        var core = Blocks.IRON_BLOCK.defaultBlockState();
        var pos = BlockPos.ZERO;
        var lower = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(pos, core, pos.east(), fuelTank));
        var down = separator.setValue(BlockStateProperties.FACING, Direction.DOWN);
        var upper = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(pos, down, pos.above(), core,
                pos.above().east(), Blocks.STONE.defaultBlockState()));
        var yaw = PartPose.align(Direction.UP, Direction.EAST, Direction.UP, Direction.SOUTH);
        var layout = new StackedAssembly(lower.design(), yaw, upper.design());
        var result = layout.inspect(Map.of(), 12);
        assertNull(result.error());
        var design = result.snapshot().design();
        assertTrue(design.isValid());
        var grid = new Grid(design);
        assertEquals(0, grid.owner(layout.offset()));
        assertEquals(Blocks.STONE.defaultBlockState(), grid.blocks().get(layout.offset().above().east()));
        assertEquals(fuelTank, grid.blocks().get(layout.offset().below().south()));
    }

    @Test
    public void stackRejectsMissingOrUnconnectedMarkers() {
        var origin = BlockPos.ZERO;
        var core = Blocks.IRON_BLOCK.defaultBlockState();
        var upper = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(origin, core));
        for (var marker : List.of(fuelTank, separator.setValue(BlockStateProperties.FACING, Direction.DOWN))) {
            var lower = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(origin, marker));
            var result = new StackedAssembly(lower.design(), OctahedralGroup.IDENTITY, upper.design()).inspect(Map.of(), 8);
            assertNull(result.snapshot());
            assertEquals("launch.blockspaceprogram.stack_separator",
                    ((TranslatableContents) result.error().getContents()).getKey());
        }
        var lower = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(origin, fuelTank, origin.east(), fuelTank,
                origin.east(2), separator));
        var missed = new StackedAssembly(lower.design(), OctahedralGroup.IDENTITY, upper.design()).inspect(Map.of(), 8);
        assertNull(missed.snapshot());
    }

    @Test
    public void stackRebuildsDefaultStagesAroundAnAttachedUpperEngine() {
        var origin = BlockPos.ZERO;
        var lower = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(origin, separator,
                origin.below(), Blocks.IRON_BLOCK.defaultBlockState()));
        var upper = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(origin, Blocks.IRON_BLOCK.defaultBlockState()));
        var booster = withEngine(lower.design(), 0, origin.below(), Direction.DOWN, 4, 2);
        var payload = withEngine(upper.design(), 0, origin, Direction.DOWN, 4, 3);
        var stack = new StackedAssembly(booster, OctahedralGroup.IDENTITY, payload);
        var result = stack.inspect(Map.of(), 32);
        assertNull(result.error());
        var design = result.snapshot().design();
        assertTrue(design.isValid());
        assertEquals(2, design.partCount());
        assertEquals(1, design.links().stream().filter(ShipDesign.Link::separable).count());
        assertEquals(2, design.stageCount());
        for (var node : design.nodes()) {
            if (node.part() != null) assertEquals(node.bounds().minY < stack.plane() ? 0 : 1, node.engineStage());
        }
    }

    @Test
    public void stackRemapsOnlyTheRecoveredTanksAndPreservesNewFuel() {
        var origin = BlockPos.ZERO;
        var lower = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(origin, separator,
                origin.below(), Blocks.IRON_BLOCK.defaultBlockState()));
        var upper = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(origin, Blocks.IRON_BLOCK.defaultBlockState()));
        var booster = placeOnHull(lower.design(), oneMeterTank(), origin.below(), Direction.DOWN, -1, 1);
        var payload = placeOnHull(upper.design(), oneMeterTank(), origin, Direction.UP, -1, 1);
        var stack = new StackedAssembly(booster, OctahedralGroup.IDENTITY, payload);
        var result = stack.inspect(Map.of(), 32);
        assertNull(result.error());
        var design = result.snapshot().design();
        var saved = new ShipPropellantData(ShipPropellantData.encode(new double[] {0, 11.5}),
                ShipPropellantData.encode(new double[] {0, 0}));
        var next = stack.propellant(design, saved, false, false);
        var dry = stack.propellant(design, saved, true, true);
        for (int i = 0; i < design.nodes().size(); i++) {
            var node = design.nodes().get(i);
            if (node.part() == null) continue;
            double expected = node.bounds().minY < stack.plane() ? 11.5 : StagePerformance.fuelCapacity(node);
            assertEquals(expected, next.fuel().getDouble(i), 1e-8);
            assertEquals(node.bounds().minY < stack.plane() ? 11.5 : 0, dry.fuel().getDouble(i), 1e-8);
        }
        var amounts = new double[] {0, 0, 1200};
        StackedAssembly.distribute(amounts, ShipPropellantData.encode(new double[] {500, 120}),
                new double[][] {{2, 3, 0}, {1, 0, 0}});
        assertEquals(320, amounts[0], 1e-8);
        assertEquals(300, amounts[1], 1e-8);
        assertEquals(1200, amounts[2], 1e-8);
    }

    @Test
    public void insertsLowerStageBeforeOriginalActionsAndUndoesAsOneStep() {
        var upper = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState()));
        var initial = withEngine(upper.design(), 0, BlockPos.ZERO, Direction.EAST, 4, 2);
        var lower = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, separator,
                BlockPos.ZERO.below(), Blocks.STONE.defaultBlockState()));
        var incoming = withEngine(lower.design(), 0, BlockPos.ZERO.below(), Direction.DOWN, 3, 1);
        var request = new BlueprintInsertion.Request(BlockPos.ZERO, Direction.DOWN, Direction.UP, 0, 1);
        var result = insert(initial, upper.settings(), incoming, request, 32);
        assertNull(result.error());
        assertTrue(result.design().isValid());
        assertEquals(BlockPos.ZERO, result.settings().anchor());
        assertTrue(result.design().nodes().getFirst().isCommandNode());
        assertEquals(7, result.design().stageCount());
        assertEquals(List.of(3), result.design().links().stream().filter(ShipDesign.Link::separable)
                .map(ShipDesign.Link::separationStage).toList());
        assertEquals(List.of(1, 5), result.design().nodes().stream().filter(node -> node.part() != null)
                .map(ShipDesign.Node::engineStage).sorted().toList());

        var history = new AssemblyHistory();
        var before = new AssemblyDraft.Editor(upper.settings(), List.of());
        var after = new AssemblyDraft.Editor(result.settings(), List.of());
        var patch = history.record(initial, result.design(), before, after, "insert");
        assertEquals(result.design(), roundTrip(patch, initial));
        var undo = history.undo();
        assertEquals(before, undo.editor());
        assertEquals(initial, roundTrip(undo.patch(), result.design()));
        assertNull(history.undo());
        assertEquals(result.design(), roundTrip(history.redo().patch(), initial));
    }

    @Test
    public void symmetricalCopiesShareActionsAndAllTouchTheCore() {
        var core = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState()));
        var inner = separator.setValue(BlockStateProperties.FACING, Direction.WEST);
        var booster = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, inner, BlockPos.ZERO.east(),
                Blocks.STONE.defaultBlockState()));
        var incoming = withEngine(booster.design(), 0, BlockPos.ZERO.east(), Direction.DOWN, 2, 1);
        for (int symmetry : new int[]{2, 4}) {
            var request = new BlueprintInsertion.Request(BlockPos.ZERO, Direction.EAST, Direction.WEST, 0, symmetry);
            var result = insert(core.design(), core.settings(), incoming, request, 20);
            assertNull(result.error());
            assertEquals(symmetry * 2 + 1, result.design().hullBlockCount());
            var cuts = result.design().links().stream().filter(ShipDesign.Link::separable).toList();
            assertEquals(symmetry, cuts.size());
            assertTrue(cuts.stream().allMatch(link -> link.separationStage() == 2));
            assertEquals(symmetry, result.design().partCount());
            assertTrue(result.design().nodes().stream().filter(node -> node.part() != null).allMatch(node -> node.engineStage() == 1));
            assertTrue(result.design().isValidLayout());
        }
    }

    @Test
    public void mirroredJunctionsShareAStageWhenTheCommandNodeMovesToOneCopy() {
        var core = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, Blocks.STONE.defaultBlockState()));
        var incoming = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, separator.setValue(
                BlockStateProperties.FACING, Direction.WEST), BlockPos.ZERO.east(), Blocks.IRON_BLOCK.defaultBlockState()));
        var request = new BlueprintInsertion.Request(BlockPos.ZERO, Direction.EAST, Direction.WEST, 0, 2);
        var result = insert(core.design(), core.settings(), incoming.design(), request, 20);
        assertNull(result.error());
        assertTrue(result.design().nodes().getFirst().isCommandNode());
        var cuts = result.design().links().stream().filter(ShipDesign.Link::separable).toList();
        assertEquals(2, cuts.size());
        assertEquals(cuts.getFirst().separationStage(), cuts.getLast().separationStage());
    }

    @Test
    public void slabInsertionAndPreviewAgreeForUprightInvertedAndSidewaysCopies() {
        var deck = build(ShipDesign.EMPTY, Settings.EMPTY, deck(3));
        var grid = new Grid(deck.design());
        var target = new BlockPos(2, 0, 1);
        var slab = Blocks.SMOOTH_STONE_SLAB.defaultBlockState();
        var source = new BlueprintInsertion.Source(build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, slab)).design());
        for (int symmetry : List.of(1, 2, 4)) {
            for (var face : List.of(Direction.DOWN, Direction.UP, Direction.EAST)) {
                var request = new BlueprintInsertion.Request(target, face, Direction.UP, 0, symmetry);
                var preview = BlueprintInsertion.preview(grid, source, request, true, 20, RegistryAccess.EMPTY);
                var result = BlueprintInsertion.insert(grid, deck.settings(), source, request, 20, RegistryAccess.EMPTY);
                assertEquals(symmetry, preview.copies().size());
                assertEquals(preview.error(), result.error());
                if (face == Direction.EAST) {
                    assertEquals("insert_direction", failure(result.error()));
                    assertNull(result.design());
                } else {
                    assertNull(result.error());
                    assertTrue(result.design().isSaveableBlueprint());
                    var placed = new Grid(result.design()).blocks();
                    for (var copy : preview.copies()) {
                        var state = placed.get(BlueprintInsertion.cell(copy, BlockPos.ZERO));
                        assertEquals(face == Direction.DOWN ? SlabType.BOTTOM : SlabType.TOP,
                                state.getValue(BlockStateProperties.SLAB_TYPE));
                    }
                }
            }
        }
        var both = slab.setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE);
        var full = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, both)).design();
        var side = new BlueprintInsertion.Request(target, Direction.EAST, Direction.UP, 0, 1);
        var result = insert(deck.design(), deck.settings(), full, side, 20);
        assertNull(result.error());
        assertEquals(both, new Grid(result.design()).blocks().get(target.east()));
    }

    @Test
    public void invertingStairsAndOpenDoorsReversesTheirHandedness() {
        var core = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState()));
        var stair = Blocks.STONE_STAIRS.defaultBlockState().setValue(BlockStateProperties.STAIRS_SHAPE, StairsShape.OUTER_LEFT);
        var stairs = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, stair));
        var flip = new BlueprintInsertion.Request(BlockPos.ZERO, Direction.UP, Direction.UP, 0, 1);
        var inverted = insert(core.design(), core.settings(), stairs.design(), flip, 10);
        assertNull(inverted.error());
        var top = new Grid(inverted.design()).blocks().get(BlockPos.ZERO.above());
        assertEquals(Half.TOP, top.getValue(BlockStateProperties.HALF));
        assertEquals(StairsShape.OUTER_RIGHT, top.getValue(BlockStateProperties.STAIRS_SHAPE));

        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(BlockStateProperties.OPEN, true);
        var doors = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, door, BlockPos.ZERO.above(),
                door.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER)));
        var result = insert(core.design(), core.settings(), doors.design(), flip, 10);
        assertNull(result.error());
        assertTrue(result.design().isValid());
        var placed = new Grid(result.design()).blocks();
        assertEquals(DoubleBlockHalf.LOWER, placed.get(BlockPos.ZERO.above()).getValue(BlockStateProperties.DOUBLE_BLOCK_HALF));
        assertEquals(DoorHingeSide.RIGHT, placed.get(BlockPos.ZERO.above()).getValue(BlockStateProperties.DOOR_HINGE));
        assertEquals(DoubleBlockHalf.UPPER, placed.get(BlockPos.ZERO.above(2)).getValue(BlockStateProperties.DOUBLE_BLOCK_HALF));
        var side = new BlueprintInsertion.Request(BlockPos.ZERO, Direction.EAST, Direction.UP, 0, 1);
        assertEquals("insert_direction", failure(insert(core.design(), core.settings(), doors.design(), side, 10).error()));
    }

    @Test
    public void alignsToLayerCenterAndTurnsPartsAndBlocksWithTheSourceFace() {
        var log = Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
        var alignment = Map.of(new BlockPos(1, 2, 3), log, new BlockPos(3, 2, 3), log,
                new BlockPos(5, 2, 3), log, new BlockPos(1, 1, 3), log);
        assertEquals(new BlockPos(3, 2, 3), BlueprintInsertion.alignmentBlock(alignment, Direction.UP));

        var core = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState()));
        var booster = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, log));
        var incoming = withEngine(booster.design(), 0, BlockPos.ZERO, Direction.DOWN, 1, 0);
        for (int turns = 0; turns < 4; turns++) {
            var request = new BlueprintInsertion.Request(BlockPos.ZERO, Direction.EAST, Direction.UP, turns, 1);
            var result = insert(core.design(), core.settings(), incoming, request, 10);
            assertNull(result.error());
            var grid = new Grid(result.design());
            assertEquals(Direction.Axis.X, grid.blocks().get(BlockPos.ZERO.east()).getValue(BlockStateProperties.AXIS));
            var engine = result.design().nodes().stream().filter(node -> node.part() != null).findFirst().orElseThrow();
            assertEquals(Direction.EAST, engine.pose().rotation().rotate(Direction.DOWN));
            assertEquals(ShipPlacement.turn(Direction.UP, Direction.EAST, turns), engine.pose().rotation().rotate(Direction.EAST));
            assertTrue(result.design().isValidLayout());
        }
    }

    @Test
    public void rejectsBlockedDisconnectedAndOversizeCopiesWithoutMerging() {
        var core = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState(),
                BlockPos.ZERO.west(), Blocks.STONE.defaultBlockState(), BlockPos.ZERO.west().west(), Blocks.STONE.defaultBlockState()));
        var grid = new Grid(core.design());
        var incoming = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, Blocks.STONE.defaultBlockState())).design();
        var source = new BlueprintInsertion.Source(incoming);
        var west = new BlueprintInsertion.Request(BlockPos.ZERO, Direction.WEST, Direction.EAST, 0, 2);
        var overlaps = BlueprintInsertion.preview(grid, source, west, true, 20, RegistryAccess.EMPTY);
        assertEquals("insert_overlap", failure(overlaps.error()));
        assertEquals(2, overlaps.copies().size());

        var inAir = BlueprintInsertion.preview(grid, source, west, false, 20, RegistryAccess.EMPTY);
        assertEquals("insert_no_contact", failure(inAir.error()));
        assertEquals(2, inAir.copies().size());
        var east = new BlueprintInsertion.Request(BlockPos.ZERO, Direction.EAST, Direction.WEST, 0, 1);
        assertEquals("hull_too_large", failure(insert(core.design(), core.settings(), incoming, east, 3).error()));

        var withPart = withEngine(core.design(), 0, BlockPos.ZERO, Direction.EAST, 1, 0);
        assertEquals("insert_overlap", failure(insert(withPart, core.settings(), incoming, east, 20).error()));
        var missed = new BlueprintInsertion.Request(BlockPos.ZERO.above(), Direction.UP, Direction.DOWN, 0, 1);
        assertEquals("insert_no_contact", failure(insert(core.design(), core.settings(), incoming, missed, 20).error()));
    }

    @Test
    public void checksTheEntireSymmetricPlacementBeforeChangingTheDraft() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int x = 0; x < ShipDesign.MAX_PARTS; x++) {
            blocks.put(BlockPos.ZERO.east(x), Blocks.STONE.defaultBlockState());
        }
        var deck = build(ShipDesign.EMPTY, Settings.EMPTY, blocks);
        var base = deck.design();
        // Leave the two ends free for a pair of mirrored engines.
        for (int x = 1; x < ShipDesign.MAX_PARTS - 1; x++) {
            base = withEngine(base, 0, BlockPos.ZERO.east(x), Direction.DOWN, 1, 0);
        }
        var pair = new ShipPlacement.Request(0, -1, -1, Direction.DOWN, Direction.UP,
                Vec3.atBottomCenterOf(BlockPos.ZERO), 0, 2);
        var exact = ShipPlacement.place(base, enginePart(), pair);
        assertNull(AssemblyEditChecks.placement(exact, RegistryAccess.EMPTY));
        assertEquals(ShipDesign.MAX_PARTS, exact.design().partCount());
        assertTrue(exact.design().isSaveableBlueprint());

        var before = withEngine(base, 0, BlockPos.ZERO, Direction.UP, 1, 0);
        var rejected = ShipPlacement.place(before, enginePart(), pair);
        assertEquals("part_limit", AssemblyEditChecks.placement(rejected, RegistryAccess.EMPTY).message());
        assertEquals(2, rejected.candidates().size());
        assertSame(before, rejected.design());
        assertEquals(ShipDesign.MAX_PARTS - 1, before.partCount());
    }

    @Test
    public void twofoldAndFourfoldPlacementsAtTheNodeLimitCanSyncAndSave() {
        for (int symmetry : List.of(2, 4)) {
            int startingNodes = ShipDesign.MAX_ASSEMBLY_NODES - symmetry;
            var deck = deckWithNoseCones(startingNodes - 1);
            var before = deck.design();
            assertEquals(startingNodes, before.nodes().size());
            var placement = ShipPlacement.place(before, oneMeterTank(), underDeck(new BlockPos(6, 0, 3), symmetry));

            assertNull(placement.error());
            assertNull(AssemblyEditChecks.placement(placement, RegistryAccess.EMPTY));
            var atLimit = placement.design();
            assertEquals(ShipDesign.MAX_ASSEMBLY_NODES, atLimit.nodes().size());
            assertEquals(symmetry, atLimit.partCount());

            var editor = new AssemblyDraft.Editor(deck.settings(), deck.diagnostics());
            var history = new AssemblyHistory();
            assertEquals(atLimit, roundTrip(history.record(before, atLimit, editor, editor, "place"), before));
            var draft = new AssemblyDraft(atLimit, false, editor);
            var saved = AssemblyDraft.SERIALIZER.write(draft, RegistryAccess.EMPTY);
            assertEquals(draft, AssemblyDraft.SERIALIZER.read(new AttachmentHolder() {}, saved, RegistryAccess.EMPTY));

            assertEquals(before, roundTrip(history.undo().patch(), atLimit));
            assertEquals(atLimit, roundTrip(history.redo().patch(), before));
        }
    }

    @Test
    public void rejectsTheWholePlacementWhenShellsLeaveTooFewNodesForSymmetry() {
        for (int symmetry : List.of(2, 4)) {
            var deck = deckWithNoseCones(ShipDesign.MAX_ASSEMBLY_NODES - symmetry - 1);
            var tank = oneMeterTank();
            var legal = ShipPlacement.place(deck.design(), tank, underDeck(new BlockPos(4, 0, 3), 1));
            assertNull(AssemblyEditChecks.placement(legal, RegistryAccess.EMPTY));
            var before = legal.design();
            assertEquals(ShipDesign.MAX_ASSEMBLY_NODES - symmetry + 1, before.nodes().size());
            var editor = new AssemblyDraft.Editor(deck.settings(), deck.diagnostics());
            var history = new AssemblyHistory();
            assertNotNull(history.record(deck.design(), before, editor, editor, "place"));

            var rejected = ShipPlacement.place(before, tank, underDeck(new BlockPos(6, 0, 3), symmetry));
            assertEquals("part_limit", rejected.error());
            assertEquals("part_limit", AssemblyEditChecks.placement(rejected, RegistryAccess.EMPTY).message());
            assertEquals(symmetry, rejected.candidates().size());
            assertSame(before, rejected.design());
            var undo = history.undo();
            assertEquals(editor, undo.editor());
            assertEquals(deck.design(), roundTrip(undo.patch(), before));
        }
    }

    @Test
    public void placementCommitChecksDraftLimitsEvenWhenAResultFitsTheFlightLayout() {
        var before = deckWithNoseCones(ShipDesign.MAX_ASSEMBLY_NODES - 3).design();
        var tank = oneMeterTank();
        var pair = ShipPlacement.place(before, tank, underDeck(new BlockPos(6, 0, 3), 2)).design();
        var single = ShipPlacement.place(before, tank, underDeck(new BlockPos(4, 0, 3), 1)).design();
        var nodes = new ArrayList<>(pair.nodes());
        var links = new ArrayList<>(pair.links());
        var singleLink = single.links().getLast();
        links.add(singleLink.withNodes(singleLink.first().node(), nodes.size()));
        nodes.add(single.nodes().getLast());
        var oversized = new ShipDesign(nodes, links, pair.stageCount());
        assertEquals(ShipDesign.MAX_ASSEMBLY_NODES + 1, oversized.nodes().size());
        assertTrue(oversized.isValidLayout());
        assertNull(AssemblyEditChecks.layout(oversized, RegistryAccess.EMPTY));

        var candidate = new ShipPlacement.Result(oversized, null, 0, List.of(nodes.getLast()));
        assertEquals("part_limit", AssemblyEditChecks.placement(candidate, RegistryAccess.EMPTY).message());
    }

    @Test
    public void stillPlacesOrdinaryStackMirrorsOnMatchingConnectors() {
        var box = PartFixtures.box(new BlockPos(1, 1, 1));
        var west = new PartConnector(PartConnector.Kind.STACK, new Vec3(0, 0.5, 0.5), Direction.WEST, 1, 1);
        var east = new PartConnector(PartConnector.Kind.STACK, new Vec3(1, 0.5, 0.5), Direction.EAST, 1, 1);
        var root = new Part(box.size(), box.properties(), box.centerOfMass(), box.inertia(), box.types(),
                List.of(west, east), List.of(), Optional.empty(), Optional.empty(), List.of(), List.of(), List.of());
        var before = new ShipDesign(List.of(ShipDesign.Node.placed(root, PartPose.ROOT)), List.of(), 1);
        var request = new ShipPlacement.Request(0, 0, 0, Direction.WEST, Direction.DOWN, Vec3.ZERO, 0, 2);
        var placement = ShipPlacement.place(before, oneMeterTank(), request);

        assertNull(AssemblyEditChecks.placement(placement, RegistryAccess.EMPTY));
        assertEquals(0, placement.skippedMirrors());
        assertEquals(3, placement.design().partCount());
        assertEquals(2, placement.design().links().size());
        assertTrue(placement.design().isSaveableBlueprint());
    }

    private static AssemblyHullEditor.Result deckWithNoseCones(int noseCount) {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        int noses = 0;
        for (var cell : BlockPos.betweenClosed(0, 0, 0, 8, 0, 6)) {
            blocks.put(cell.immutable(), Blocks.STONE.defaultBlockState());
            if (noses < noseCount) {
                blocks.put(cell.above(), noseCone);
                noses++;
            }
        }
        blocks.put(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState());
        return build(ShipDesign.EMPTY, Settings.EMPTY, blocks);
    }

    private static ShipPlacement.Request underDeck(BlockPos cell, int symmetry) {
        return new ShipPlacement.Request(0, -1, -1, Direction.DOWN, Direction.UP,
                Vec3.atBottomCenterOf(cell), 0, symmetry);
    }

    private static Part oneMeterTank() {
        return ProceduralTank.create(4, 4, 4, DyeColor.WHITE).bake(ShellMaterial.get(ShellMaterial.Kind.TANK));
    }

    @Test
    public void appliesFacilityLimitsWhenSavingButAllowsEditingBelowTheHardLimit() {
        var deck = build(ShipDesign.EMPTY, Settings.EMPTY, Map.of(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState(),
                BlockPos.ZERO.east(), Blocks.STONE.defaultBlockState()));
        Supplier<FacilityLimit> one = () -> new FacilityLimit(1, 1);
        Supplier<FacilityLimit> two = () -> new FacilityLimit(2, 2);
        var editor = new AssemblyDraft.Editor(deck.settings(), deck.diagnostics());
        var first = withEngine(deck.design(), 0, BlockPos.ZERO, Direction.DOWN, 1, 0);
        var second = withEngine(first, 0, BlockPos.ZERO.east(), Direction.DOWN, 1, 0);
        assertNull(AssemblyEditChecks.save(first, editor, one, two));
        assertNull(AssemblyEditChecks.load(second, RegistryAccess.EMPTY));
        var bothExceeded = AssemblyEditChecks.save(second, editor, one, one);
        assertEquals("facility.blockspaceprogram.exceeded",
                ((TranslatableContents) bothExceeded.notice().getContents()).getKey());
        assertEquals("hull_blocks_exceeded", failure(AssemblyEditChecks.save(second, editor, two, one).notice()));
        assertNull(AssemblyEditChecks.save(second, editor, two, two));
        assertEquals("load_requires_blueprint", AssemblyEditChecks.load(null, RegistryAccess.EMPTY).message());
        assertEquals("save_invalid_layout",
                AssemblyEditChecks.save(ShipDesign.EMPTY, AssemblyDraft.Editor.EMPTY, one, one).message());
    }

    @Test
    public void allowsDraftDiagnosticsButKeepsTheirMarkersWhenSavingIsRejected() {
        var draft = AssemblyHullEditor.apply(new Grid(ShipDesign.EMPTY), Settings.EMPTY,
                Map.of(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState(),
                        BlockPos.ZERO.east(), dockingMarker, BlockPos.ZERO.east(2), dockingMarker), 16);
        assertNotNull(draft.error());
        assertNull(AssemblyEditChecks.hull(draft, RegistryAccess.EMPTY));
        var editor = new AssemblyDraft.Editor(draft.settings(), draft.diagnostics());
        Supplier<FacilityLimit> unused = () -> { throw new AssertionError("Invalid drafts skip facility checks"); };
        assertEquals(draft.diagnostics(), AssemblyEditChecks.save(draft.design(), editor, unused, unused).diagnostics());
        var rejected = AssemblyHullEditor.Result.rejected(draft.settings(), draft.diagnostics());
        assertEquals(draft.diagnostics(), AssemblyEditChecks.hull(rejected, RegistryAccess.EMPTY).diagnostics());
    }

    @Test
    public void checksTheNodeLimitAfterPartitioningTheCombinedHull() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int y = 0; y < 32; y++) {
            blocks.put(BlockPos.ZERO.above(y), separator);
        }
        var stack = build(ShipDesign.EMPTY, Settings.EMPTY, blocks);
        assertEquals(32, stack.design().hullNodeCount());
        var request = new BlueprintInsertion.Request(BlockPos.ZERO.above(31), Direction.UP, Direction.DOWN, 0, 1);
        blocks.remove(BlockPos.ZERO.above(31));
        var smaller = build(ShipDesign.EMPTY, Settings.EMPTY, blocks);
        var exact = insert(stack.design(), stack.settings(), smaller.design(), request, 100);
        assertNull(exact.error());
        assertEquals(ShipDesign.MAX_ASSEMBLY_NODES, exact.design().nodes().size());
        var rejected = insert(stack.design(), stack.settings(), stack.design(), request, 100);
        assertEquals("hull_node_limit", failure(rejected.error()));
        assertNull(rejected.design());
        assertEquals(32, stack.design().nodes().size());
    }

    private static AssemblyHullEditor.Result insert(ShipDesign current, Settings settings, ShipDesign incoming,
            BlueprintInsertion.Request request, int limit) {
        return BlueprintInsertion.insert(new Grid(current), settings, new BlueprintInsertion.Source(incoming), request,
                limit, RegistryAccess.EMPTY);
    }

    private static String failure(Component component) {
        assertNotNull(component);
        return ((TranslatableContents) component.getContents()).getKey().substring("assembly.blockspaceprogram.".length());
    }

    private static ShipDesign placeOnHull(ShipDesign design, Part part, BlockPos cell, Direction normal, int marker,
            int symmetry) {
        int target = new Grid(design).owner(cell);
        var request = new ShipPlacement.Request(target, -1, marker, normal, normal.getOpposite(),
                Vec3.atCenterOf(cell).relative(normal, 0.5), 0, symmetry);
        var placed = ShipPlacement.place(design, part, request);
        assertNull(AssemblyEditChecks.placement(placed, RegistryAccess.EMPTY));
        assertTrue(placed.design().isValidLayout());
        return placed.design();
    }

    private static ShipDesign withEngine(ShipDesign design, int node, BlockPos block, Direction face, int stages, int ignition) {
        var result = ShipPlacement.place(design, enginePart(), new ShipPlacement.Request(node, -1, -1, face, face.getOpposite(),
                Vec3.atCenterOf(block).relative(face, 0.5), 0, 1));
        assertNull(result.error());
        return new ShipDesign(result.design().nodes(), result.design().links(), stages)
                .moveEngine(result.design().nodes().size() - 1, ignition);
    }

    private static Part enginePart() {
        return enginePart(new BlockPos(1, 1, 1));
    }

    private static Part enginePart(BlockPos size) {
        var box = PartFixtures.box(size);
        var outlet = new PartEngine.Outlet(new Vec3(0.5, 0, 0.5), Direction.DOWN);
        var engine = new PartEngine(outlet, new EnginePerformance(40000, 300, 280), 0);
        return new Part(box.size(), box.properties(), box.centerOfMass(), box.inertia(), Set.of(PartType.ENGINE),
                List.of(), List.of(engine), Optional.empty(), Optional.empty(), List.of(), List.of(), List.of());
    }

    private static Map<BlockPos, BlockState> deck(int size) {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        blocks.put(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState());
        for (var cell : BlockPos.betweenClosed(0, 0, 0, size - 1, 0, size - 1)) {
            blocks.putIfAbsent(cell.immutable(), Blocks.STONE.defaultBlockState());
        }
        return blocks;
    }

    private static ShipPlacement.Result placeTank(ShipDesign design, BlockPos support, int symmetry) {
        var tank = ProceduralTank.create(4, 4, 4, DyeColor.WHITE).bake(ShellMaterial.get(ShellMaterial.Kind.TANK));
        return ShipPlacement.place(design, tank, new ShipPlacement.Request(0, -1, -1, Direction.UP, Direction.DOWN,
                Vec3.atBottomCenterOf(support.above()), 0, symmetry));
    }

    @Test
    public void aLargeHullEditSendsOnlyTheChangedCellAndRetainsSixtyFourEdits() {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    blocks.put(new BlockPos(x, y, z), Blocks.STONE.defaultBlockState());
                }
            }
        }
        blocks.put(BlockPos.ZERO, Blocks.IRON_BLOCK.defaultBlockState());
        var base = build(ShipDesign.EMPTY, Settings.EMPTY, blocks);
        var editor = new AssemblyDraft.Editor(base.settings(), List.of());
        var current = base.design();
        var history = new AssemblyHistory();
        var addition = new BlockPos(16, 8, 8);
        assertNotNull(new Grid(current).plan(request(Operation.PLACE, addition.west(), Direction.EAST, 1),
                new ItemStack(Items.STONE), 8192).error());

        long bytes = 0;
        for (int i = 0; i < 64; i++) {
            boolean place = i % 2 == 0;
            var next = build(current, base.settings(), Map.of(addition, (place ? Blocks.STONE : Blocks.AIR).defaultBlockState()));
            var patch = history.record(current, next.design(), editor, editor, "place");
            assertEquals(1, patch.cells().size());
            if (i == 0) {
                assertEquals(next.design(), roundTrip(patch, current));
            }
            bytes += wireBytes(patch);
            current = next.design();
        }
        for (int i = 0; i < 64; i++) {
            var undo = history.undo();
            assertNotNull(undo);
            bytes += wireBytes(undo.patch());
            current = undo.patch().apply(current);
        }
        assertNull(history.undo());
        assertEquals(base.design(), current);
        assertTrue(bytes < 64 * 1024);
    }

    private static int wireBytes(AssemblyDesignPatch patch) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            AssemblyDesignPatch.CODEC.encode(buffer, patch);
            return buffer.readableBytes();
        } finally {
            buffer.release();
        }
    }

    private static ShipDesign roundTrip(AssemblyDesignPatch patch, ShipDesign before) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            AssemblyDesignPatch.CODEC.encode(buffer, patch);
            var decoded = AssemblyDesignPatch.CODEC.decode(buffer);
            assertFalse(buffer.isReadable());
            return decoded.apply(before);
        } finally {
            buffer.release();
        }
    }

    private static AssemblyHullEditor.Result build(ShipDesign design, Settings settings, Map<BlockPos, BlockState> edits) {
        var result = AssemblyHullEditor.apply(new Grid(design), settings, edits, 9000);
        assertNull(result.error());
        assertNotNull(result.design());
        return result;
    }

    private static Request request(Operation operation, BlockPos pos, Direction face, int symmetry) {
        return new Request(operation, pos, face, Direction.EAST, Scope.SINGLE, DyeColor.WHITE, symmetry);
    }
}
