package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties.Appearance;
import io.github.jxt159753.blockspaceprogram.client.HandoffSurface;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffExperiment;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlanetSkyClient.class)
abstract class PlanetSkyMixin {
    @Shadow private static ShaderInstance shader;

    @ModifyExpressionValue(method = "registerShader", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/resources/ResourceLocation;fromNamespaceAndPath(Ljava/lang/String;Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;"))
    private static ResourceLocation bsp$useSurfaceFadeShader(ResourceLocation original) {
        return HandoffExperiment.LIVE ? ResourceLocation.fromNamespaceAndPath(HandoffExperiment.ID, original.getPath()) : original;
    }

    @WrapOperation(method = "drawBody", at = @At(value = "INVOKE", target =
            "Lio/github/jxt159753/blockspaceprogram/client/PlanetSkyClient;appearance(Lnet/minecraft/resources/ResourceLocation;)Lio/github/jxt159753/blockspaceprogram/assembly/PlanetFlightProperties$Appearance;"))
    private static Appearance bsp$drawOverlay(ResourceLocation dimension, Operation<Appearance> original) {
        var appearance = original.call(dimension);
        HandoffSurface.draw(shader, dimension, appearance);
        return appearance;
    }

    @Inject(method = "drawBody", at = @At("RETURN"))
    private static void bsp$unbindTileFade(CallbackInfo callback) {
        if (HandoffExperiment.LIVE) {
            shader.setSampler("LoadedSurfaceAge", null);
        }
    }
}
