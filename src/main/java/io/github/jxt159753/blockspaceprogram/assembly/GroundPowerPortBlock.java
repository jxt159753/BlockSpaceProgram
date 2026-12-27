package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class GroundPowerPortBlock extends BaseEntityBlock {
    static final BooleanProperty CHARGING = BooleanProperty.create("charging");
    private static final MapCodec<GroundPowerPortBlock> CODEC = simpleCodec(GroundPowerPortBlock::new);
    private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 0, 0, 16, 5, 16), Block.box(2, 5, 2, 14, 12, 14));

    public GroundPowerPortBlock(Properties properties) {
        super(properties.lightLevel(state -> state.getValue(CHARGING) ? 5 : 0));
        registerDefaultState(stateDefinition.any().setValue(CHARGING, false));
    }

    @Override protected MapCodec<GroundPowerPortBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CHARGING);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public GroundPowerPortBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new GroundPowerPortBlockEntity(pos, state);
    }
}
