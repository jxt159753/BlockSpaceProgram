package io.github.jxt159753.blockspaceprogram.client.tint.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.pipeline.TextureTarget;
import io.github.jxt159753.blockspaceprogram.client.tint.ShaderPackTint;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "io.github.jxt159753.blockspaceprogram.compat.distanthorizons.DistantSkyBlend", remap = false)
abstract class DistantSkyBlendMixin {
    @Unique
    private static final String COMPOSE = "compose(Lnet/neoforged/neoforge/client/event/RenderLevelStageEvent;FILorg/joml/Matrix4f;F)Z";

    @Shadow private TextureTarget layer;
    @Shadow private ShaderInstance shader;
    @Unique private int bsp$distantDepth;

    @ModifyArg(method = COMPOSE, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ShaderInstance;setSampler(Ljava/lang/String;Ljava/lang/Object;)V",
            ordinal = 1), index = 1)
    private Object bsp$captureDepth(Object depth) {
        bsp$distantDepth = (Integer) depth;
        return depth;
    }

    @Inject(method = COMPOSE, at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShader(Ljava/util/function/Supplier;)V"))
    private void bsp$tintLayer(RenderLevelStageEvent event, float opacity, int distance, Matrix4f distantClipToWorld,
                               float horizonY, CallbackInfoReturnable<Boolean> ci,
                               @Local(ordinal = 2) float depthMin, @Local(ordinal = 3) float farDepth) {
        int color = ShaderPackTint.tintDistant(event, layer, opacity, horizonY,
                new ShaderPackTint.DistantDepth(bsp$distantDepth, distantClipToWorld, depthMin, farDepth));
        shader.setSampler("SkyLayer", color);
    }
}
