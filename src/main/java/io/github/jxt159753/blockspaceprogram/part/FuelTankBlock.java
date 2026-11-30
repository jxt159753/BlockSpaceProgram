package io.github.jxt159753.blockspaceprogram.part;

import java.util.Collection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class FuelTankBlock extends ConnectedHullBlock {
    public FuelTankBlock(Properties properties) {
        super(properties, "tank.blockspaceprogram");
    }

    @Override
    protected boolean inheritsAppearance(Block block) {
        return block instanceof FuelTankBlock;
    }

    @Override
    protected boolean connectsTo(BlockState state, BlockState neighbor, Direction side) {
        return connects(state, neighbor, side);
    }

    @Override
    protected Component groupStatus(Collection<BlockState> tanks) {
        var fuelTanks = tanks.stream().filter(tank -> !(tank.getBlock() instanceof InterstageShroudBlock)).toList();
        double capacity = fuelTanks.stream()
                .flatMap(tank -> BlockPartProperties.get(tank).fuelCapacity().values().stream())
                .mapToDouble(Double::doubleValue).sum();
        return Component.translatable("tank.blockspaceprogram.capacity", fuelTanks.size(), capacity);
    }

    public static boolean connects(BlockState state, BlockState neighbor, Direction side) {
        return state.getBlock() instanceof FuelTankBlock tank && neighbor.getBlock() instanceof FuelTankBlock other
                && tank.connectsOnFace(state, neighbor, side) && other.connectsOnFace(neighbor, state, side.getOpposite());
    }

    protected boolean connectsOnFace(BlockState state, BlockState neighbor, Direction face) {
        return true;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.hasProperty(BlockStateProperties.FACING)
                ? state.setValue(BlockStateProperties.FACING, rotation.rotate(state.getValue(BlockStateProperties.FACING))) : state;
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.hasProperty(BlockStateProperties.FACING)
                ? state.setValue(BlockStateProperties.FACING, mirror.mirror(state.getValue(BlockStateProperties.FACING))) : state;
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(SHAPE) == Shape.ROUNDED ? Shapes.empty() : Shapes.block();
    }

    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        // Both profiles occupy the same opaque cell.
        return level.getMaxLightLevel();
    }

    public enum Shape implements StringRepresentable {
        SQUARE("square"), ROUNDED("rounded");

        private final String name;

        Shape(String name) {
            this.name = name;
        }

        Shape opposite() {
            return this == SQUARE ? ROUNDED : SQUARE;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }
}
