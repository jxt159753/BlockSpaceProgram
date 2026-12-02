package io.github.jxt159753.blockspaceprogram.compat.iris.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.jxt159753.blockspaceprogram.client.LiveShipHandoff;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import io.github.jxt159753.blockspaceprogram.client.WorldSmoothTanks;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.shadows.ShadowRenderer", remap = false)
abstract class IrisShadowRendererMixin {
    @Shadow public static Frustum FRUSTUM;

    // Geometry arrives in orbital axes. The pack samples the atlas in surface axes.
    @ModifyExpressionValue(method = "renderShadows", at = @At(value = "INVOKE", target =
            "Lnet/irisshaders/iris/shadows/ShadowRenderer;createShadowModelView(FFFF)Lcom/mojang/blaze3d/vertex/PoseStack;"))
    private PoseStack bsp$orbitalShadowCasters(PoseStack poses) {
        var rotation = PlanetSkyClient.surfaceToOrbitLighting();
        if (rotation != null) poses.mulPose(rotation.conjugate(new Quaternionf()));
        return poses;
    }
    // Draw the client stand-in as a caster so the hull still shadows the parts underneath it.
    @Inject(method = "renderShadows", at = @At(value = "INVOKE", ordinal = 2, shift = At.Shift.AFTER, target =
            "Lnet/irisshaders/iris/mixin/LevelRendererAccessor;invokeRenderSectionLayer(Lnet/minecraft/client/renderer/RenderType;DDDLorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"))
    private void bsp$handoffShadow(CallbackInfo callback, @Local(argsOnly = true) Camera camera, @Local PoseStack poses) {
        LiveShipHandoff.renderShadow(poses, camera);
        WorldSmoothTanks.renderShadow(poses, camera, FRUSTUM);
    }
}
