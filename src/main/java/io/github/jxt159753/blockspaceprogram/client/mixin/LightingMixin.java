package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.Lighting;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Lighting.class)
abstract class LightingMixin {
    @WrapOperation(method = "setupLevel", at = @At(value = "INVOKE", target =
            "Lcom/mojang/blaze3d/systems/RenderSystem;setupLevelDiffuseLighting(Lorg/joml/Vector3f;Lorg/joml/Vector3f;)V"))
    private static void bsp$worldLights(Vector3f first, Vector3f second, Operation<Void> setup) {
        var rotation = PlanetSkyClient.surfaceToOrbitLighting();
        if (rotation != null) {
            first = rotation.transform(first, new Vector3f());
            second = rotation.transform(second, new Vector3f());
        }
        setup.call(first, second);
    }
}
