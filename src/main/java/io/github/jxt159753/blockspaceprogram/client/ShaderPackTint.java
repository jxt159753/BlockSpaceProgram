package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import java.io.IOException;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class ShaderPackTint {
    private static final double SMOOTHING_SECONDS = 0.35;
    private static final int MIN_FIT_SAMPLES = 16;
    private static Supplier<?> packLookup = () -> null;
    private static ShaderInstance momentsShader;
    private static ShaderInstance compositeShader;
    private static TextureTarget vanillaSky;
    private static GpuMoments gpu;
    private static ClientLevel level;
    private static Object pack;
    private static int width;
    private static int height;
    private static boolean sampledDistant;
    private static int generation;
    private static long frame;
    private static long lastSampleFrame = -2;
    private static long lastSampleTime;
    private static ColorFit fit;
    private static double coverage;

    private ShaderPackTint() {}

    public static void setPackLookup(Supplier<?> lookup) {
        packLookup = lookup;
    }

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) throws IOException {
        var moments = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "shader_pack_tint_moments");
        var composite = ResourceLocation.fromNamespaceAndPath(BlockSpaceProgram.MOD_ID, "shader_pack_tint_composite");
        event.registerShader(new ShaderInstance(event.getResourceProvider(), moments, DefaultVertexFormat.POSITION), loaded -> {
            release();
            momentsShader = loaded;
        });
        event.registerShader(new ShaderInstance(event.getResourceProvider(), composite, DefaultVertexFormat.POSITION),
                loaded -> compositeShader = loaded);
    }

    @SubscribeEvent
    public static void beginFrame(RenderFrameEvent.Pre event) {
        frame++;
        if (level == null) return;
        var game = Minecraft.getInstance();
        var scene = game.getMainRenderTarget();
        if (game.level != level || scene.width != width || scene.height != height
                || !BlockSpaceProgram.isIrisShaderPackInUse() || packLookup.get() != pack
                || PlanetSkyClient.appearance(level.dimension().location()).shaderPackTint() == 0) {
            release();
            // Destroying the offscreen target unbinds the framebuffer Minecraft bound before this event.
            scene.bindWrite(true);
        }
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        release();
    }

    @SubscribeEvent
    public static void close(GameShuttingDownEvent event) {
        release();
    }

    private static void release() {
        if (gpu != null) {
            gpu.close();
            gpu = null;
        }
        if (vanillaSky != null) {
            vanillaSky.destroyBuffers();
            vanillaSky = null;
        }
        level = null;
        pack = null;
        resetFit();
    }

    private static void resetFit() {
        generation++;
        fit = null;
        coverage = 0;
        lastSampleTime = 0;
    }

    private static void rememberContext(RenderTarget scene) {
        level = Minecraft.getInstance().level;
        pack = packLookup.get();
        width = scene.width;
        height = scene.height;
    }

    static boolean available() {
        return momentsShader != null && compositeShader != null && BlockSpaceProgram.isIrisShaderPackInUse();
    }

    static void bindVanillaLayer(RenderTarget scene) {
        if (vanillaSky == null) {
            rememberContext(scene);
            vanillaSky = new TextureTarget(scene.width, scene.height, false, Minecraft.ON_OSX);
        }
        vanillaSky.bindWrite(true);
        RenderSystem.disableDepthTest();
        RenderSystem.disableBlend();
    }

    /** Draw the sampled sky at far depth. The caller restores the framebuffer and depth state. */
    static void composeVanilla(RenderTarget scene, Matrix4f clipToWorld, float horizonY, float setting) {
        RenderSystem.disableBlend();
        float strength = setting * sample(scene, vanillaSky, clipToWorld, horizonY, null, 0);
        scene.bindWrite(true);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        GL11.glDepthRange(1, 1);
        compositeShader.setSampler("SkyLayer", vanillaSky.getColorTextureId());
        compositeShader.safeGetUniform("HorizonY").set(horizonY);
        setTint(compositeShader, clipToWorld, strength);
        draw(compositeShader);
    }

    /** Sample the resolved layer and set the DH compositor's tint before it writes to the scene. */
    public static void prepareDistant(RenderLevelStageEvent event, RenderTarget scene, TextureTarget sky,
                                      ShaderInstance composite, float horizonY, float opacity, DistantDepth depth) {
        composite.safeGetUniform("TintStrength").set(0.0F);
        if (!available() || opacity >= 1) return;
        var dimension = Minecraft.getInstance().level.dimension().location();
        float setting = PlanetSkyClient.appearance(dimension).shaderPackTint();
        if (setting == 0) return;
        var clipToWorld = new Matrix4f(event.getModelViewMatrix()).invert()
                .mul(new Matrix4f(event.getProjectionMatrix()).invert());
        float strength = setting * sample(scene, sky, clipToWorld, horizonY, depth, opacity);
        setTint(composite, clipToWorld, strength);
    }

    private static float sample(RenderTarget scene, TextureTarget sky, Matrix4f clipToWorld, float horizonY,
                                @Nullable DistantDepth distant, float opacity) {
        boolean hasDistant = distant != null;
        if (sampledDistant != hasDistant || lastSampleFrame < frame - 1) resetFit();
        sampledDistant = hasDistant;
        lastSampleFrame = frame;

        if (gpu == null) {
            rememberContext(scene);
            gpu = new GpuMoments();
        }
        var sample = gpu.poll(generation);
        if (sample != null) updateFit(sample, hasDistant);
        if (gpu.canSubmit()) {
            submit(scene, sky, clipToWorld, horizonY, distant);
        }
        if (fit == null || coverage == 0) return 0;
        return hasDistant ? 1 - opacity : ColorFit.strength(coverage);
    }

    private static void updateFit(GpuMoments.Sample sample, boolean hasDistant) {
        double[] sums = sample.sums();
        double elapsed = (sample.sampledAt() - lastSampleTime) * 1e-9;
        double alpha = ColorFit.smoothing(elapsed, SMOOTHING_SECONDS);
        int count = (int) sums[15];
        double terrainSamples = hasDistant ? count : sums[16];
        double rawCoverage = count == 0 ? 0 : terrainSamples / GpuMoments.SAMPLE_COUNT;
        coverage = fit == null || rawCoverage == 0 ? rawCoverage : coverage + alpha * (rawCoverage - coverage);
        if (count >= MIN_FIT_SAMPLES) {
            var estimate = ColorFit.solve(sums);
            fit = fit == null ? estimate : fit.lerp(estimate, alpha);
        }
        lastSampleTime = sample.sampledAt();
    }

    private static void submit(RenderTarget scene, TextureTarget sky, Matrix4f clipToWorld, float horizonY,
                               @Nullable DistantDepth distant) {
        long now = System.nanoTime();
        gpu.bind();
        momentsShader.setSampler("WorldDepth", scene.getDepthTextureId());
        momentsShader.setSampler("SceneColor", scene.getColorTextureId());
        momentsShader.setSampler("SkyLayer", sky.getColorTextureId());
        momentsShader.setSampler("DistantDepth", distant == null ? scene.getDepthTextureId() : distant.texture());
        momentsShader.safeGetUniform("ClipToWorld").set(clipToWorld);
        momentsShader.safeGetUniform("HorizonY").set(horizonY);
        momentsShader.safeGetUniform("HasDistantDepth").set(distant == null ? 0 : 1);
        if (distant != null) {
            momentsShader.safeGetUniform("DistantClipToWorld").set(distant.clipToWorld());
            momentsShader.safeGetUniform("DistantDepthRange").set(distant.depthMin(), distant.farDepth());
        }
        draw(momentsShader);
        gpu.submit(generation, now);
    }

    private static void setTint(ShaderInstance shader, Matrix4f clipToWorld, float strength) {
        shader.safeGetUniform("TintStrength").set(strength);
        if (strength == 0) return;
        shader.safeGetUniform("TintClipToWorld").set(clipToWorld);
        shader.safeGetUniform("TintGain").set(fit.red().gain(), fit.green().gain(), fit.blue().gain());
        shader.safeGetUniform("TintOffset").set(fit.red().offset(), fit.green().offset(), fit.blue().offset());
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

    public record DistantDepth(int texture, Matrix4f clipToWorld, float depthMin, float farDepth) {}
}
