package io.github.jxt159753.blockspaceprogram.part;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class ModularEnginesTest {
    private static final ModularEngines.Chamber PROFILE = new ModularEngines.Chamber(40_000, 50, List.of(
            new ModularEngines.Tier(1, 260, 235), new ModularEngines.Tier(4, 330, 200),
            new ModularEngines.Tier(9, 400, 160)));

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        Bootstrap.bootStrap();
    }

    @Test
    public void centeredSquaresProduceOneEngineAndSumChamberPower() {
        var nozzle = Blocks.OBSERVER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN);
        var chamber = Blocks.DISPENSER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN);
        double[] areas = {0.608, 2.776, 6.514};
        int[] vacuumTiers = {260, 330, 400};
        int[] seaLevelTiers = {235, 200, 160};
        for (int[] sizes : new int[][]{{1, 1}, {2, 2}, {3, 1}, {3, 3}}) {
            int width = sizes[0];
            int chamberWidth = sizes[1];
            int inset = (width - chamberWidth) / 2;
            var blocks = square(width);
            for (int x = inset; x < inset + chamberWidth; x++) {
                for (int z = inset; z < inset + chamberWidth; z++) {
                    blocks.add(new HullBlock(new BlockPos(x, 1, z), chamber));
                }
            }
            blocks.add(new HullBlock(new BlockPos(width + 1, 0, 0), nozzle));
            blocks.add(new HullBlock(new BlockPos(0, -1, 0), nozzle));
            blocks.add(new HullBlock(new BlockPos(-1, 0, 0),
                    nozzle.setValue(BlockStateProperties.FACING, Direction.UP)));
            blocks.add(new HullBlock(new BlockPos(-1, 1, 0), chamber));
            var engines = bake(blocks);

            assertEquals(1, engines.size());
            var engine = engines.getFirst();
            assertEquals(areas[width - 1], engine.exitArea(), 0.001);
            assertEquals(new Vec3(width / 2.0, 0, width / 2.0), engine.outlet().point());
            assertEquals(40_000 * chamberWidth * chamberWidth, engine.performance().thrust(), 0);
            assertEquals(50 * chamberWidth * chamberWidth, engine.electricPower(), 0);
            assertEquals(vacuumTiers[width - 1], engine.performance().vacuumSpecificImpulse(), 0);
            assertEquals(seaLevelTiers[width - 1], engine.performance().seaLevelSpecificImpulse(), 0);
        }
    }

    @Test
    public void sharedOutletUsesTheSmallestChamberGimbalLimit() {
        var blocks = square(2);
        var chamber = Blocks.DISPENSER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN);
        for (int i = 0; i < 4; i++) {
            blocks.add(new HullBlock(new BlockPos(i % 2, 1, i / 2),
                    chamber.setValue(BlockStateProperties.TRIGGERED, i == 2)));
        }
        var engines = ModularEngines.bake(blocks,
                state -> state.is(Blocks.OBSERVER) ? Direction.DOWN : null,
                state -> state.is(Blocks.DISPENSER) ? new ModularEngines.Chamber(PROFILE.thrust(), 0,
                        PROFILE.tiers(), state.getValue(BlockStateProperties.TRIGGERED) ? 3 : 5) : null);
        assertEquals(1, engines.size());
        assertEquals(3, engines.getFirst().performance().gimbalDegrees(), 0);
        assertEquals(160_000 * Math.sin(Math.toRadians(3)), engines.getFirst().performance().lateralThrust(), 1e-8);
    }

    @Test
    public void rejectsPartialOffCenterAndMixedRoundLayouts() {
        assertInvalid("C.", "..");
        assertInvalid("...", "C..", "...");
        assertInvalid("C..", "...", "...");
        assertInvalid(".C.", ".C.", "...");
        assertInvalid("CC", "CD");
        assertInvalid("CCC", "CDC", "CCC");
    }

    @Test
    public void emptyAndOppositeFacingChambersAreDecoration() {
        for (int width = 1; width <= 3; width++) {
            var blocks = square(width);
            assertTrue(bake(blocks).isEmpty());
            blocks.add(new HullBlock(BlockPos.ZERO.above(),
                    Blocks.DISPENSER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP)));
            assertTrue(bake(blocks).isEmpty());
        }
    }

    @Test
    public void keepsSegmentAreaForOtherShapes() {
        // Four connected cells can span an L, and a complete 3x3 can have a protrusion.
        assertArea(4, "###", "#..");
        assertArea(2, "##");
        assertArea(10, "###.", "####", "###.");
        assertArea(16, "####", "####", "####", "####");
    }

    private static void assertArea(int expected, String... rows) {
        var nozzle = Blocks.OBSERVER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
        var chamber = Blocks.DISPENSER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
        var blocks = new ArrayList<HullBlock>();
        blocks.add(new HullBlock(new BlockPos(-1, 0, 0), chamber));
        for (int y = 0; y < rows.length; y++) {
            for (int z = 0; z < rows[y].length(); z++) {
                if (rows[y].charAt(z) == '#') {
                    blocks.add(new HullBlock(new BlockPos(0, y, z), nozzle));
                }
            }
        }
        var engines = bake(blocks);
        assertEquals(1, engines.size());
        assertEquals(expected, engines.getFirst().exitArea(), 0);
        assertEquals(40_000, engines.getFirst().performance().thrust(), 0);
        blocks.add(new HullBlock(new BlockPos(-1, 0, 1), chamber));
        assertThrows(ModularEngines.SharedNozzle.class, () -> bake(blocks));
    }

    private static void assertInvalid(String... rows) {
        var blocks = square(rows.length);
        for (int z = 0; z < rows.length; z++) {
            for (int x = 0; x < rows.length; x++) {
                BlockState state = switch (rows[z].charAt(x)) {
                    case 'C' -> Blocks.DISPENSER.defaultBlockState();
                    case 'D' -> Blocks.DROPPER.defaultBlockState();
                    default -> null;
                };
                if (state != null) {
                    blocks.add(new HullBlock(new BlockPos(x, 1, z),
                            state.setValue(BlockStateProperties.FACING, Direction.DOWN)));
                }
            }
        }
        assertThrows(ModularEngines.InvalidChamberSquare.class, () -> bake(blocks));
    }

    private static ArrayList<HullBlock> square(int width) {
        var blocks = new ArrayList<HullBlock>();
        var nozzle = Blocks.OBSERVER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN);
        for (var pos : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(width - 1, 0, width - 1))) {
            blocks.add(new HullBlock(pos.immutable(), nozzle));
        }
        return blocks;
    }

    private static List<PartEngine> bake(List<HullBlock> blocks) {
        return ModularEngines.bake(blocks,
                state -> state.is(Blocks.OBSERVER) ? state.getValue(BlockStateProperties.FACING) : null,
                state -> state.is(Blocks.DISPENSER) || state.is(Blocks.DROPPER) ? PROFILE : null);
    }
}
