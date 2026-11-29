package io.github.jxt159753.blockspaceprogram.client.mixin;

import io.github.jxt159753.blockspaceprogram.client.LightQueryHeight;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.lighting.LightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LightEngine.class)
abstract class LightEngineMixin {
    @ModifyVariable(method = "getLightValue", at = @At("HEAD"), argsOnly = true)
    private BlockPos bsp$clampLightQueryHeight(BlockPos pos) {
        int y = pos.getY();
        int clampedY = LightQueryHeight.clamp(y);
        // Both packed limits are outside the buildable Y range, so vanilla still supplies the light value.
        return y == clampedY ? pos : pos.atY(clampedY);
    }
}
