package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.occlusion.OcclusionCuller", remap = false)
abstract class SodiumOcclusionCullerMixin {
    @ModifyArg(method = "isWithinRenderDistance", at = @At(value = "INVOKE", target = "Ljava/lang/Math;abs(F)F"),
            require = 0)
    private static float bsp$includeGroundBelowCamera(float sectionMinusCameraY, @Local(argsOnly = true) float distance) {
        if (sectionMinusCameraY <= -distance) {
            var game = Minecraft.getInstance();
            if (game.level != null && PlanetSkyClient.aboveSurface(game.level, game.gameRenderer.getMainCamera().getPosition().y)) {
                return sectionMinusCameraY / 4;
            }
        }
        return sectionMinusCameraY;
    }
}
