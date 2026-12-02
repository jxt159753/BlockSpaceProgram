package io.github.jxt159753.blockspaceprogram.compat.iris.clouds.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.jxt159753.blockspaceprogram.compat.iris.clouds.ShaderPackClouds;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.Iris", remap = false)
abstract class IrisCloudDimensionMixin {
    @ModifyExpressionValue(method = "getCurrentDimension", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/dimension/DimensionType;effectsLocation()Lnet/minecraft/resources/ResourceLocation;"))
    private static ResourceLocation bsp$airlessDimensionEffects(ResourceLocation effects) {
        return ShaderPackClouds.canUseEndProgram(Minecraft.getInstance().level)
                ? Level.END.location() : effects;
    }
}
