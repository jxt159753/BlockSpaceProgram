package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.PlanetFlightProperties;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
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
import net.neoforged.neoforge.client.event.RenderFrameEvent;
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
    private static final int LAST_MIP = 4;
    private static final int MAX_TILES_PER_FRAME = 8;
    private static final long SAMPLE_BUDGET_NANOS = 2_000_000;
    private static final int BULK_UPLOAD_TILES = 32;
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
    private final LongLinkedOpenHashSet pending = new LongLinkedOpenHashSet();
    private final NativeImage[] images = new NativeImage[LAST_MIP + 1];
    private NativeImage fadePixels;
    private SurfaceWindow window;
    private int texture;
    private int fadeTexture;

    private LoadedSurface() {
        Arrays.fill(owners, EMPTY);
        for (int mip = 0; mip <= LAST_MIP; mip++) {
            images[mip] = new NativeImage(SIDE >> mip, SIDE >> mip, mip == 0);
        }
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
            if (surface != null && surface.window.contains(pos.x, pos.z)) {
                surface.pending.add(pos.toLong());
            }
        }
    }

    @SubscribeEvent
    public static void sampleFrame(RenderFrameEvent.Pre event) {
        var world = Minecraft.getInstance().level;
        var surface = world == null ? null : locate(world);
        if (surface != null) {
            surface.samplePending(world);
        }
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
        if (previous == null) {
            surface.pending.clear();
        }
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
                images[0].fillRect(i % TILE_SIDE * 16, i / TILE_SIDE * 16, 16, 16, 0);
                dirty.set(i);
            }
        }
        // The client's packet cache has a margin. A chunk can enter the window without a new load event.
        for (int z = cz - SurfaceWindow.RADIUS; z <= cz + SurfaceWindow.RADIUS; z++) {
            for (int x = cx - SurfaceWindow.RADIUS; x <= cx + SurfaceWindow.RADIUS; x++) {
                if (previous != null && previous.contains(x, z)) continue;
                var chunk = world.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
                if (chunk != null) {
                    pending.add(chunk.getPos().toLong());
                }
            }
        }
    }

    private void samplePending(ClientLevel world) {
        long deadline = System.nanoTime() + SAMPLE_BUDGET_NANOS;
        int sampled = 0;
        while (!pending.isEmpty() && sampled < MAX_TILES_PER_FRAME && System.nanoTime() < deadline) {
            long position = pending.removeFirstLong();
            int x = ChunkPos.getX(position);
            int z = ChunkPos.getZ(position);
            if (!window.contains(x, z)) {
                continue;
            }
            var chunk = world.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
            if (chunk != null) {
                sample(chunk);
                sampled++;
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
        images[0].setPixelRGBA(SurfaceWindow.texel(x), SurfaceWindow.texel(z), color);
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
            boolean allocate = texture == 0;
            if (allocate) {
                texture = TextureUtil.generateTextureId();
                TextureUtil.prepareImage(texture, LAST_MIP, SIDE, SIDE);
            }
            GlStateManager._bindTexture(texture);
            if (allocate || dirty.cardinality() > BULK_UPLOAD_TILES) {
                // Large window moves invalidate enough of the image for a single full upload.
                images[0].upload(0, 0, 0, 0, 0, SIDE, SIDE, true, false);
                GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
            } else {
                for (int tile = dirty.nextSetBit(0); tile >= 0;) {
                    int column = tile % TILE_SIDE;
                    int end = Math.min(dirty.nextClearBit(tile), tile + TILE_SIDE - column);
                    uploadTiles(column * 16, tile / TILE_SIDE * 16, (end - tile) * 16);
                    tile = dirty.nextSetBit(end);
                }
            }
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

    private void uploadTiles(int x, int z, int width) {
        // The 16x16 tiles stay aligned through level 4. Each reduced texel uses pixels from one tile.
        images[0].upload(0, x, z, x, z, width, 16, true, false);
        for (int mip = 1; mip <= LAST_MIP; mip++) {
            var finer = images[mip - 1];
            var image = images[mip];
            int left = x >> mip;
            int top = z >> mip;
            int reducedWidth = width >> mip;
            int height = 16 >> mip;
            for (int row = top; row < top + height; row++) {
                for (int column = left; column < left + reducedWidth; column++) {
                    int fineX = column * 2;
                    int fineZ = row * 2;
                    image.setPixelRGBA(column, row, SurfaceMapMipmaps.averageBytes(finer.getPixelRGBA(fineX, fineZ),
                            finer.getPixelRGBA(fineX + 1, fineZ), finer.getPixelRGBA(fineX, fineZ + 1),
                            finer.getPixelRGBA(fineX + 1, fineZ + 1)));
                }
            }
            image.upload(mip, left, top, left, top, reducedWidth, height, true, false);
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
        if (event.getLevel() == level) {
            var surface = surfaces.get(level.dimension().location());
            if (surface != null) {
                surface.pending.clear();
            }
            level = null;
        }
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
        for (var image : images) {
            image.close();
        }
        if (fadeTexture != 0) TextureUtil.releaseTextureId(fadeTexture);
        if (fadePixels != null) fadePixels.close();
    }
}
