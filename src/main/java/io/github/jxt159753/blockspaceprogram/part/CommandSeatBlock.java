package io.github.jxt159753.blockspaceprogram.part;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class CommandSeatBlock extends HorizontalDirectionalBlock {
    private static final MapCodec<CommandSeatBlock> CODEC = simpleCodec(CommandSeatBlock::new);
    private static final Map<Direction, VoxelShape> SHAPES = createShapes();

    public CommandSeatBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<CommandSeatBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    private static Map<Direction, VoxelShape> createShapes() {
        // Match the north-facing model in block coordinates.
        VoxelShape north = Shapes.or(
                box(0, 0, 0, 16, 3, 16),
                box(5, 3, 5, 11, 6, 11),
                box(3, 6, 3, 13, 9, 13),
                box(3, 9, 10, 13, 16, 13),
                box(2, 9, 5, 4, 11, 11),
                box(12, 9, 5, 14, 11, 11));
        VoxelShape east = rotateClockwise(north);
        VoxelShape south = rotateClockwise(east);
        return Map.of(Direction.NORTH, north, Direction.EAST, east,
                Direction.SOUTH, south, Direction.WEST, rotateClockwise(south));
    }

    private static VoxelShape rotateClockwise(VoxelShape shape) {
        VoxelShape rotated = Shapes.empty();
        for (AABB box : shape.toAabbs()) {
            VoxelShape turn = Shapes.box(1 - box.maxZ, box.minY, box.minX, 1 - box.minZ, box.maxY, box.maxX);
            rotated = Shapes.joinUnoptimized(rotated, turn, BooleanOp.OR);
        }
        return rotated.optimize();
    }
}
