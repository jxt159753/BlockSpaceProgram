package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(SectionOcclusionGraph.class)
abstract class SectionOcclusionGraphMixin {
    @Shadow private ViewArea viewArea;

    @ModifyArg(method = "getRelativeFrom", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;abs(I)I"))
    private int bsp$includeGroundBelowCamera(int cameraMinusSectionY, @Local(argsOnly = true) BlockPos cameraSection) {
        if (cameraMinusSectionY > viewArea.getViewDistance() * 16
                && viewArea.getLevelHeightAccessor() instanceof ClientLevel level
                && PlanetSkyClient.aboveSurface(level, cameraSection.getY())) {
            // The projection's far plane is four times the horizontal view distance.
            return cameraMinusSectionY / 4;
        }
        return cameraMinusSectionY;
    }
}
