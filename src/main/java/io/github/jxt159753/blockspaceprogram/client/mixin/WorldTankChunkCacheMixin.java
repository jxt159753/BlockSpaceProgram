package io.github.jxt159753.blockspaceprogram.client.mixin;

import io.github.jxt159753.blockspaceprogram.client.WorldSmoothTanks;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientChunkCache.class)
abstract class WorldTankChunkCacheMixin {
    @Shadow @Final private ClientLevel level;

    @Inject(method = {"updateViewCenter", "updateViewRadius"}, at = @At("TAIL"))
    private void bsp$viewRangeChanged(CallbackInfo callback) {
        WorldSmoothTanks.viewRangeChanged(level);
    }
}
