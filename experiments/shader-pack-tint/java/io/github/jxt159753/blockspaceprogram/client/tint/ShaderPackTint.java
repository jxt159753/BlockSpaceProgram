package io.github.jxt159753.blockspaceprogram.client.tint;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import io.github.jxt159753.blockspaceprogram.client.ClientOrbitalState;
import io.github.jxt159753.blockspaceprogram.client.PlanetSkyClient;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class ShaderPackTint {
    private static ShaderInstance momentsShader;
    private static ShaderInstance compositeShader;
    private static TextureTarget vanillaSky;
    private static TextureTarget tintedSky;
    private static GpuMoments gpu;
    private static ClientLevel level;
    private static boolean hadDistantTerrain;
    private static int generation;
    private static long frame;
    private static long lastFrame = -2;
    private static long lastSampleTime;
    private static ColorFit fit;
    private static double coverage;
    private static Diagnostics diagnostics;

    private ShaderPackTint() {}

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) throws IOException {
        var moments = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "shader_pack_tint_moments");
        var composite = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "shader_pack_tint_composite");
        event.registerShader(new ShaderInstance(event.getResourceProvider(), moments, DefaultVertexFormat.POSITION),
                loaded -> momentsShader = loaded);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), composite, DefaultVertexFormat.POSITION),
                loaded -> compositeShader = loaded);
        lastFrame = -2;
    }

    @SubscribeEvent
    public static void frameStart(RenderFrameEvent.Pre event) {
        frame++;
    }

    @SubscribeEvent
    public static void close(GameShuttingDownEvent event) {
        if (gpu != null) gpu.close();
        if (vanillaSky != null) vanillaSky.destroyBuffers();
        if (tintedSky != null) tintedSky.destroyBuffers();
    }

    public static boolean active() {
        return BlockSpaceProgram.isIrisShaderPackInUse() && momentsShader != null && compositeShader != null
                && Boolean.parseBoolean(System.getProperty("bsp.shaderPackTint", "true"));
    }

    public static boolean composeVanilla(RenderLevelStageEvent event) {
        if (!active() || event.getCamera().getFluidInCamera() != FogType.NONE) return false;
        var game = Minecraft.getInstance();
        var currentLevel = game.level;
        if (currentLevel == null || currentLevel.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) return false;
        var dimension = currentLevel.dimension().location();
        var planet = PlanetFlightProperties.clientIn(dimension);
        if (planet == null) return false;
        var body = ClientOrbitalState.system().findBody(dimension);
        double radius = body == null ? planet.radius() : body.radius();
        double altitude = Math.max(0, event.getCamera().getPosition().y - planet.seaLevel());
        double ratio = radius / (radius + altitude);
        float horizonY = (float) -Math.sqrt(1 - ratio * ratio);
        Matrix4f clipToWorld = clipToWorld(event);
        var scene = game.getMainRenderTarget();

        vanillaSky = target(vanillaSky, scene);
        vanillaSky.bindWrite(true);
        RenderSystem.disableDepthTest();
        RenderSystem.disableBlend();
        float strength;
        try {
            if (!PlanetSkyClient.renderPostSky(event, false)) return false;
            strength = sample(scene, vanillaSky, clipToWorld, horizonY, null, 0);
        } finally {
            scene.bindWrite(true);
            RenderSystem.enableDepthTest();
        }
        if (strength == 0) return false;

        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        GL11.glDepthRange(1, 1);
        try {
            composite(vanillaSky, clipToWorld, horizonY, strength);
        } finally {
            GL11.glDepthRange(0, 1);
            RenderSystem.depthMask(true);
        }
        return true;
    }

    public static int tintDistant(RenderLevelStageEvent event, TextureTarget sky, float opacity, float horizonY,
                                  DistantDepth distantDepth) {
        if (!active() || horizonY >= 1 || opacity >= 1) return sky.getColorTextureId();
        var scene = Minecraft.getInstance().getMainRenderTarget();
        Matrix4f clipToWorld = clipToWorld(event);
        RenderSystem.disableDepthTest();
        RenderSystem.disableBlend();
        try {
            float strength = sample(scene, sky, clipToWorld, horizonY, distantDepth, opacity);
            if (strength == 0) return sky.getColorTextureId();
            tintedSky = target(tintedSky, scene);
            tintedSky.bindWrite(true);
            composite(sky, clipToWorld, horizonY, strength);
            return tintedSky.getColorTextureId();
        } finally {
            scene.bindWrite(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableBlend();
        }
    }

    private static float sample(RenderTarget scene, TextureTarget sky, Matrix4f clipToWorld, float horizonY,
                                @Nullable DistantDepth distant, float opacity) {
        boolean hasDistant = distant != null;
        long now = System.nanoTime();
        if (level != Minecraft.getInstance().level || hadDistantTerrain != hasDistant || frame > lastFrame + 1) {
            level = Minecraft.getInstance().level;
            hadDistantTerrain = hasDistant;
            fit = null;
            coverage = 0;
            diagnostics = null;
            generation++;
        }
        lastFrame = frame;
        if (gpu == null) gpu = new GpuMoments();
        var sample = gpu.poll(generation);
        ColorFit estimate = null;
        if (sample != null) {
            var sums = sample.sums();
            double elapsed = (sample.sampledAt() - lastSampleTime) * 1e-9;
            double smoothing = ColorFit.smoothing(elapsed, smoothingSeconds());
            double rawCoverage = sums[16] / GpuMoments.SAMPLE_COUNT;
            coverage = fit == null || rawCoverage == 0 ? rawCoverage : coverage + smoothing * (rawCoverage - coverage);
            int samples = (int) sums[15];
            estimate = samples < 16 ? null : ColorFit.solve(sums);
            if (estimate != null) fit = fit == null ? estimate : fit.lerp(estimate, smoothing);
            lastSampleTime = sample.sampledAt();
        }

        float strength = fit == null ? 0 : hasDistant ? 1 - opacity : ColorFit.strength(coverage);
        if (sample != null) {
            diagnostics = new Diagnostics(frame, (int) sample.sums()[15], sample.sums()[16] / GpuMoments.SAMPLE_COUNT,
                    strength, estimate, sample.cpuReadNanos(), sample.latencyNanos());
        }
        if (gpu.canSubmit()) {
            gpu.bind();
            momentsShader.setSampler("WorldDepth", scene.getDepthTextureId());
            momentsShader.setSampler("SceneColor", scene.getColorTextureId());
            momentsShader.setSampler("SkyLayer", sky.getColorTextureId());
            momentsShader.setSampler("DistantDepth", hasDistant ? distant.texture : scene.getDepthTextureId());
            momentsShader.safeGetUniform("ClipToWorld").set(clipToWorld);
            momentsShader.safeGetUniform("HorizonY").set(horizonY);
            momentsShader.safeGetUniform("HasDistantDepth").set(hasDistant ? 1 : 0);
            if (hasDistant) {
                momentsShader.safeGetUniform("DistantClipToWorld").set(distant.clipToWorld);
                momentsShader.safeGetUniform("DistantDepthRange").set(distant.depthMin, distant.farDepth);
            }
            draw(momentsShader);
            gpu.submit(generation, now);
        }
        return strength;
    }

    private static void composite(TextureTarget sky, Matrix4f clipToWorld, float horizonY, float strength) {
        ColorFit tone = fit == null ? ColorFit.IDENTITY : fit;
        compositeShader.setSampler("SkyLayer", sky.getColorTextureId());
        compositeShader.safeGetUniform("ClipToWorld").set(clipToWorld);
        compositeShader.safeGetUniform("HorizonY").set(horizonY);
        compositeShader.safeGetUniform("Gain").set(tone.red().gain(), tone.green().gain(), tone.blue().gain());
        compositeShader.safeGetUniform("Offset").set(tone.red().offset(), tone.green().offset(), tone.blue().offset());
        compositeShader.safeGetUniform("Strength").set(strength);
        draw(compositeShader);
    }

    private static TextureTarget target(@Nullable TextureTarget existing, RenderTarget scene) {
        if (existing == null) return new TextureTarget(scene.width, scene.height, false, Minecraft.ON_OSX);
        if (existing.width != scene.width || existing.height != scene.height) {
            existing.resize(scene.width, scene.height, Minecraft.ON_OSX);
        }
        return existing;
    }

    private static Matrix4f clipToWorld(RenderLevelStageEvent event) {
        return new Matrix4f(event.getModelViewMatrix()).invert().mul(new Matrix4f(event.getProjectionMatrix()).invert());
    }

    private static void draw(ShaderInstance shader) {
        RenderSystem.setShader(() -> shader);
        var quad = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        quad.addVertex(-1, -1, 0);
        quad.addVertex(1, -1, 0);
        quad.addVertex(1, 1, 0);
        quad.addVertex(-1, 1, 0);
        BufferUploader.drawWithShader(quad.buildOrThrow());
    }

    private static double smoothingSeconds() {
        try {
            double value = Double.parseDouble(System.getProperty("bsp.shaderPackTint.smoothingSeconds", "0.35"));
            return Double.isFinite(value) && value > 0 ? value : 0.35;
        } catch (NumberFormatException ignored) {
            return 0.35;
        }
    }

    @Nullable
    public static Diagnostics diagnostics() {
        return diagnostics;
    }

    public record DistantDepth(int texture, Matrix4f clipToWorld, float depthMin, float farDepth) {}

    public record Diagnostics(long frame, int samples, double vanillaCoverage, float strength, @Nullable ColorFit estimate,
                              long cpuReadNanos, long latencyNanos) {}
}
