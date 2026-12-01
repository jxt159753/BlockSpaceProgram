package io.github.jxt159753.blockspaceprogram.client.tint.mixin;

import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import io.github.jxt159753.blockspaceprogram.client.tint.ShaderPackTint;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PlanetSkyClient.class, remap = false)
abstract class PlanetSkyClientMixin {
    @Inject(method = "renderPostSky", at = @At("HEAD"), cancellable = true)
    private static void bsp$composeTint(RenderLevelStageEvent event, boolean maskWithWorldDepth,
                                       CallbackInfoReturnable<Boolean> ci) {
        if (maskWithWorldDepth && ShaderPackTint.composeVanilla(event)) ci.setReturnValue(true);
    }
}
