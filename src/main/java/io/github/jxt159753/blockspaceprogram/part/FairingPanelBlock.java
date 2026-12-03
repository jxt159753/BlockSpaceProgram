package io.github.jxt159753.blockspaceprogram.part;

import java.util.Collection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class FairingPanelBlock extends ConnectedHullBlock {
    public static final EnumProperty<FuelTankBlock.Shape> SHAPE = SMOOTH_SHAPE;
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    public FairingPanelBlock(Properties properties) {
        // Shape and occlusion are distinct: vanilla caches face occlusion by block state.
        super(properties.noOcclusion(), "fairing.blockspaceprogram");
    }

    @Override
    protected EnumProperty<FuelTankBlock.Shape> shapeProperty() {
        return SHAPE;
    }

    @Override
    protected boolean inheritsAppearance(Block block) {
        return block instanceof FairingPanelBlock
                || (block instanceof FuelTankBlock && !(block instanceof InterstageShroudBlock));
    }

    @Override
    protected boolean connectsTo(BlockState state, BlockState neighbor, Direction side) {
        return isPanel(neighbor);
    }

    public static boolean isPanel(BlockState state) {
        return state.getBlock() instanceof FairingPanelBlock;
    }

    public static boolean isSmooth(BlockState state) {
        return state != null && isPanel(state) && state.getValue(SHAPE) == FuelTankBlock.Shape.SMOOTH;
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    public boolean hidesNeighborFace(BlockGetter level, BlockPos pos, BlockState state, BlockState neighbor,
            Direction face) {
        if (state.getValue(SHAPE) != FuelTankBlock.Shape.SQUARE || !neighbor.supportsExternalFaceHiding()) {
            return false;
        }
        var cursor = new BlockPos.MutableBlockPos();
        boolean[] withinSlice = {true};
        FairingSlope.Neighborhood cells = (x, y, z) -> {
            // The caller may be compiling the neighboring cell one step away from this panel.
            if (Math.abs(x - face.getStepX()) > 2 || Math.abs(y - face.getStepY()) > 2
                    || Math.abs(z - face.getStepZ()) > 2) {
                withinSlice[0] = false;
                return FairingSlope.Cell.AIR;
            }
            var block = level.getBlockState(cursor.setWithOffset(pos, x, y, z));
            return isPanel(block) ? FairingSlope.Cell.PANEL : block.isAir() ? FairingSlope.Cell.AIR : FairingSlope.Cell.OTHER;
        };
        for (var side : HORIZONTAL) {
            int dx = side.getStepX(), dz = side.getStepZ();
            int depth = face == side.getOpposite() ? 1 : 0;
            if (FairingSlope.find(cells, dx, dz, 1).inset(face == Direction.DOWN ? 0 : 1) > depth
                    || FairingSlope.find(cells, dx, dz, -1).inset(face == Direction.UP ? 0 : 1) > depth) {
                return false;
            }
        }
        return withinSlice[0];
    }

    @Override
    public Component selectionStatus(Collection<BlockState> panels) {
        double mass = panels.stream().mapToDouble(state -> BlockPartProperties.get(state).mass()).sum();
        return Component.translatable("fairing.blockspaceprogram.mass", panels.size(), mass);
    }
}
