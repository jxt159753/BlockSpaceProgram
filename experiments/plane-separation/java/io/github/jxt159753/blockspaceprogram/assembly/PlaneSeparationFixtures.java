package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.part.PlaneSeparationBlocks;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

final class PlaneSeparationFixtures {
    private PlaneSeparationFixtures() {}

    static Map<BlockPos, BlockState> plane(BlockState marker, boolean moat, boolean allMarked) {
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        var hull = Blocks.SMOOTH_STONE.defaultBlockState();
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                structure.put(new BlockPos(x, 0, z), allMarked ? marker : hull);
                structure.put(new BlockPos(x, 1, z), hull);
            }
        }
        structure.put(BlockPos.ZERO, marker);
        if (moat) {
            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 4; z++) {
                    if (Math.abs(x) == 4 || Math.abs(z) == 4) {
                        structure.put(new BlockPos(x, 0, z), hull);
                        structure.put(new BlockPos(x, 1, z), hull);
                    }
                }
            }
            // Both halves still reach the outer ring above and below the air gap.
            for (int x = 2; x <= 4; x++) {
                structure.put(new BlockPos(x, -1, 0), hull);
                structure.put(new BlockPos(x, 2, 0), hull);
            }
        }
        return structure;
    }

    static Map<BlockPos, BlockState> engineBay(int size, BlockState tank, BlockState shroud, BlockState marker,
            BlockState nozzle, BlockState chamber, DyeColor color) {
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        int first = -size / 2;
        int last = first + size - 1;
        tank = paint(tank, color);
        shroud = paint(shroud, color).setValue(BlockStateProperties.FACING, Direction.UP);
        for (int x = first; x <= last; x++) {
            for (int z = first; z <= last; z++) {
                int exterior = footprintSides(x, z, first, last);
                structure.put(new BlockPos(x, 2, z), tank);
                structure.put(new BlockPos(x, 6, z), tank);
                if (exterior != 0) {
                    for (int y = 3; y <= 5; y++) {
                        structure.put(new BlockPos(x, y, z), shroud.setValue(PlaneSeparationBlocks.EXPOSED_SIDES, exterior));
                    }
                }
            }
        }
        if (size >= 3) {
            for (int x : new int[]{first, last}) {
                for (int z : new int[]{first, last}) {
                    structure.put(new BlockPos(x, 0, z), nozzle);
                    structure.put(new BlockPos(x, 1, z), chamber);
                }
            }
            structure.put(new BlockPos(0, 3, 0), marker);
            structure.put(new BlockPos(0, 4, 0), nozzle);
            structure.put(new BlockPos(0, 5, 0), chamber);
        }
        return structure;
    }

    static Map<BlockPos, BlockState> boosters(BlockState tank, BlockState sideMarker, BlockState horizontalMarker) {
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        for (int y = 0; y < 4; y++) {
            for (int x = -2; x <= 2; x++) {
                for (int z = -1; z <= 1; z++) {
                    structure.put(new BlockPos(x, y, z), tank);
                }
            }
        }
        structure.put(new BlockPos(0, 0, 0), sideMarker);
        if (horizontalMarker != null) {
            structure.put(new BlockPos(-1, 1, 0), horizontalMarker);
        }
        return structure;
    }

    static Map<BlockPos, BlockState> benchmark(BlockState marker) {
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        var hull = Blocks.SMOOTH_STONE.defaultBlockState();
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    structure.put(new BlockPos(x, y, z), x == 8 && z == 8 && y % 3 == 2 && y < 30 ? marker : hull);
                }
            }
        }
        return structure;
    }

    private static BlockState paint(BlockState state, DyeColor color) {
        return state.setValue(PlaneSeparationBlocks.SHAPE, PlaneSeparationBlocks.Shape.ROUNDED)
                .setValue(PlaneSeparationBlocks.COLOR, color);
    }

    private static int footprintSides(int x, int z, int first, int last) {
        int mask = 0;
        if (x == first) {
            mask |= PlaneSeparationBlocks.sideBit(Direction.WEST);
        }
        if (x == last) {
            mask |= PlaneSeparationBlocks.sideBit(Direction.EAST);
        }
        if (z == first) {
            mask |= PlaneSeparationBlocks.sideBit(Direction.NORTH);
        }
        if (z == last) {
            mask |= PlaneSeparationBlocks.sideBit(Direction.SOUTH);
        }
        return mask;
    }
}
