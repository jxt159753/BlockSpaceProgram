package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import io.github.jxt159753.blockspaceprogram.client.WorldSmoothTanks;
import net.minecraft.client.Camera;
import net.minecraft.client.PrioritizeChunkUpdates;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.joml.Matrix4f;
import org.lwjgl.opengl.EXTBlendColor;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    @Shadow private ClientLevel level;

    @ModifyExpressionValue(method = "compileSections", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;"))
    private Object bsp$rebuildWorldTankSections(Object priority, @Local SectionRenderDispatcher.RenderSection section) {
        // Swap the old block mesh in the frame that publishes the replacement shell.
        return WorldSmoothTanks.replacesTerrainThisFrame(section.getOrigin())
                ? PrioritizeChunkUpdates.PLAYER_AFFECTED : priority;
    }

    @Inject(method = "renderSky", at = @At(value = "INVOKE", target = "Ljava/lang/Runnable;run()V", ordinal = 0),
            cancellable = true)
    private void bsp$renderPlanetSky(Matrix4f view, Matrix4f projection, float partialTick, Camera camera,
                                     boolean isFoggy, Runnable setupFog, CallbackInfo callback) {
        if (PlanetSkyClient.render(level, camera, partialTick, view, projection, isFoggy)) {
            callback.cancel();
        }
    }

    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/LevelRenderer;renderClouds(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;FDDD)V"))
    private void bsp$fadeClouds(LevelRenderer renderer, PoseStack poses, Matrix4f view, Matrix4f projection,
                                float partialTick, double x, double y, double z, Operation<Void> draw) {
        float opacity = PlanetSkyClient.cloudOpacity(level, y);
        if (opacity == 0) return;
        // Sodium's cloud shader multiplies its final opacity by the fog color's alpha.
        float[] fog = RenderSystem.getShaderFogColor();
        float alpha = fog[3];
        RenderSystem.setShaderFogColor(fog[0], fog[1], fog[2], alpha * opacity);
        try {
            draw.call(renderer, poses, view, projection, partialTick, x, y, z);
        } finally {
            RenderSystem.setShaderFogColor(fog[0], fog[1], fog[2], alpha);
        }
    }

    @WrapOperation(method = "renderClouds", at = @At(value = "INVOKE", target =
            "Lcom/mojang/blaze3d/vertex/VertexBuffer;drawWithShader(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lnet/minecraft/client/renderer/ShaderInstance;)V"))
    private void bsp$blendVanillaClouds(VertexBuffer buffer, Matrix4f view, Matrix4f projection, ShaderInstance shader,
                                        Operation<Void> draw, PoseStack poses, Matrix4f frustum, Matrix4f clip,
                                        float partialTick, double x, double y, double z) {
        float opacity = PlanetSkyClient.cloudOpacity(level, y);
        if (opacity >= 1) {
            draw.call(buffer, view, projection, shader);
            return;
        }
        // Blend after the shader's cutout test so its 0.1 threshold cannot pop the last clouds.
        // Vanilla cloud faces have 0.8 opacity. The separate alpha also serves the Fabulous target.
        float[] previous = new float[4];
        GL11.glGetFloatv(EXTBlendColor.GL_BLEND_COLOR_EXT, previous);
        float color = 0.8F * opacity;
        GL14.glBlendColor(color, color, color, opacity);
        RenderSystem.blendFuncSeparate(GL14.GL_CONSTANT_COLOR, GL14.GL_ONE_MINUS_CONSTANT_COLOR,
                GL14.GL_CONSTANT_ALPHA, GL14.GL_ONE_MINUS_CONSTANT_ALPHA);
        try {
            draw.call(buffer, view, projection, shader);
        } finally {
            RenderSystem.defaultBlendFunc();
            GL14.glBlendColor(previous[0], previous[1], previous[2], previous[3]);
        }
    }
}
