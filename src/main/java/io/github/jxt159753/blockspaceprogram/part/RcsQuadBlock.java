package io.github.jxt159753.blockspaceprogram.part;

import net.minecraft.core.Direction;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

public final class RcsQuadBlock extends RcsThrusterBlock {
    static final int NOZZLE_COUNT = 4;

    public RcsQuadBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP));
    }
}
