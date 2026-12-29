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
import io.github.jxt159753.blockspaceprogram.orbit.CelestialBody;
import io.github.jxt159753.blockspaceprogram.orbit.OrbitalMapOrbits;
import java.io.IOException;
import java.util.Comparator;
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
final class OrbitalMapRenderer implements AutoCloseable {
    private static ShaderInstance depthShader;
    private static ShaderInstance lineShader;
    private static final Matrix4f IDENTITY = new Matrix4f();
    private TextureTarget target;
    private VertexBuffer lineBuffer;

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id("orbit_map_depth"),
                DefaultVertexFormat.POSITION), shader -> depthShader = shader);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id("orbit_map_stroke"),
                DefaultVertexFormat.POSITION_TEX_COLOR), shader -> lineShader = shader);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, name);
    }

    void render(GuiGraphics graphics, PixelRect area, OrbitalMapViewport view, List<Globe> globes, List<Stroke> lines,
                double seconds, float nightSideBrightness) {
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
            GL11.glDrawBuffer(GL11.GL_NONE);
            try {
                for (var globe : globes) {
                    drawDepth(view, globe.sphere());
                }
            } finally {
                GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
            }

            RenderSystem.depthMask(false);
            RenderSystem.disableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            if (PlanetSkyClient.beginMapBodies(view, seconds, nightSideBrightness)) {
                // The sky shader has premultiplied alpha and no depth output.
                for (var globe : globes.stream().sorted(Comparator.comparingDouble(
                        (Globe body) -> body.sphere().center().subtract(view.eye()).lengthSquared()).reversed()).toList()) {
                    PlanetSkyClient.drawMapBody(globe.body(), globe.sphere().radius(),
                            OrbitalMapOrbits.minecraftVector(globe.sphere().center().subtract(view.eye())),
                            globe.prime(), globe.light());
                }
            }
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableDepthTest();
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

    private static void drawDepth(OrbitalMapViewport view, OrbitalMapViewport.Sphere sphere) {
        var bounds = view.sphereBounds(sphere);
        if (bounds == null) {
            return;
        }
        var shader = depthShader;
        shader.safeGetUniform("RayScale").set((float) view.halfWidth(), (float) OrbitalMapViewport.TAN_HALF_FOV);
        shader.safeGetUniform("Depth").set((float) view.depthOffset(), (float) view.depthScale());
        var center = view.toCamera(sphere.center()).scale(1 / sphere.radius());
        shader.safeGetUniform("CenterInRadii").set((float) center.x(), (float) center.y(), (float) center.z());
        shader.safeGetUniform("Radius").set((float) sphere.radius());
        RenderSystem.setShader(() -> shader);
        var vertices = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        vertices.addVertex(bounds.left(), bounds.bottom(), 0);
        vertices.addVertex(bounds.right(), bounds.bottom(), 0);
        vertices.addVertex(bounds.right(), bounds.top(), 0);
        vertices.addVertex(bounds.left(), bounds.top(), 0);
        BufferUploader.drawWithShader(vertices.buildOrThrow());
    }

    private void drawLines(OrbitalMapViewport view, List<Stroke> lines) {
        var vertices = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (var line : lines) {
            var a = line.segment().a();
            var b = line.segment().b();
            double dx = b.x() - a.x();
            double dy = b.y() - a.y();
            double length = Math.hypot(dx, dy);
            if (length == 0) {
                continue;
            }
            // Reserve space outside the core for antialiasing and a soft edge on primary paths.
            float extent = line.width() * 0.5f + (line.width() >= 2 ? 3 : 1);
            double ox = -dy * extent / length;
            double oy = dx * extent / length;
            vertex(vertices, view, a, -ox, -oy, -extent, line);
            vertex(vertices, view, a, ox, oy, extent, line);
            vertex(vertices, view, b, ox, oy, extent, line);
            vertex(vertices, view, b, -ox, -oy, -extent, line);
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

    private static void vertex(BufferBuilder vertices, OrbitalMapViewport view, OrbitalMapViewport.Point point,
                               double x, double y, float offset, Stroke line) {
        float clipX = (float) (2 * (point.x() + x) / view.width() - 1);
        float clipY = (float) (1 - 2 * (point.y() + y) / view.height());
        float clipZ = (float) (2 * (view.depthOffset() - view.depthScale() / point.z()) - 1);
        vertices.addVertex(clipX, clipY, clipZ).setUv(offset, line.width() * 0.5f).setColor(line.color());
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

    record PixelRect(int left, int top, int width, int height) {}

    record Globe(CelestialBody body, OrbitalMapViewport.Sphere sphere, Vec3 prime, Vec3 light) {
        ResourceLocation id() {
            return body.id();
        }
    }

    record Stroke(OrbitalMapViewport.Segment segment, int color, float width) {}
}
