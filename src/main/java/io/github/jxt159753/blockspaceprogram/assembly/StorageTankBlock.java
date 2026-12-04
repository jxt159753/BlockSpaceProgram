package io.github.jxt159753.blockspaceprogram.assembly;

import com.mojang.serialization.MapCodec;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidUtil;

public final class StorageTankBlock extends BaseEntityBlock {
    public static final BooleanProperty WINDOW = BooleanProperty.create("window");
    private static final MapCodec<StorageTankBlock> CODEC = simpleCodec(StorageTankBlock::new);

    public StorageTankBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(WINDOW, false));
    }

    @Override
    protected MapCodec<StorageTankBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(WINDOW);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public StorageTankBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StorageTankBlockEntity(pos, state);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moving) {
        if (level instanceof ServerLevel server && !oldState.is(this)) {
            // Let a multi-block placement finish creating its block entities before partitioning.
            server.scheduleTick(pos, this, 1);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof StorageTankBlockEntity tank && tank.needsLayout()) {
            StorageTankBlockEntity.rebuild(level, pos, null);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (level instanceof ServerLevel server && !replacement.is(this)
                && level.getBlockEntity(pos) instanceof StorageTankBlockEntity tank) {
            // Use the old controller before vanilla removes its block entity.
            StorageTankBlockEntity.rebuild(server, pos, tank);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (stack.getCapability(Capabilities.FluidHandler.ITEM) == null) {
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide || FluidUtil.interactWithFluidHandler(player, hand, level, pos, hit.getDirection())) {
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.FAIL;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.getOffhandItem().getCapability(Capabilities.FluidHandler.ITEM) != null) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof StorageTankBlockEntity tank) {
            if (player.isShiftKeyDown()) {
                level.setBlock(pos, state.cycle(WINDOW), Block.UPDATE_ALL);
            } else {
                player.displayClientMessage(Component.translatable("storage_tank.blockspaceprogram.amount",
                        String.format(Locale.ROOT, "%,d", tank.getFluidInTank(0).getAmount()),
                        String.format(Locale.ROOT, "%,d", tank.getTankCapacity(0))), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
