package io.github.jxt159753.blockspaceprogram.part;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class SeparatorTankBlock extends FuelTankBlock {
    public SeparatorTankBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlockStateProperties.FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return super.getStateForPlacement(context).setValue(BlockStateProperties.FACING, PartConnectorBlock.placementNormal(context));
    }

    @Override
    protected boolean supportsLayer(BlockState state) {
        return state.getValue(BlockStateProperties.FACING).getAxis().isVertical();
    }

    @Override
    protected boolean connectsOnFace(BlockState state, BlockState neighbor, Direction face) {
        return state.getValue(BlockStateProperties.FACING) != face;
    }
}
