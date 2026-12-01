package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.FastColor;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.TextureAtlasStitchedEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class LoadedSurface {
    private static final long EMPTY = Long.MIN_VALUE;
    private static final int SIDE = SurfaceWindow.SIDE;
    private static final int TILE_SIDE = SurfaceWindow.CHUNKS;
    private static final long FADE_MILLIS = 500;
    private static final Map<ResourceLocation, LoadedSurface> surfaces = new HashMap<>();
    private static final Map<BlockState, Swatch> swatches = new IdentityHashMap<>();
    private static final Map<TextureAtlasSprite, Integer> colors = new IdentityHashMap<>();
    private static final RandomSource random = RandomSource.create(0);
    private static ClientLevel level;
    private static ClientLevel descent;

    private final long[] owners = new long[TILE_SIDE * TILE_SIDE];
    private final long[] fadeFrom = new long[owners.length];
    private final BitSet dirty = new BitSet(owners.length);
    private final BitSet fading = new BitSet(owners.length);
    private final NativeImage pixels = new NativeImage(SIDE, SIDE, true);
    private NativeImage fadePixels;
    private SurfaceWindow window;
    private int texture;
    private int fadeTexture;

    private LoadedSurface() {
        Arrays.fill(owners, EMPTY);
    }

    static void beginDescent(ClientLevel world) {
        descent = world;
    }

    @SubscribeEvent
    public static void load(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ClientLevel world && event.getChunk() instanceof LevelChunk chunk
                && world == Minecraft.getInstance().level) {
            var surface = locate(world);
            var pos = chunk.getPos();
            if (surface != null && surface.window.contains(pos.x, pos.z)) surface.sample(chunk);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var world = Minecraft.getInstance().level;
        if (world != null) locate(world);
    }

    private static @Nullable LoadedSurface locate(ClientLevel world) {
        var game = Minecraft.getInstance();
        var dimension = world.dimension().location();
        if (game.player == null || game.player.level() != world
                || PlanetFlightProperties.clientIn(dimension) == null) return null;
        var camera = game.gameRenderer.getMainCamera();
        var pos = camera.isInitialized() && camera.getEntity().level() == world
                ? camera.getBlockPosition() : game.player.blockPosition();
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        var surface = surfaces.computeIfAbsent(dimension, ignored -> new LoadedSurface());
        var previous = world == level ? surface.window : null;
        level = world;
        if (previous == null || previous.chunkX() != cx || previous.chunkZ() != cz) {
            surface.moveWindow(world, previous, cx, cz);
        }
        return surface;
    }

    private void moveWindow(ClientLevel world, @Nullable SurfaceWindow previous, int cx, int cz) {
        window = new SurfaceWindow(cx, cz);
        for (int i = 0; i < owners.length; i++) {
            long owner = owners[i];
            if (owner != EMPTY && !window.contains(ChunkPos.getX(owner), ChunkPos.getZ(owner))) {
                owners[i] = EMPTY;
                fading.clear(i);
                pixels.fillRect(i % SurfaceWindow.CHUNKS * 16, i / SurfaceWindow.CHUNKS * 16, 16, 16, 0);
                dirty.set(i);
            }
        }
        // The client's packet cache has a margin. A chunk can enter the window without a new load event.
        for (int z = cz - SurfaceWindow.RADIUS; z <= cz + SurfaceWindow.RADIUS; z++) {
            for (int x = cx - SurfaceWindow.RADIUS; x <= cx + SurfaceWindow.RADIUS; x++) {
                if (previous != null && previous.contains(x, z)) continue;
                var chunk = world.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
                if (chunk != null) sample(chunk);
            }
        }
    }

    private void sample(LevelChunk chunk) {
        var pos = chunk.getPos();
        int tile = SurfaceWindow.tile(pos.x, pos.z);
        if (owners[tile] != pos.toLong()) {
            if (chunk.getLevel() == descent) {
                fadeFrom[tile] = Util.getMillis();
                fading.set(tile);
            } else {
                fading.clear(tile);
            }
        }
        owners[tile] = pos.toLong();
        var cursor = new BlockPos.MutableBlockPos();
        for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
            for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) {
                column(chunk, x, z, cursor);
            }
        }
        dirty.set(tile);
    }

    public static void blockChanged(ClientLevel world, BlockPos pos) {
        if (world != level) return;
        var surface = surfaces.get(world.dimension().location());
        int x = pos.getX(), z = pos.getZ();
        int tile = SurfaceWindow.tile(x >> 4, z >> 4);
        if (surface.owners[tile] != ChunkPos.asLong(x >> 4, z >> 4)) return;
        var chunk = world.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
        if (chunk != null && pos.getY() >= chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z)) {
            surface.column(chunk, x, z, new BlockPos.MutableBlockPos());
            surface.dirty.set(tile);
        }
    }

    private void column(LevelChunk chunk, int x, int z, BlockPos.MutableBlockPos pos) {
        int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        int color = 0;
        if (y >= level.getMinBuildHeight()) {
            pos.set(x, y, z);
            var state = chunk.getBlockState(pos);
            boolean water = state.getBlock() instanceof LiquidBlock && state.getFluidState().is(FluidTags.WATER);
            var swatch = swatches.computeIfAbsent(state, LoadedSurface::swatch);
            int tint = water ? BiomeColors.getAverageWaterColor(level, pos) : swatch.tintIndex < 0 ? -1
                    : Minecraft.getInstance().getBlockColors().getColor(state, level, pos, swatch.tintIndex);
            int rgb = FastColor.ARGB32.multiply(swatch.rgb, tint);
            color = FastColor.ABGR32.color(water ? 255 : 128, rgb & 255, (rgb >>> 8) & 255, (rgb >>> 16) & 255);
        }
        pixels.setPixelRGBA(SurfaceWindow.texel(x), SurfaceWindow.texel(z), color);
    }

    private static Swatch swatch(BlockState state) {
        var game = Minecraft.getInstance();
        if (state.is(Blocks.WATER)) {
            var sprite = game.getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS)
                    .getSprite(ResourceLocation.withDefaultNamespace("block/water_still"));
            return new Swatch(colors.computeIfAbsent(sprite, LoadedSurface::average), -1);
        }
        var model = game.getBlockRenderer().getBlockModel(state);
        random.setSeed(42);
        var faces = model.getQuads(state, Direction.UP, random, ModelData.EMPTY, null);
        var face = faces.isEmpty() ? null : faces.getFirst();
        var sprite = face == null ? model.getParticleIcon(ModelData.EMPTY) : face.getSprite();
        return new Swatch(colors.computeIfAbsent(sprite, LoadedSurface::average), face == null ? -1 : face.getTintIndex());
    }

    private record Swatch(int rgb, int tintIndex) {}

    private static int average(TextureAtlasSprite sprite) {
        long alpha = 0, red = 0, green = 0, blue = 0;
        for (int y = 0; y < sprite.contents().height(); y++) {
            for (int x = 0; x < sprite.contents().width(); x++) {
                int pixel = sprite.getPixelRGBA(0, x, y);
                int a = FastColor.ABGR32.alpha(pixel);
                alpha += a;
                red += a * FastColor.ABGR32.red(pixel);
                green += a * FastColor.ABGR32.green(pixel);
                blue += a * FastColor.ABGR32.blue(pixel);
            }
        }
        return alpha == 0 ? 0 : FastColor.ARGB32.color(255, (int) (red / alpha), (int) (green / alpha), (int) (blue / alpha));
    }

    static void bind(ShaderInstance shader, ResourceLocation dimension, double circumference, float opacity) {
        var surface = surfaces.get(dimension);
        if (surface != null && opacity > 0) {
            surface.bind(shader, circumference, opacity);
        }
    }

    private void bind(ShaderInstance shader, double circumference, float opacity) {
        if (texture == 0 || !dirty.isEmpty()) {
            if (texture == 0) {
                texture = TextureUtil.generateTextureId();
                TextureUtil.prepareImage(texture, 4, SIDE, SIDE);
                pixels.upload(0, 0, 0, 0, 0, SIDE, SIDE, true, false);
            } else {
                GlStateManager._bindTexture(texture);
                for (int tile = dirty.nextSetBit(0); tile >= 0; tile = dirty.nextSetBit(tile + 1)) {
                    int x = tile % SurfaceWindow.CHUNKS * 16, z = tile / SurfaceWindow.CHUNKS * 16;
                    pixels.upload(0, x, z, x, z, 16, 16, true, false);
                }
            }
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            dirty.clear();
        }
        shader.setSampler("LoadedSurface", texture);
        shader.safeGetUniform("SurfaceCircumference").set((float) circumference);
        shader.safeGetUniform("OverlayCenter").set(window.longitudeCenter(circumference), (float) window.centerZ(),
                (float) SurfaceWindow.texel(window.centerX()), (float) SurfaceWindow.texel(window.centerZ()));
        shader.safeGetUniform("SurfaceOverlayOpacity").set(opacity);
        if (!fading.isEmpty()) {
            bindFades(shader);
        }
    }

    private void bindFades(ShaderInstance shader) {
        if (fadeTexture == 0) {
            fadeTexture = TextureUtil.generateTextureId();
            TextureUtil.prepareImage(fadeTexture, 0, TILE_SIDE, TILE_SIDE);
            fadePixels = new NativeImage(TILE_SIDE, TILE_SIDE, false);
        }
        fadePixels.fillRect(0, 0, TILE_SIDE, TILE_SIDE, -1);
        long now = Util.getMillis();
        for (int tile = fading.nextSetBit(0); tile >= 0; tile = fading.nextSetBit(tile + 1)) {
            long elapsed = now - fadeFrom[tile];
            if (elapsed >= FADE_MILLIS) {
                fading.clear(tile);
            } else {
                int fade = (int) (255 * elapsed / FADE_MILLIS);
                fadePixels.setPixelRGBA(tile % TILE_SIDE, tile / TILE_SIDE, 0xFF000000 | fade);
            }
        }
        GlStateManager._bindTexture(fadeTexture);
        fadePixels.upload(0, 0, 0, 0, 0, TILE_SIDE, TILE_SIDE, false, false);
        shader.setSampler("LoadedSurfaceFade", fadeTexture);
        shader.safeGetUniform("SurfaceTileFading").set(1);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == level) level = null;
        if (event.getLevel() == descent) descent = null;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        descent = null;
        clear();
    }

    @SubscribeEvent
    public static void restitch(TextureAtlasStitchedEvent event) {
        if (event.getAtlas().location().equals(TextureAtlas.LOCATION_BLOCKS)) clear();
    }

    private static void clear() {
        surfaces.values().forEach(LoadedSurface::close);
        surfaces.clear();
        level = null;
        swatches.clear();
        colors.clear();
    }

    private void close() {
        if (texture != 0) TextureUtil.releaseTextureId(texture);
        pixels.close();
        if (fadeTexture != 0) TextureUtil.releaseTextureId(fadeTexture);
        if (fadePixels != null) fadePixels.close();
    }
}
