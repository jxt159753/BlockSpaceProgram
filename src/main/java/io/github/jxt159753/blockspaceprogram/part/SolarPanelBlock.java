package io.github.jxt159753.blockspaceprogram.part;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class SolarPanelBlock extends Block {
    private static final VoxelShape NORMAL_X = box(5, 0, 0, 11, 16, 16);
    private static final VoxelShape NORMAL_Y = box(0, 5, 0, 16, 11, 16);
    private static final VoxelShape NORMAL_Z = box(0, 0, 5, 16, 16, 11);

    public SolarPanelBlock(Properties properties) {
        super(properties);
        registerDefaultState(orient(stateDefinition.any(), Direction.NORTH, Direction.Axis.Y));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.FACING, BlockStateProperties.AXIS);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var facing = context.getClickedFace();
        var axis = facing.getAxis().isHorizontal() ? Direction.Axis.Y : context.getHorizontalDirection().getAxis();
        return orient(defaultBlockState(), facing, axis);
    }

    public static BlockState withFacing(BlockState state, Direction facing) {
        return orient(state, facing, state.getValue(BlockStateProperties.AXIS));
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        var normal = rotation.rotate(PartSolarPanel.positive(state.getValue(BlockStateProperties.AXIS)));
        return orient(state, rotation.rotate(state.getValue(BlockStateProperties.FACING)), normal.getAxis());
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return withFacing(state, mirror.mirror(state.getValue(BlockStateProperties.FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(BlockStateProperties.AXIS)) {
            case X -> NORMAL_X;
            case Y -> NORMAL_Y;
            case Z -> NORMAL_Z;
        };
    }

    static Direction.Axis perpendicular(Direction facing, Direction.Axis axis) {
        return axis != facing.getAxis() ? axis : switch (axis) {
            case X -> Direction.Axis.Y;
            case Y -> Direction.Axis.Z;
            case Z -> Direction.Axis.X;
        };
    }

    private static BlockState orient(BlockState state, Direction facing, Direction.Axis axis) {
        return state.setValue(BlockStateProperties.FACING, facing)
                .setValue(BlockStateProperties.AXIS, perpendicular(facing, axis));
    }
}
