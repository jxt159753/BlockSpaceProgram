package io.github.jxt159753.blockspaceprogram.part;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** Appearance never participates in port matching, separation or collision. */
public final class DockingInterfaceBlock extends ConnectedHullBlock implements EntityBlock {
    // One property keeps impossible combinations (e.g. an open docking marker) out of the palette.
    public enum Mode implements StringRepresentable {
        PORT, CLOSED, OPEN;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final EnumProperty<Mode> MODE = EnumProperty.create("mode", Mode.class);
    public static final EnumProperty<Shape> PROFILE = EnumProperty.create("shape", Shape.class,
            Shape.SQUARE, Shape.ROUNDED, Shape.SMOOTH);

    public DockingInterfaceBlock(Properties properties) {
        super(properties, "docking_interface.blockspaceprogram");
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP).setValue(MODE, Mode.PORT));
    }

    @Override
    protected EnumProperty<Shape> shapeProperty() {
        return PROFILE;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING, MODE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return super.getStateForPlacement(context).setValue(FACING, PartConnectorBlock.placementNormal(context));
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override
    protected boolean inheritsAppearance(Block block) {
        return block == this;
    }

    @Override
    protected boolean connectsTo(BlockState state, BlockState other, Direction side) {
        return other.is(this) && side.getAxis() != state.getValue(FACING).getAxis()
                && other.getValue(FACING) == state.getValue(FACING);
    }

    @Override
    public Selection collect(Function<BlockPos, BlockState> lookup, BlockPos start, BlockState state, Scope scope, int limit) {
        // For a port the layer is its mating plane, including on vertical walls.
        return super.collect(lookup, start, state, scope == Scope.LAYER ? Scope.GROUP : scope, limit);
    }

    @Override
    public Component selectionStatus(Collection<BlockState> blocks) {
        return Component.translatable("docking_interface.blockspaceprogram.selection", blocks.size());
    }

    public static boolean isPort(BlockState state) {
        return state.getBlock() instanceof DockingInterfaceBlock && state.getValue(MODE) == Mode.PORT;
    }

    public static boolean isHatch(BlockState state) {
        return state.getBlock() instanceof DockingInterfaceBlock && state.getValue(MODE) != Mode.PORT;
    }

    /** A group click inside a filled port changes only its center. A rim click can make a standalone door. */
    public static Map<BlockPos, BlockState> switchFunction(Map<BlockPos, BlockState> selection, BlockPos target) {
        var state = selection.get(target);
        boolean hatch = isHatch(state);
        var axis = state.getValue(FACING).getAxis();
        var cells = selection.keySet();
        int size = (int) Math.sqrt(cells.size());
        boolean inset = !hatch && size >= 3 && size <= DockingRingLayout.MAX_SIZE && size * size == cells.size()
                && inside(cells, target, axis) && isSquare(cells, axis, size);
        var changes = new HashMap<BlockPos, BlockState>();
        selection.forEach((pos, block) -> {
            if (isHatch(block) == hatch && (!inset || inside(cells, pos, axis))) {
                changes.put(pos, block.setValue(MODE, hatch ? Mode.PORT : Mode.CLOSED));
            }
        });
        return changes;
    }

    private static boolean inside(Set<BlockPos> cells, BlockPos pos, Direction.Axis axis) {
        for (var side : Direction.values()) {
            if (side.getAxis() != axis && !cells.contains(pos.relative(side))) return false;
        }
        return true;
    }

    private static boolean isSquare(Set<BlockPos> cells, Direction.Axis axis, int size) {
        for (var coordinate : Direction.Axis.values()) {
            if (coordinate == axis) continue;
            var bounds = cells.stream().mapToInt(pos -> pos.get(coordinate)).summaryStatistics();
            if (bounds.getMax() - bounds.getMin() + 1 != size) return false;
        }
        return true;
    }

    @Override
    public @Nullable IrisHatch newBlockEntity(BlockPos pos, BlockState state) {
        return isHatch(state) ? new IrisHatch(pos, state) : null;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        if (!level.isClientSide && isHatch(state) && (!isHatch(old) || old.getValue(FACING) != state.getValue(FACING))) {
            level.scheduleTick(pos, this, 1);
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos source, boolean moving) {
        if (!level.isClientSide && isHatch(state)) level.scheduleTick(pos, this, 1);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (isHatch(state)) IrisHatch.updateDoor(level, pos, state, false);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (isPort(state)) return super.useWithoutItem(state, level, pos, player, hit);
        if (!player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) IrisHatch.updateDoor(server, pos, state, true);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(MODE) == Mode.OPEN ? Shapes.empty() : Shapes.block();
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        if (isHatch(state)) return state.getValue(MODE) == Mode.OPEN ? Shapes.empty() : Shapes.block();
        return shape(state) == Shape.SQUARE ? Shapes.block() : Shapes.empty();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(MODE) == Mode.OPEN;
    }

    /** A signed offset in half-cell units in the two axes of the mating plane. */
    public record Piece(int size, int u, int v, boolean hollow) {}

    public static Map<BlockPos, Piece> profiles(Map<BlockPos, BlockState> blocks) {
        var markers = new HashMap<DockingRingLayout.Cell, DockingRingLayout.Face>();
        blocks.forEach((pos, state) -> {
            if (isPort(state)) {
                markers.put(new DockingRingLayout.Cell(pos.getX(), pos.getY(), pos.getZ()),
                        DockingRingLayout.Face.valueOf(state.getValue(FACING).name()));
            }
        });
        var pieces = new HashMap<BlockPos, Piece>();
        DockingRingLayout.visitSquares(markers, (cells, square) -> {
            var normal = square.normal();
            for (var cell : cells) {
                if (shape(blocks.get(new BlockPos(cell.x(), cell.y(), cell.z()))) != Shape.SMOOTH) return;
            }
            for (var cell : cells) {
                int u = 2 * (normal.u(cell) - square.u()) + 1 - square.size();
                int v = 2 * (normal.v(cell) - square.v()) + 1 - square.size();
                pieces.put(new BlockPos(cell.x(), cell.y(), cell.z()),
                        new Piece(square.size(), u, v, cells.size() != square.size() * square.size()));
            }
        });
        return Map.copyOf(pieces);
    }
}
