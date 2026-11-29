package io.github.jxt159753.blockspaceprogram.compat.iris.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.shadows.ShadowRenderer", remap = false)
abstract class IrisShadowRendererMixin {
    // Geometry arrives in orbital axes. The pack samples the atlas in surface axes.
    @ModifyExpressionValue(method = "renderShadows", at = @At(value = "INVOKE", target =
            "Lnet/irisshaders/iris/shadows/ShadowRenderer;createShadowModelView(FFFF)Lcom/mojang/blaze3d/vertex/PoseStack;"))
    private PoseStack bsp$orbitalShadowCasters(PoseStack poses) {
        var rotation = PlanetSkyClient.surfaceToOrbitLighting();
        if (rotation != null) poses.mulPose(rotation.conjugate(new Quaternionf()));
        return poses;
    }
}
