package io.github.jxt159753.blockspaceprogram.part;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class SlideRailBlock extends RotatedPillarBlock {
    public SlideRailBlock(Properties properties) {
        super(properties);
    }

    public static boolean aligned(BlockState state, Direction.Axis axis) {
        return state.getBlock() instanceof SlideRailBlock && state.getValue(AXIS) == axis;
    }
}
