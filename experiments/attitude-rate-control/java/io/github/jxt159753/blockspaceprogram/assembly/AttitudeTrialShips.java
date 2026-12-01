package io.github.jxt159753.blockspaceprogram.assembly;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

enum AttitudeTrialShips {
    SMALL(1, 4),
    MEDIUM(2, 10),
    LARGE(3, 12),
    RCS(2, 10);

    private final int width;
    private final int height;

    AttitudeTrialShips(int width, int height) {
        this.width = width;
        this.height = height;
    }

    ShipDesign design(boolean poweredAscent) {
        var blocks = new HashMap<BlockPos, BlockState>();
        engine(blocks, 0, 0);
        int min = width == 3 ? -1 : 0;
        for (int x = min; x < min + width; x++) {
            for (int z = min; z < min + width; z++) {
                for (int y = 2; y < 2 + height; y++) {
                    blocks.put(new BlockPos(x, y, z), BlockSpaceProgram.FUEL_TANK.get().defaultBlockState());
                }
            }
        }
        int pod = height + 2;
        if (this == SMALL) {
            blocks.put(new BlockPos(0, pod++, 0), Blocks.OAK_PLANKS.defaultBlockState());
            blocks.put(new BlockPos(0, pod++, 0), BlockSpaceProgram.PARACHUTE.get().defaultBlockState());
        }
        if (this == LARGE && poweredAscent) {
            // The single 40 kN engine cannot lift this ship in the overworld.
            engine(blocks, -1, -1);
            engine(blocks, -1, 1);
            engine(blocks, 1, -1);
            engine(blocks, 1, 1);
        }
        blocks.put(new BlockPos(0, pod, 0), BlockSpaceProgram.COMMAND_SEAT.get().defaultBlockState());
        if (this == RCS) {
            for (int y : new int[]{2, height + 1}) {
                for (int z = 0; z < width; z++) {
                    var quad = BlockSpaceProgram.RCS_QUAD.get().defaultBlockState();
                    blocks.put(new BlockPos(-1, y, z), quad.setValue(BlockStateProperties.FACING, Direction.WEST));
                    blocks.put(new BlockPos(width, y, z), quad.setValue(BlockStateProperties.FACING, Direction.EAST));
                }
            }
        }
        var hull = HullRegion.capture(blocks, BlockPos.ZERO);
        var design = new ShipDesign(List.of(ShipDesign.Node.hull(hull, BlockPos.ZERO)), List.of(), 1);
        return HullAssembly.defaultStages(design);
    }

    private static void engine(Map<BlockPos, BlockState> blocks, int x, int z) {
        blocks.put(new BlockPos(x, 0, z), BlockSpaceProgram.NOZZLE_SEGMENT.get().defaultBlockState());
        blocks.put(new BlockPos(x, 1, z), BlockSpaceProgram.COMBUSTION_CHAMBER.get().defaultBlockState());
    }
}
