package io.github.jxt159753.blockspaceprogram.part;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;

import io.github.jxt159753.blockspaceprogram.part.FuelTankBlock.Shape;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Appearance never participates in port matching, separation or collision. */
public final class DockingInterfaceBlock extends ConnectedHullBlock {
    public static final EnumProperty<Shape> PROFILE = EnumProperty.create("shape", Shape.class,
            Shape.SQUARE, Shape.ROUNDED, Shape.SMOOTH);

    public DockingInterfaceBlock(Properties properties) {
        super(properties, "docking_interface.blockspaceprogram");
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP));
    }

    @Override
    protected EnumProperty<Shape> shapeProperty() {
        return PROFILE;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(FACING);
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

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return shape(state) == Shape.SQUARE ? Shapes.block() : Shapes.empty();
    }

    /** A signed offset in half-cell units in the two axes of the mating plane. */
    public record Piece(int size, int u, int v, boolean hollow) {}

    public static Map<BlockPos, Piece> profiles(Map<BlockPos, BlockState> blocks) {
        var markers = new HashMap<DockingRingLayout.Cell, DockingRingLayout.Face>();
        blocks.forEach((pos, state) -> {
            if (state.getBlock() instanceof DockingInterfaceBlock) {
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
