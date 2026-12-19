package io.github.jxt159753.blockspaceprogram.part;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** A captured block state and its position in a hull or a preview. */
public record HullBlock(BlockPos pos, BlockState state) {
    public HullBlock {
        pos = pos.immutable();
    }

    public static boolean canCapture(BlockGetter level, BlockPos pos, BlockState state) {
        // The hatch tile only renders the blades. Its entire persistent state is in the block state.
        return (!state.hasBlockEntity() || state.getBlock() instanceof IrisHatchBlock)
                && state.getFluidState().isEmpty() && state.getDestroySpeed(level, pos) >= 0
                && state.getBlock().asItem() instanceof BlockItem item && item.getBlock() == state.getBlock();
    }
}
