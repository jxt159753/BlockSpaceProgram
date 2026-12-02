package io.github.jxt159753.blockspaceprogram.part;

import java.util.Collection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import org.jetbrains.annotations.Nullable;

public final class InterstageShroudBlock extends FuelTankBlock {
    public InterstageShroudBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
    }

    @Override
    protected EnumProperty<Shape> shapeProperty() {
        return SHAPE;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlockStateProperties.FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return super.getStateForPlacement(context).setValue(BlockStateProperties.FACING, context.getClickedFace());
    }

    @Nullable
    public static Direction supportFace(BlockState state) {
        return state.getBlock() instanceof InterstageShroudBlock
                ? state.getValue(BlockStateProperties.FACING).getOpposite() : null;
    }

    @Override
    public Component selectionStatus(Collection<BlockState> blocks) {
        double mass = blocks.stream().mapToDouble(state -> BlockPartProperties.get(state).mass()).sum();
        return Component.translatable("tank.blockspaceprogram.shroud_mass", blocks.size(), mass);
    }

    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return 0;
    }
}
