package io.github.jxt159753.blockspaceprogram.part;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class CombustionChamberBlock extends Block {
    public CombustionChamberBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.FACING, Direction.DOWN));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        if (!context.replacingClickedOnBlock()) {
            Direction clickedFace = context.getClickedFace();
            var clickedPos = context.getClickedPos().relative(clickedFace.getOpposite());
            BlockState clicked = context.getLevel().getBlockState(clickedPos);
            if (clicked.is(this)) {
                Direction facing = clicked.getValue(BlockStateProperties.FACING);
                if (facing.getAxis() != clickedFace.getAxis()) {
                    return defaultBlockState().setValue(BlockStateProperties.FACING, facing);
                }
            }
        }
        return defaultBlockState();
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(BlockStateProperties.FACING, rotation.rotate(state.getValue(BlockStateProperties.FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(BlockStateProperties.FACING, mirror.mirror(state.getValue(BlockStateProperties.FACING)));
    }
}
