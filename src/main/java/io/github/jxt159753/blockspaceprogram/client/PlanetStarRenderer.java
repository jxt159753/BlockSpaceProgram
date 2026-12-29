package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.io.IOException;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;

final class PlanetStarRenderer {
    private static ShaderInstance shader;
    private static VertexBuffer stars;

    private PlanetStarRenderer() {}

    static void registerShader(RegisterShadersEvent event) throws IOException {
        var id = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "planet_stars");
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id, DefaultVertexFormat.POSITION_TEX_COLOR),
                loaded -> shader = loaded);
    }

    static void draw(Matrix4f view, Matrix4f projection, int width, int height, float brightness) {
        if (stars == null) {
            stars = build();
        }
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        shader.safeGetUniform("StarBrightness").set(brightness);
        shader.safeGetUniform("StarViewport").set((float) width, (float) height);
        stars.bind();
        try {
            stars.drawWithShader(view, projection, shader);
        } finally {
            VertexBuffer.unbind();
        }
    }

    static void close() {
        if (stars != null) {
            stars.close();
            stars = null;
        }
    }

    private static VertexBuffer build() {
        var builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (var star : PlanetStarField.generate(PlanetStarField.SEED)) {
            float radius = star.angularRadius();
            float brightness = star.brightness();
            float red = brightness * (1 - 0.17F * Math.max(0, -star.warmth()));
            float green = brightness * (1 - 0.08F * Math.abs(star.warmth()));
            float blue = brightness * (1 - 0.20F * Math.max(0, star.warmth()));
            vertex(builder, star, -radius, -radius, red, green, blue);
            vertex(builder, star, radius, -radius, red, green, blue);
            vertex(builder, star, radius, radius, red, green, blue);
            vertex(builder, star, -radius, radius, red, green, blue);
        }
        var buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(builder.buildOrThrow());
        VertexBuffer.unbind();
        return buffer;
    }

    private static void vertex(BufferBuilder builder, PlanetStarField.Star star, float u, float v,
                               float red, float green, float blue) {
        builder.addVertex((float) star.x(), (float) star.y(), (float) star.z()).setUv(u, v).setColor(red, green, blue, 1);
    }
}
