package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.io.IOException;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
final class OrbitMap3dRenderer implements AutoCloseable {
    private static ShaderInstance globeShader;
    private static ShaderInstance lineShader;
    private static final Vec3 SUN = new Vec3(-0.52, -0.71, 0.47).normalize();
    private static final Matrix4f IDENTITY = new Matrix4f();
    private TextureTarget target;
    private VertexBuffer lineBuffer;

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id("orbit_map_globe"),
                DefaultVertexFormat.POSITION), shader -> globeShader = shader);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id("orbit_map_stroke"),
                DefaultVertexFormat.POSITION_COLOR), shader -> lineShader = shader);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, name);
    }

    void render(GuiGraphics graphics, PixelRect area, OrbitMap3dView view, List<Globe> globes, List<Stroke> lines) {
        graphics.flush();
        var main = Minecraft.getInstance().getMainRenderTarget();
        var previousShader = RenderSystem.getShader();
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        int sourceRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int destRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int sourceAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int destAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        try {
            resize(view.width(), view.height());
            RenderSystem.depthMask(true);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.disableBlend();
            for (var globe : globes) {
                drawGlobe(view, globe, 0);
            }

            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            for (var globe : globes) {
                if (globe.atmosphere()) {
                    drawGlobe(view, globe, 0.095f);
                }
            }
            RenderSystem.disableBlend();
            drawLines(view, lines);

            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.frameBufferId);
            int y = main.viewHeight - area.top();
            GlStateManager._glBlitFrameBuffer(0, 0, view.width(), view.height(), area.left(), y - view.height(),
                    area.left() + view.width(), y, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        } finally {
            main.bindWrite(true);
            RenderSystem.depthMask(depthWrite);
            RenderSystem.depthFunc(depthFunc);
            if (!depth) {
                RenderSystem.disableDepthTest();
            }
            GlStateManager._blendFuncSeparate(sourceRgb, destRgb, sourceAlpha, destAlpha);
            if (blend) {
                RenderSystem.enableBlend();
            } else {
                RenderSystem.disableBlend();
            }
            RenderSystem.setShader(() -> previousShader);
        }
    }

    private void resize(int width, int height) {
        if (target == null) {
            target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
            target.setClearColor(0.025f, 0.043f, 0.071f, 1);
        } else if (target.width != width || target.height != height) {
            target.resize(width, height, Minecraft.ON_OSX);
        }
    }

    private static void drawGlobe(OrbitMap3dView view, Globe globe, float halo) {
        Vec3 center = view.toCamera(globe.sphere().center());
        double radius = globe.sphere().radius();
        double halfWidth = OrbitMap3dView.TAN_HALF_FOV * view.width() / view.height();
        double halfHeight = OrbitMap3dView.TAN_HALF_FOV;
        double extent = radius * (1 + halo);
        if (center.z + extent < view.near()) {
            return;
        }
        var x = Bounds.project(center.x, center.z, extent, halfWidth);
        var y = Bounds.project(center.y, center.z, extent, halfHeight);
        if (x.min() >= x.max() || y.min() >= y.max()) {
            return;
        }

        var shader = globeShader;
        shader.safeGetUniform("RayScale").set((float) halfWidth, (float) halfHeight);
        shader.safeGetUniform("Depth").set((float) view.depthOffset(), (float) view.depthScale());
        shader.safeGetUniform("CenterInRadii").set(center.scale(1 / radius).toVector3f());
        shader.safeGetUniform("Radius").set((float) radius);
        shader.safeGetUniform("PrimeMeridian").set(view.direction(globe.prime()).toVector3f());
        shader.safeGetUniform("North").set(view.direction(OrbitMap3dView.NORTH).toVector3f());
        shader.safeGetUniform("West").set(view.direction(globe.prime().cross(OrbitMap3dView.NORTH)).toVector3f());
        shader.safeGetUniform("Sun").set(view.direction(SUN).toVector3f());
        shader.safeGetUniform("Halo").set(halo);
        shader.safeGetUniform("Rocky").set(globe.atmosphere() ? 0 : 1);
        shader.safeGetUniform("SurfaceSeed").set(PlanetSkyProjection.surfaceSeed(globe.id().toString()));

        var texture = SurfaceMapClient.texture(globe.id());
        shader.safeGetUniform("SurfaceMapWeight").set(texture == null ? 0.0f : 1.0f);
        shader.setSampler("SurfaceMap", texture == null ? null : texture.id());
        if (texture != null) {
            float width = texture.width();
            shader.safeGetUniform("SurfaceMapSampling").set((float) (width / (2 * Math.PI)), 4 / (width * width));
        }
        RenderSystem.setShader(() -> shader);
        var vertices = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        vertices.addVertex(x.min(), y.min(), 0);
        vertices.addVertex(x.max(), y.min(), 0);
        vertices.addVertex(x.max(), y.max(), 0);
        vertices.addVertex(x.min(), y.max(), 0);
        BufferUploader.drawWithShader(vertices.buildOrThrow());
    }

    private void drawLines(OrbitMap3dView view, List<Stroke> lines) {
        var vertices = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (var line : lines) {
            var a = line.segment().a();
            var b = line.segment().b();
            double dx = b.x() - a.x();
            double dy = b.y() - a.y();
            double length = Math.hypot(dx, dy);
            if (length == 0) {
                continue;
            }
            double ox = -dy * line.width() / (2 * length);
            double oy = dx * line.width() / (2 * length);
            vertex(vertices, view, a, -ox, -oy, line.color());
            vertex(vertices, view, a, ox, oy, line.color());
            vertex(vertices, view, b, ox, oy, line.color());
            vertex(vertices, view, b, -ox, -oy, line.color());
        }
        try (var mesh = vertices.build()) {
            if (mesh == null) {
                return;
            }
            if (lineBuffer == null) {
                lineBuffer = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            }
            lineBuffer.bind();
            // VertexBuffer.upload consumes the mesh.
            lineBuffer.upload(mesh);
            RenderSystem.depthFunc(GL11.GL_GREATER);
            lineShader.safeGetUniform("Ink").set(0.30f);
            lineBuffer.drawWithShader(IDENTITY, IDENTITY, lineShader);
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            lineShader.safeGetUniform("Ink").set(1.0f);
            lineBuffer.drawWithShader(IDENTITY, IDENTITY, lineShader);
        } finally {
            VertexBuffer.unbind();
        }
    }

    private static void vertex(BufferBuilder vertices, OrbitMap3dView view, OrbitMap3dView.Point point,
                               double x, double y, int color) {
        float clipX = (float) (2 * (point.x() + x) / view.width() - 1);
        float clipY = (float) (1 - 2 * (point.y() + y) / view.height());
        float clipZ = (float) (2 * (view.depthOffset() - view.depthScale() / point.z()) - 1);
        vertices.addVertex(clipX, clipY, clipZ).setColor(color);
    }

    @Override
    public void close() {
        if (target != null) {
            target.destroyBuffers();
            target = null;
        }
        if (lineBuffer != null) {
            lineBuffer.close();
            lineBuffer = null;
        }
    }

    private record Bounds(float min, float max) {
        static Bounds project(double offset, double depth, double radius, double tangent) {
            if (depth <= radius) {
                return new Bounds(-1, 1);
            }
            double edge = radius * Math.sqrt(offset * offset + depth * depth - radius * radius);
            double divisor = (depth * depth - radius * radius) * tangent;
            return new Bounds((float) Math.max(-1, (offset * depth - edge) / divisor),
                    (float) Math.min(1, (offset * depth + edge) / divisor));
        }
    }

    record PixelRect(int left, int top, int width, int height) {}

    record Globe(ResourceLocation id, OrbitMap3dView.Sphere sphere, Vec3 prime, boolean atmosphere) {}

    record Stroke(OrbitMap3dView.Segment segment, int color, float width) {}
}
