package io.github.jxt159753.blockspaceprogram.compat.distanthorizons;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import java.io.IOException;
import java.io.UncheckedIOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.lwjgl.opengl.GL11;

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

    boolean compose(RenderLevelStageEvent event, float opacity) {
        if (shader == null || opacity >= 1) return false;
        if (opacity <= 0) return true;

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
        } finally {
            scene.bindWrite(true);
            RenderSystem.enableDepthTest();
        }
        if (!drawn) return false;

        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        GL11.glDepthRange(1, 1);
        try {
            shader.setSampler("SkyLayer", layer.getColorTextureId());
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
        if (layer != null) layer.destroyBuffers();
    }
}
