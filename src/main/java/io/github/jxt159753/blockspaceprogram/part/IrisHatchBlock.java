package io.github.jxt159753.blockspaceprogram.part;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.EAST;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.NORTH;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.SOUTH;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.WEST;

import com.mojang.serialization.MapCodec;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class IrisHatchBlock extends BaseEntityBlock {
    private static final MapCodec<IrisHatchBlock> CODEC = simpleCodec(IrisHatchBlock::new);
    // Local in-plane edges let a mesh detect an extension beyond its two-cell halo.
    private static final List<BooleanProperty> EDGES = List.of(NORTH, EAST, SOUTH, WEST);

    public IrisHatchBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.Y)
                .setValue(OPEN, false).setValue(POWERED, false)
                .setValue(NORTH, false).setValue(EAST, false).setValue(SOUTH, false).setValue(WEST, false));
    }

    @Override
    protected MapCodec<IrisHatchBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, OPEN, POWERED, NORTH, EAST, SOUTH, WEST);
    }

    public static Direction right(Direction.Axis axis) {
        return axis == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
    }

    public static Direction up(Direction.Axis axis) {
        return axis == Direction.Axis.Y ? Direction.SOUTH : Direction.UP;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var state = defaultBlockState().setValue(AXIS, context.getClickedFace().getAxis());
        return Block.updateFromNeighbourShapes(state, context.getLevel(), context.getClickedPos());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        var normal = Direction.fromAxisAndDirection(state.getValue(AXIS), Direction.AxisDirection.POSITIVE);
        var rotated = state.setValue(AXIS, rotation.rotate(normal).getAxis());
        for (int i = 0; i < EDGES.size(); ++i) {
            var direction = rotation.rotate(side(state.getValue(AXIS), i));
            rotated = rotated.setValue(edge(rotated.getValue(AXIS), direction), state.getValue(EDGES.get(i)));
        }
        return rotated;
    }

    private static Direction side(Direction.Axis axis, int i) {
        return switch (i) {
            case 0 -> up(axis).getOpposite();
            case 1 -> right(axis);
            case 2 -> up(axis);
            default -> right(axis).getOpposite();
        };
    }

    private static BooleanProperty edge(Direction.Axis axis, Direction direction) {
        return direction == right(axis) ? EAST : direction == up(axis) ? SOUTH
                : direction == right(axis).getOpposite() ? WEST : NORTH;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor,
            LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        var axis = state.getValue(AXIS);
        return direction.getAxis() == axis ? state : state.setValue(edge(axis, direction),
                neighbor.is(this) && neighbor.getValue(AXIS) == axis);
    }

    public static NozzleSquare layout(BlockGetter level, BlockPos pos, BlockState state) {
        var axis = state.getValue(AXIS);
        var cursor = new BlockPos.MutableBlockPos();
        return IrisHatchLayout.group((x, y, side) -> {
            int u = x + side.dx, v = y + side.dz;
            if (NozzleSquare.inRange(u, v)) {
                var cell = level.getBlockState(cursor.set(pos).move(right(axis), u).move(up(axis), v));
                return cell.is(state.getBlock()) && cell.getValue(AXIS) == axis;
            }
            var rim = level.getBlockState(cursor.set(pos).move(right(axis), x).move(up(axis), y));
            return rim.is(state.getBlock()) && rim.getValue(EDGES.get(side.ordinal()));
        });
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        if (!level.isClientSide && (!old.is(this) || old.getValue(AXIS) != state.getValue(AXIS))) {
            level.scheduleTick(pos, this, 1);
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos source, boolean moving) {
        if (!level.isClientSide && (block == this || level.hasNeighborSignal(pos) != state.getValue(POWERED))) {
            level.scheduleTick(pos, this, 1);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        updateDoor(level, pos, state, false);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (level instanceof ServerLevel server) {
            updateDoor(server, pos, state, true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static void updateDoor(ServerLevel level, BlockPos pos, BlockState state, boolean manual) {
        var group = layout(level, pos, state);
        var axis = state.getValue(AXIS);
        var origin = pos.relative(right(axis), -group.column()).relative(up(axis), -group.row());
        var cells = new BlockPos[group.size() * group.size()];
        int before = 0, after = 0;
        for (int i = 0; i < cells.length; i++) {
            var cell = origin.relative(right(axis), i % group.size()).relative(up(axis), i / group.size());
            cells[i] = cell;
            if (level.getBlockState(cell).getValue(POWERED)) before |= 1 << i;
            if (level.hasNeighborSignal(cell)) after |= 1 << i;
        }
        boolean open = IrisHatchLayout.open(level.getBlockState(origin).getValue(OPEN), manual, before, after);
        boolean changed = false;
        for (int i = 0; i < cells.length; i++) {
            var current = level.getBlockState(cells[i]);
            changed |= current.getValue(OPEN) != open;
            var next = current.setValue(OPEN, open).setValue(POWERED, (after & 1 << i) != 0);
            if (current != next) level.setBlock(cells[i], next, Block.UPDATE_CLIENTS);
        }
        if (changed) {
            var sound = open ? BlockSpaceProgram.IRIS_OPEN : BlockSpaceProgram.IRIS_CLOSE;
            level.playSound(null, cells[cells.length / 2], sound.get(), SoundSource.BLOCKS, 0.8F, 1);
        }
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(OPEN) ? Shapes.empty() : Shapes.block();
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(OPEN) ? Shapes.empty() : Shapes.block();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(OPEN);
    }

    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(OPEN) ? 0 : level.getMaxLightLevel();
    }

    @Override
    public Tile newBlockEntity(BlockPos pos, BlockState state) {
        return new Tile(pos, state);
    }

    public static final class Tile extends BlockEntity {
        public Tile(BlockPos pos, BlockState state) {
            super(BlockSpaceProgram.IRIS_HATCH_ENTITY.get(), pos, state);
        }
    }
}
