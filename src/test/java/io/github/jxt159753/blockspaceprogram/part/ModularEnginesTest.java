package io.github.jxt159753.blockspaceprogram.part;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ModularEnginesTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void countsOnlyConnectedSegmentsOnTheExhaustPlane() {
        var nozzle = Blocks.OBSERVER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN);
        var chamber = Blocks.DISPENSER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN);
        var profile = new ModularEngines.Chamber(6_000, 0, List.of(
                new ModularEngines.Tier(1, 260, 235), new ModularEngines.Tier(4, 330, 200),
                new ModularEngines.Tier(9, 400, 160)));
        double[] areas = {0.608, 2.776, 6.514};
        int[] vacuumTiers = {260, 330, 400};
        for (int width = 1; width <= areas.length; width++) {
            var blocks = new ArrayList<BakedPart.StructureBlock>();
            blocks.add(new BakedPart.StructureBlock(new BlockPos(0, 1, 0), chamber));
            for (var pos : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(width - 1, 0, width - 1))) {
                blocks.add(new BakedPart.StructureBlock(pos, nozzle));
            }
            blocks.add(new BakedPart.StructureBlock(new BlockPos(width + 1, 0, 0), nozzle));
            blocks.add(new BakedPart.StructureBlock(new BlockPos(0, -1, 0), nozzle));
            blocks.add(new BakedPart.StructureBlock(new BlockPos(-1, 0, 0),
                    nozzle.setValue(BlockStateProperties.FACING, Direction.UP)));
            var engines = ModularEngines.bake(blocks,
                    state -> state.is(Blocks.OBSERVER) ? state.getValue(BlockStateProperties.FACING) : null,
                    state -> state.is(Blocks.DISPENSER) ? profile : null);

            assertEquals(1, engines.size());
            var engine = engines.getFirst();
            assertEquals(areas[width - 1], engine.exitArea(), 0.001);
            assertEquals(new Vec3(width / 2.0, 0, width / 2.0), engine.outlet().point());
            assertEquals(6_000, engine.performance().thrust(), 0);
            assertEquals(vacuumTiers[width - 1], engine.performance().vacuumSpecificImpulse(), 0);
        }
    }

    @Test
    public void keepsSegmentAreaForOtherShapes() {
        // Four connected cells can span an L, and a complete 3x3 can have a protrusion.
        assertArea(4, "###", "#..");
        assertArea(10, "###.", "####", "###.");
        assertArea(16, "####", "####", "####", "####");
    }

    private static void assertArea(int expected, String... rows) {
        var nozzle = Blocks.OBSERVER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
        var chamber = Blocks.DISPENSER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
        var profile = new ModularEngines.Chamber(6_000, 0, List.of(new ModularEngines.Tier(1, 260, 235)));
        var blocks = new ArrayList<BakedPart.StructureBlock>();
        blocks.add(new BakedPart.StructureBlock(new BlockPos(-1, 0, 0), chamber));
        for (int y = 0; y < rows.length; y++) {
            for (int z = 0; z < rows[y].length(); z++) {
                if (rows[y].charAt(z) == '#') {
                    blocks.add(new BakedPart.StructureBlock(new BlockPos(0, y, z), nozzle));
                }
            }
        }
        var engines = ModularEngines.bake(blocks, state -> state.is(Blocks.OBSERVER) ? Direction.EAST : null,
                state -> state.is(Blocks.DISPENSER) ? profile : null);
        assertEquals(1, engines.size());
        assertEquals(expected, engines.getFirst().exitArea(), 0);
    }
}
