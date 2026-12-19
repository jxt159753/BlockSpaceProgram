package io.github.jxt159753.blockspaceprogram.part;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.jetbrains.annotations.Nullable;

/** A recoverable, invisible hull block anchoring a generated shell on a horizontal deck. */
public abstract class ShellMarkerBlock extends Block implements HiddenHullBlock {
    public static final BooleanProperty HIDDEN = BooleanProperty.create("hidden");
    private final Direction outward;

    protected ShellMarkerBlock(Properties properties, Direction outward) {
        super(properties);
        this.outward = outward;
        registerDefaultState(defaultBlockState().setValue(HIDDEN, false));
    }

    public Direction outward() {
        return outward;
    }

    public static boolean isMarker(BlockState state) {
        return state != null && state.getBlock() instanceof ShellMarkerBlock;
    }

    public static boolean isVisible(BlockState state) {
        return isMarker(state) && !state.getValue(HIDDEN);
    }

    private static boolean isHidden(BlockState state) {
        return isMarker(state) && state.getValue(HIDDEN);
    }

    public static BlockState visibleState(BlockState state) {
        return isHidden(state) ? state.setValue(HIDDEN, false) : state;
    }

    @Override
    public boolean isHiddenState(BlockState state) {
        return isHidden(state);
    }

    @Override
    public BlockState visibleHullState(BlockState state) {
        return visibleState(state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HIDDEN);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var support = context.getClickedPos().relative(outward.getOpposite());
        return context.getClickedFace() == outward && canAttachTo(level, support, level.getBlockState(support))
                ? defaultBlockState() : null;
    }

    public static boolean canAttachTo(BlockGetter level, BlockPos pos, @Nullable BlockState state) {
        return state != null && !state.canBeReplaced() && !state.is(BlockSpaceProgram.HULL_BOUNDARY)
                && !isMarker(state) && HullBlock.canCapture(level, pos, state);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moving) {
        HiddenHullRecovery.schedule(state, level, pos);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        HiddenHullRecovery.restore(state, level, pos);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (isHidden(state)) {
            level.setBlock(pos, visibleState(state), UPDATE_CLIENTS);
        }
    }
}
