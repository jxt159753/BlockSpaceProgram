package io.github.jxt159753.blockspaceprogram.assembly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import io.github.jxt159753.blockspaceprogram.part.FairingBaseBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

public class HullFairingsTest {
    private static BlockState base;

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
        } finally {
            registry.freeze();
        }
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

        var switched = rocket(Map.of(group.id(), Axis.Z), base);
        var next = HullFairings.groups(switched).getFirst();
        assertDirections(switched, next, Axis.X);
        var retained = HullFairings.retainStages(staged, switched, group, next);
        assertEquals(staged.stageCount(), retained.stageCount());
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
                pos -> pos, (marker, node, cells, blocked) -> {});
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
