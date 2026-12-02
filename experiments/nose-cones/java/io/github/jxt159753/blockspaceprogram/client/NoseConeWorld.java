package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.assembly.HullAssembly;
import io.github.jxt159753.blockspaceprogram.assembly.NoseConeAssembly;
import io.github.jxt159753.blockspaceprogram.assembly.NoseConeAssembly.Placement;
import io.github.jxt159753.blockspaceprogram.assembly.ShipWrenchSettings;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import io.github.jxt159753.blockspaceprogram.collision.ShipCollisionLayout;
import io.github.jxt159753.blockspaceprogram.part.BakingTableBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeBlock;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles;
import io.github.jxt159753.blockspaceprogram.part.RevolvedShell;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class NoseConeWorld {
    private static final String MODE = System.getProperty("bsp.noseCones.world", "full");
    private static final boolean ENABLED = !MODE.equals("off");
    private static final boolean GHOST = MODE.equals("ghost");
    private static final Direction[] SIDES = Direction.values();
    private static final Map<ChunkPos, Set<BlockPos>> MARKERS = new LinkedHashMap<>();
    private static final Set<ChunkPos> DIRTY_CHUNKS = new HashSet<>();
    private static final Map<BlockPos, Rendered> SHELLS = new LinkedHashMap<>();
    private static final Set<BlockPos> READS = new HashSet<>();
    private static final Map<ChunkPos, Boolean> READ_CHUNKS = new HashMap<>();
    private static ClientLevel current;
    private static NoseConeStyles.Settings settings;
    private static boolean dirty;

    private NoseConeWorld() {}

    public static void changed(ClientLevel level, BlockPos pos, BlockState before, BlockState after) {
        if (!ENABLED || before == after) {
            return;
        }
        switchLevel(level);
        var chunk = new ChunkPos(pos);
        if ((NoseConeBlock.isMarker(before) || NoseConeBlock.isMarker(after)) && !plot(level, chunk)) {
            DIRTY_CHUNKS.add(chunk);
        }
        dirty |= READS.contains(pos);
    }

    @SubscribeEvent
    public static void loaded(ChunkEvent.Load event) {
        if (ENABLED && event.getLevel() instanceof ClientLevel level && !plot(level, event.getChunk().getPos())) {
            switchLevel(level);
            DIRTY_CHUNKS.add(event.getChunk().getPos());
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        switchLevel(null);
        NoseConeStyles.resetClient();
    }

    private static void switchLevel(@Nullable ClientLevel level) {
        if (level != current) {
            current = level;
            MARKERS.clear();
            DIRTY_CHUNKS.clear();
            SHELLS.clear();
            READS.clear();
            READ_CHUNKS.clear();
            dirty = true;
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) {
            return;
        }
        var level = Minecraft.getInstance().level;
        switchLevel(level);
        if (level == null) {
            return;
        }
        long start = System.nanoTime();
        dirty |= MARKERS.keySet().removeIf(pos -> level.getChunkSource().getChunkNow(pos.x, pos.z) == null || plot(level, pos));
        for (var pos : DIRTY_CHUNKS) {
            var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            var found = new HashSet<BlockPos>();
            if (chunk != null && !plot(level, pos)) {
                chunk.findBlocks(NoseConeBlock::isMarker, (block, state) -> found.add(block.immutable()));
            }
            var before = found.isEmpty() ? MARKERS.remove(pos) : MARKERS.put(pos, found);
            dirty |= before == null ? !found.isEmpty() : !before.equals(found);
        }
        DIRTY_CHUNKS.clear();
        if (!dirty) {
            dirty = READ_CHUNKS.entrySet().stream().anyMatch(entry -> {
                var pos = entry.getKey();
                return entry.getValue() != (level.getChunkSource().getChunkNow(pos.x, pos.z) != null);
            });
        }
        var updated = NoseConeStyles.client();
        if (dirty || !updated.equals(settings)) {
            int previous = SHELLS.size();
            settings = updated;
            rebuild(level);
            dirty = false;
            if (NoseConeMetrics.ENABLED && (previous != 0 || !SHELLS.isEmpty())) {
                LogUtils.getLogger().info("Nose cone rebuild: shells={} nanoseconds={}", SHELLS.size(), System.nanoTime() - start);
            }
        }
    }

    private static void rebuild(ClientLevel level) {
        SHELLS.clear();
        READS.clear();
        READ_CHUNKS.clear();
        var fitted = new HashSet<BlockPos>();
        var wrapping = WorldWrapping.in(level);
        for (var chunk : MARKERS.values()) {
            for (var marker : chunk) {
                if (fitted.contains(marker)) {
                    continue;
                }
                for (var placement : NoseConeAssembly.fit(collect(level, marker, wrapping))) {
                    var pos = wrapping.fold(placement.marker());
                    fitted.add(pos);
                    var full = placement.shell(settings, placement.fit().diameter(), level.getHeight());
                    if (full != null) {
                        var small = GHOST ? placement.shell(settings, 1, level.getHeight()) : null;
                        SHELLS.put(pos, new Rendered(placement, full, small));
                    }
                }
            }
        }
    }

    private static Map<BlockPos, BlockState> collect(ClientLevel level, BlockPos start, WorldWrapping.XAxis wrapping) {
        var structure = new LinkedHashMap<BlockPos, BlockState>();
        var visited = new HashSet<BlockPos>();
        var pending = new ArrayDeque<BlockPos>();
        var first = level.getBlockState(start);
        pending.add(start);
        structure.put(start, first);
        visited.add(start);
        READS.add(start);
        var limit = BlockSpaceProgram.maxHullBlocks();
        while (!pending.isEmpty()) {
            var cell = pending.remove();
            for (var side : SIDES) {
                var next = cell.relative(side);
                var world = wrapping.fold(next);
                if (!level.isInWorldBounds(world) || !visited.add(world)) {
                    continue;
                }
                READS.add(world);
                var chunkPos = new ChunkPos(world);
                var chunk = level.getChunkSource().getChunkNow(chunkPos.x, chunkPos.z);
                READ_CHUNKS.put(chunkPos, chunk != null);
                if (chunk == null || plot(level, chunkPos)) {
                    continue;
                }
                var state = chunk.getBlockState(world);
                if (HullAssembly.isBoundary(state) || !BakingTableBlock.canCopyBlock(level, world, state)) {
                    continue;
                }
                structure.put(next, state);
                if (structure.size() > limit) {
                    return Map.of(start, first);
                }
                pending.add(next);
            }
        }
        return structure;
    }

    private static boolean plot(ClientLevel level, ChunkPos chunk) {
        return ModList.get().isLoaded("sable") && NoseConeSableVisibility.isPlot(level, chunk);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        var camera = event.getCamera().getPosition();
        if (SHELLS.isEmpty()) {
            if (NoseConeMetrics.ENABLED) {
                NoseConeMetrics.frame(camera, 0);
            }
            return;
        }
        var game = Minecraft.getInstance();
        var poses = event.getPoseStack();
        var buffers = game.renderBuffers().bufferSource();
        var active = selected(game);
        var wrapping = WorldWrapping.in(current);
        int visible = 0;
        poses.pushPose();
        poses.translate(-camera.x, -camera.y, -camera.z);
        for (var nose : SHELLS.values()) {
            var axis = nose.placement.axis();
            var offset = wrapping.nearestCopy(camera, axis).subtract(axis);
            if (!event.getFrustum().isVisible(nose.bounds.move(offset))) {
                continue;
            }
            int light = LevelRenderer.getLightColor(current, wrapping.fold(nose.placement.marker().above()));
            if (nose.small != null) {
                var smallAxis = Vec3.atBottomCenterOf(nose.placement.marker());
                float fit = (float) Math.min(1, 1 / nose.small.profile().height());
                draw(nose.small, smallAxis.add(offset), poses, buffers, light, false, fit);
                if (active == nose && (fit < 1 || !nose.small.equals(nose.shell) || !axis.equals(smallAxis))) {
                    draw(nose.shell, axis.add(offset), poses, buffers, light, true, 1);
                }
            } else {
                draw(nose.shell, axis.add(offset), poses, buffers, light, false, 1);
                if (active == nose) {
                    var lines = buffers.getBuffer(RenderType.lines());
                    for (var cell : nose.cells()) {
                        AssemblyViewport.renderBox(poses, lines, new AABB(cell).move(offset).inflate(0.002), 0xFFA8DEFF);
                    }
                }
            }
            visible++;
        }
        buffers.endBatch(Sheets.cutoutBlockSheet());
        if (active != null) {
            buffers.endBatch(GHOST ? Sheets.translucentCullBlockSheet() : RenderType.lines());
        }
        poses.popPose();
        if (NoseConeMetrics.ENABLED) {
            NoseConeMetrics.frame(camera, visible);
        }
    }

    @Nullable
    private static Rendered selected(Minecraft game) {
        if (game.player == null || !(game.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        var wrench = game.player.getMainHandItem();
        if (!wrench.is(BlockSpaceProgram.SHIP_ASSEMBLER.get())) {
            wrench = game.player.getOffhandItem();
        }
        if (wrench.is(BlockSpaceProgram.SHIP_ASSEMBLER.get())) {
            var mode = ShipWrenchSettings.get(wrench).mode();
            if (mode == ShipWrenchSettings.Mode.VIEW || mode == ShipWrenchSettings.Mode.SHAPE) {
                return SHELLS.get(hit.getBlockPos());
            }
        }
        return null;
    }

    private static void draw(RevolvedShell shell, Vec3 axis, PoseStack poses, MultiBufferSource buffers, int light,
            boolean ghost, float scaleY) {
        poses.pushPose();
        poses.translate(axis.x, axis.y, axis.z);
        poses.scale(1, scaleY, 1);
        if (ghost) {
            PartMeshRenderer.renderNoseGhost(shell, poses, buffers, light);
        } else {
            PartMeshRenderer.renderShell(shell, poses, buffers, light);
        }
        poses.popPose();
    }

    private static final class Rendered {
        private final Placement placement;
        private final RevolvedShell shell;
        @Nullable
        private final RevolvedShell small;
        private final AABB bounds;
        private Set<BlockPos> cells;

        private Rendered(Placement placement, RevolvedShell shell, @Nullable RevolvedShell small) {
            this.placement = placement;
            this.shell = shell;
            this.small = small;
            var axis = placement.axis();
            var radius = shell.profile().radius();
            bounds = new AABB(axis.x - radius, axis.y, axis.z - radius,
                    axis.x + radius, axis.y + shell.profile().height(), axis.z + radius);
        }

        private Set<BlockPos> cells() {
            if (cells == null) {
                cells = ShipCollisionLayout.revolvedCells(shell.geometry(), placement.axis(), Direction.UP, bounds);
            }
            return cells;
        }
    }
}
