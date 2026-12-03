package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor.Grid;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor.Operation;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor.Request;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyHullEditor.Settings;
import io.github.jxt159753.blockspaceprogram.part.ConnectedHullBlock.Scope;
import io.github.jxt159753.blockspaceprogram.part.EnginePerformance;
import io.github.jxt159753.blockspaceprogram.part.Part;
import io.github.jxt159753.blockspaceprogram.part.PartEngine;
import io.github.jxt159753.blockspaceprogram.part.PartFixtures;
import io.github.jxt159753.blockspaceprogram.part.PartType;
import io.github.jxt159753.blockspaceprogram.part.SeparatorTankBlock;
import io.netty.buffer.Unpooled;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

public class AssemblyHullEditorTest {
    private static MappedRegistry<Block> registry;
    private static Map<TagKey<Block>, List<Holder<Block>>> originalTags;
    private static BlockState separator;

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
        registry = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        registry.unfreeze();
        try {
            separator = Registry.register(registry, "bsp_test:editor_separator",
                    new SeparatorTankBlock(BlockBehaviour.Properties.of())).defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.UP);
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
                new AssemblyDraft.Editor(replacedAgain.settings(), null, List.of()));
        var saved = AssemblyDraft.SERIALIZER.write(draft, RegistryAccess.EMPTY);
        assertEquals(draft, AssemblyDraft.SERIALIZER.read(holder, saved, RegistryAccess.EMPTY));
        assertEquals(ShipDesign.EMPTY, build(replacedAgain.design(), replacedAgain.settings(),
                Map.of(BlockPos.ZERO, Blocks.AIR.defaultBlockState())).design());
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
        var box = PartFixtures.box(new BlockPos(1, 1, 1));
        var outlet = new PartEngine.Outlet(new Vec3(0.5, 0, 0.5), Direction.DOWN);
        var engine = new PartEngine(outlet, new EnginePerformance(40000, 300, 280), 0);
        var enginePart = new Part(box.size(), box.properties(), box.centerOfMass(), box.inertia(), Set.of(PartType.ENGINE),
                List.of(), List.of(engine), Optional.empty(), Optional.empty(), List.of(), List.of(), List.of());
        var attached = ShipPlacement.place(design, enginePart, request);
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
        var editor = new AssemblyDraft.Editor(edited.settings(), null, List.of());
        assertNotNull(history.record(edited.design(), removed.design(), editor, editor, "remove"));
        assertEquals(edited.design(), roundTrip(history.undo().patch(), removed.design()));
        assertEquals(removed.design(), roundTrip(history.redo().patch(), edited.design()));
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
        var editor = new AssemblyDraft.Editor(base.settings(), null, List.of());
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
