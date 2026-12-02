package io.github.jxt159753.blockspaceprogram.compat.distanthorizons;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.config.EDhApiDepthRange;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import io.github.jxt159753.blockspaceprogram.client.ShaderPackTint;
import java.io.IOException;
import java.io.UncheckedIOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

final class DistantSkyBlend {
    private TextureTarget layer;
    private ShaderInstance shader;

    void registerShader(RegisterShadersEvent event) {
        var id = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "distant_sky_blend");
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), id, DefaultVertexFormat.POSITION),
                    loaded -> shader = loaded);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    boolean compose(RenderLevelStageEvent event, float opacity, int distance, @Nullable Matrix4f distantClipToWorld,
                    float horizonY) {
        var renderer = DhApi.Delayed.renderProxy;
        var depth = renderer.getDhDepthTextureGlId();
        // DH already rendered. Keep its pixels when this frame's depth or projection is unavailable.
        if (shader == null || !depth.success || distantClipToWorld == null) return true;
        float depthMin = renderer.getDepthRange() == EDhApiDepthRange.NEG_ONE_TO_POS_ONE ? -1 : 0;
        float farDepth = depthMin + renderer.getDepthDirection().farDepth * (1 - depthMin);

        var scene = Minecraft.getInstance().getMainRenderTarget();
        if (layer == null) {
            layer = new TextureTarget(scene.width, scene.height, false, Minecraft.ON_OSX);
        } else if (layer.width != scene.width || layer.height != scene.height) {
            layer.resize(scene.width, scene.height, Minecraft.ON_OSX);
        }
        // Resolve the sky layers first, then blend their color once at the world depth boundary.
        boolean drawn;
        layer.bindWrite(true);
        RenderSystem.disableDepthTest();
        RenderSystem.disableBlend();
        try {
            drawn = PlanetSkyClient.renderPostSky(event, false);
            if (drawn) {
                ShaderPackTint.prepareDistant(event, scene, layer, shader, horizonY, opacity,
                        new ShaderPackTint.DistantDepth(depth.payload, distantClipToWorld, depthMin, farDepth));
            }
        } finally {
            scene.bindWrite(true);
            RenderSystem.enableDepthTest();
        }
        if (!drawn) return false;

        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendEquation(GL14.GL_FUNC_ADD);
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        GL11.glDepthRange(1, 1);
        try {
            shader.setSampler("SkyLayer", layer.getColorTextureId());
            shader.setSampler("DistantDepth", depth.payload);
            shader.safeGetUniform("DistantDepthRange").set(depthMin, farDepth);
            shader.safeGetUniform("DistantClipToWorld").set(distantClipToWorld);
            shader.safeGetUniform("DistantEdgeRange").set((float) (DistantTerrainTransition.EDGE_START * distance),
                    (float) (DistantTerrainTransition.EDGE_END * distance));
            shader.safeGetUniform("HorizonY").set(horizonY);
            shader.safeGetUniform("Opacity").set(opacity);
            RenderSystem.setShader(() -> shader);
            var quad = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            quad.addVertex(-1, -1, 0);
            quad.addVertex(1, -1, 0);
            quad.addVertex(1, 1, 0);
            quad.addVertex(-1, 1, 0);
            BufferUploader.drawWithShader(quad.buildOrThrow());
        } finally {
            GL11.glDepthRange(0, 1);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
        }
        return true;
    }

    void close() {
        if (layer != null) {
            layer.destroyBuffers();
            layer = null;
        }
    }
}
