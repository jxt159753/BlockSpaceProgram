package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.platform.GlStateManager;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties.Appearance;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffExperiment;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.TextureAtlasStitchedEvent;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class HandoffSurface {
    private static final long FADE_NS = 500_000_000L;
    private static final Map<ResourceLocation, Overlay> retained = new HashMap<>();
    private static @Nullable Overlay bound;
    private static @Nullable TileFades descent;

    private HandoffSurface() {}

    public static void bound(ResourceLocation dimension, int texture, double circumference, float x, float z,
            float u, float v) {
        if (!HandoffExperiment.LIVE) {
            return;
        }
        bound = new Overlay(dimension, texture, (float) circumference, x, z, u, v);
    }

    public static boolean retain(ResourceLocation dimension, int texture) {
        if (bound == null || bound.texture() != texture || !bound.dimension().equals(dimension)
                || !LiveHandoff.retainsSurface(dimension)) {
            return false;
        }
        var previous = retained.put(dimension, bound);
        if (previous != null) {
            TextureUtil.releaseTextureId(previous.texture());
        }
        bound = null;
        endDescent();
        HandoffClientTrace.note("surface_retained");
        return true;
    }

    public static void beginDescent(ResourceLocation dimension) {
        endDescent();
        descent = new TileFades(dimension);
        var previous = retained.remove(dimension);
        if (previous != null) {
            TextureUtil.releaseTextureId(previous.texture());
        }
    }

    public static void chunkSampled(ResourceLocation dimension, ChunkPos pos) {
        if (descent != null && dimension.equals(descent.dimension)) {
            descent.sample(pos);
        }
    }

    public static void endDescent() {
        if (descent != null) {
            descent.close();
            descent = null;
        }
    }

    public static void draw(ShaderInstance shader, ResourceLocation dimension, Appearance appearance) {
        if (!HandoffExperiment.LIVE) {
            return;
        }
        float weight = 1;
        shader.safeGetUniform("LoadedSurfaceFades").set(0);
        shader.setSampler("LoadedSurfaceAge", null);
        var game = Minecraft.getInstance();
        var level = game.level;
        if (level != null && level.dimension().equals(BlockSpaceProgram.ORBITAL_SPACE)) {
            var overlay = retained.get(dimension);
            var view = PlanetSkyClient.orbitalViewIn(level);
            if (overlay != null && view != null && ClientOrbitalState.hasClock()) {
                var camera = game.gameRenderer.getMainCamera();
                double seconds = ClientOrbitalState.orbitSeconds(camera.getPartialTickTime());
                var system = ClientOrbitalState.system();
                var eye = PlanetSkyProjection.inOrbit(system, view, camera.getPosition(), seconds);
                var body = system.findBody(dimension);
                if (eye != null && body != null) {
                    double altitude = eye.position().distanceTo(system.bodyState(dimension, seconds).position()) - body.radius();
                    var map = appearance.surfaceMap();
                    weight = 1 - SurfaceMapBlend.proceduralWeight(altitude, map.blendStart(), map.blendEnd());
                    if (weight > 0) {
                        overlay.bind(shader);
                        HandoffClientTrace.note("orbit_surface");
                    } else {
                        retained.remove(dimension);
                        TextureUtil.releaseTextureId(overlay.texture());
                    }
                }
            }
        } else if (descent != null && dimension.equals(descent.dimension)) {
            descent.bind(shader);
        }
        shader.safeGetUniform("LoadedSurfaceWeight").set(weight);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    @SubscribeEvent
    public static void restitch(TextureAtlasStitchedEvent event) {
        if (event.getAtlas().location().equals(TextureAtlas.LOCATION_BLOCKS)) {
            clear();
        }
    }

    private static void clear() {
        retained.values().forEach(overlay -> TextureUtil.releaseTextureId(overlay.texture()));
        retained.clear();
        bound = null;
        endDescent();
    }

    private record Overlay(ResourceLocation dimension, int texture, float circumference, float x, float z, float u, float v) {
        void bind(ShaderInstance shader) {
            shader.setSampler("LoadedSurface", texture);
            shader.safeGetUniform("SurfaceCircumference").set(circumference);
            shader.safeGetUniform("OverlayCenter").set(x, z, u, v);
        }
    }

    private static final class TileFades implements AutoCloseable {
        private static final int SIDE = SurfaceWindow.CHUNKS;
        private final ResourceLocation dimension;
        private final long[] owners = new long[SIDE * SIDE];
        private final long[] appeared = new long[owners.length];
        private final NativeImage image = new NativeImage(SIDE, SIDE, true);
        private final int texture = TextureUtil.generateTextureId();
        private boolean needsUpload = true;

        private TileFades(ResourceLocation dimension) {
            this.dimension = dimension;
            TextureUtil.prepareImage(texture, 0, SIDE, SIDE);
        }

        void sample(ChunkPos pos) {
            int tile = SurfaceWindow.tile(pos.x, pos.z);
            long owner = pos.toLong();
            if (appeared[tile] == 0 || owners[tile] != owner) {
                owners[tile] = owner;
                appeared[tile] = System.nanoTime();
                needsUpload = true;
                HandoffClientTrace.note("surface_fade_start");
            }
        }

        void bind(ShaderInstance shader) {
            if (needsUpload) {
                long now = System.nanoTime();
                needsUpload = false;
                for (int tile = 0; tile < owners.length; tile++) {
                    long start = appeared[tile];
                    long age = now - start;
                    int color = start == 0 ? 0 : (int) Math.min(255, 255 * age / FADE_NS);
                    needsUpload |= start != 0 && age < FADE_NS;
                    image.setPixelRGBA(tile % SIDE, tile / SIDE, 0xFF000000 | color);
                }
                GlStateManager._bindTexture(texture);
                image.upload(0, 0, 0, false);
            }
            shader.setSampler("LoadedSurfaceAge", texture);
            shader.safeGetUniform("LoadedSurfaceFades").set(1);
        }

        @Override
        public void close() {
            image.close();
            TextureUtil.releaseTextureId(texture);
        }
    }
}
