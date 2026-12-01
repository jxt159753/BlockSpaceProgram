package io.github.jxt159753.blockspaceprogram.client.smoothtank.mixin;

import io.github.jxt159753.blockspaceprogram.client.SmoothTankWorld;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class SmoothTankWorldUpdateMixin {
    @Inject(method = "sendBlockUpdated", at = @At("TAIL"))
    private void bsp$smoothTankChanged(BlockPos pos, BlockState before, BlockState after, int flags, CallbackInfo ci) {
        SmoothTankWorld.changed((ClientLevel) (Object) this, pos, before, after);
    }
}
