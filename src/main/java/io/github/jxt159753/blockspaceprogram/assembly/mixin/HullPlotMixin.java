package io.github.jxt159753.blockspaceprogram.assembly.mixin;

import io.github.jxt159753.blockspaceprogram.assembly.HullPlotGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Flowing fluids and direct machine writes need not post a player place/break event. */
@Mixin(Level.class)
abstract class HullPlotMixin {
    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("HEAD"), cancellable = true)
    private void protectShipBlock(BlockPos pos, BlockState next, int flags, int recursion, CallbackInfoReturnable<Boolean> result) {
        if (HullPlotGuard.blocks((Level) (Object) this, pos, next)) result.setReturnValue(false);
    }

    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z",
            at = @At("HEAD"), cancellable = true)
    private void preventShipDrops(BlockPos pos, boolean drops, Entity entity, int recursion, CallbackInfoReturnable<Boolean> result) {
        if (HullPlotGuard.locked((Level) (Object) this, pos)) result.setReturnValue(false);
    }
}
