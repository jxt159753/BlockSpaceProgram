package io.github.jxt159753.blockspaceprogram.part;

import java.util.Collection;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class FuelTankBlock extends ConnectedHullBlock {
    public static final EnumProperty<Shape> TANK_SHAPE = EnumProperty.create("shape", Shape.class);
    private static BiPredicate<Level, BlockPos> inSubLevel = (level, pos) -> false;

    public FuelTankBlock(Properties properties) {
        super(properties, "tank.blockspaceprogram");
    }

    @Override
    protected EnumProperty<Shape> shapeProperty() {
        return TANK_SHAPE;
    }

    public static void setSubLevelLookup(BiPredicate<Level, BlockPos> lookup) {
        inSubLevel = lookup;
    }

    public static boolean isSmooth(BlockState state) {
        return state.hasProperty(TANK_SHAPE) && state.getValue(TANK_SHAPE) == Shape.SMOOTH;
    }

    public static boolean isVertical(BlockState state) {
        return !state.hasProperty(BlockStateProperties.FACING)
                || state.getValue(BlockStateProperties.FACING).getAxis().isVertical();
    }

    private static boolean isHidden(BlockState state) {
        return state.hasProperty(TANK_SHAPE) && state.getValue(TANK_SHAPE) == Shape.HIDDEN;
    }

    public static BlockState visibleState(BlockState state) {
        return isHidden(state) ? state.setValue(TANK_SHAPE, Shape.SMOOTH) : state;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return isHidden(state) ? RenderShape.INVISIBLE : RenderShape.MODEL;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moving) {
        if (level instanceof ServerLevel && isHidden(state) && !inSubLevel.test(level, pos)) {
            // Check again on the tick so a plot being populated can finish registering its blocks.
            level.scheduleTick(pos, this, 1);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (isHidden(state) && !inSubLevel.test(level, pos)) {
            level.setBlock(pos, visibleState(state), UPDATE_CLIENTS);
        }
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (isHidden(state)) {
            // A block-state item component can override the shape selected by getStateForPlacement.
            level.setBlock(pos, visibleState(state), UPDATE_CLIENTS);
        }
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        var stack = super.getCloneItemStack(level, pos, state);
        if (isSmooth(visibleState(state))) {
            stack.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(TANK_SHAPE, Shape.SMOOTH));
        }
        return stack;
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return super.getDrops(visibleState(state), params);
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
    public Component selectionStatus(Collection<BlockState> tanks) {
        double capacity = tanks.stream().filter(tank -> !(tank.getBlock() instanceof InterstageShroudBlock))
                .flatMap(tank -> BlockPartProperties.get(tank).fuelCapacity().values().stream())
                .mapToDouble(Double::doubleValue).sum();
        return Component.translatable("tank.blockspaceprogram.capacity", tanks.size(), capacity);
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
        return shape(state) == Shape.SQUARE ? Shapes.block() : Shapes.empty();
    }

    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        // Both profiles occupy the same opaque cell.
        return level.getMaxLightLevel();
    }

    public enum Shape implements StringRepresentable {
        SQUARE("square"), ROUNDED("rounded"), SMOOTH("smooth"), HIDDEN("hidden");

        private final String name;

        Shape(String name) {
            this.name = name;
        }

        public Component label() {
            return Component.translatable("wrench.blockspaceprogram.shape." + name);
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }
}
