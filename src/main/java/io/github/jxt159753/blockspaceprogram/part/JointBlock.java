package io.github.jxt159753.blockspaceprogram.part;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.jetbrains.annotations.Nullable;

public class JointBlock extends Block {
    public JointBlock(Properties properties) {
        super(properties);
        registerDefaultState(withFacing(stateDefinition.any(), Direction.UP));
    }

    @Nullable
    public static Direction output(@Nullable BlockState state) {
        if (state == null || !(state.getBlock() instanceof JointBlock)) {
            return null;
        }
        var facing = state.getValue(FACING);
        return state.getBlock() instanceof Carriage ? facing.getOpposite() : facing;
    }

    public static boolean engaged(BlockState marker, BlockState contact) {
        return !(marker.getBlock() instanceof Carriage carriage)
                || SlideRailBlock.aligned(contact, carriage.axis(marker).getAxis());
    }

    public Direction axis(BlockState state) {
        return state.getValue(FACING);
    }

    public static BlockState withFacing(BlockState state, Direction facing) {
        var directed = state.setValue(FACING, facing);
        if (!state.hasProperty(AXIS) || state.getValue(AXIS) != facing.getAxis()) {
            return directed;
        }
        return directed.setValue(AXIS, facing.getAxis() == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return withFacing(defaultBlockState(), PartConnectorBlock.placementNormal(context));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return withFacing(state, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return withFacing(state, mirror.mirror(state.getValue(FACING)));
    }

    public static final class Strut extends JointBlock {
        public Strut(Properties properties) {
            super(properties);
        }
    }

    public static final class Carriage extends Axial {
        public Carriage(Properties properties) {
            super(properties);
        }
    }

    public static final class Hinge extends Axial {
        public Hinge(Properties properties) {
            super(properties);
        }
    }

    public abstract static class Axial extends JointBlock {
        protected Axial(Properties properties) {
            super(properties);
        }

        @Override
        public Direction axis(BlockState state) {
            var facing = state.getValue(FACING);
            return positive(withFacing(state, facing).getValue(AXIS));
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            var axis = context.getHorizontalDirection().getAxis();
            return withFacing(defaultBlockState().setValue(AXIS, axis), PartConnectorBlock.placementNormal(context));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(AXIS);
        }

        @Override
        protected BlockState rotate(BlockState state, Rotation rotation) {
            var axis = rotation.rotate(positive(state.getValue(AXIS))).getAxis();
            return withFacing(state.setValue(AXIS, axis), rotation.rotate(state.getValue(FACING)));
        }

        public static BlockState turnAxis(BlockState state) {
            var facing = state.getValue(FACING).getAxis();
            var old = state.getValue(AXIS);
            for (var axis : Direction.Axis.values()) {
                if (axis != facing && axis != old) {
                    return state.setValue(AXIS, axis);
                }
            }
            return state;
        }

        private static Direction positive(Direction.Axis axis) {
            return Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
        }
    }
}
