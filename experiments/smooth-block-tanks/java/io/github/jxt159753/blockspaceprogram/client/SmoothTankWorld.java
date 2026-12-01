package io.github.jxt159753.blockspaceprogram.client;

import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Cell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankLayout.Shell;
import io.github.jxt159753.blockspaceprogram.part.SmoothTankTrial;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class SmoothTankWorld {
    private static final boolean ENABLED = Boolean.getBoolean("bsp.smoothTanks.world");
    private static final Map<ChunkPos, Map<Cell, Integer>> MARKED = new HashMap<>();
    private static final Set<ChunkPos> DIRTY = new HashSet<>();
    private static volatile Set<BlockPos> covered = Set.of();
    private static List<Shell> shells = List.of();
    private static ClientLevel currentLevel;
    static long revision;
    static long recomputeNanos;

    private SmoothTankWorld() {}

    static boolean hides(BlockAndTintGetter view, BlockPos pos) {
        return ENABLED && !(view instanceof PartBlockView) && covered.contains(pos);
    }

    public static void changed(ClientLevel level, BlockPos pos, BlockState before, BlockState after) {
        if (ENABLED && (SmoothTankTrial.marked(before) || SmoothTankTrial.marked(after))) {
            dirty(level, new ChunkPos(pos));
        }
    }

    @SubscribeEvent
    public static void loaded(ChunkEvent.Load event) {
        if (ENABLED && event.getLevel() instanceof ClientLevel level) {
            dirty(level, event.getChunk().getPos());
        }
    }

    private static void dirty(ClientLevel level, ChunkPos pos) {
        switchLevel(level);
        if (!ModList.get().isLoaded("sable") || !SmoothTankSableVisibility.isPlot(level, pos.getWorldPosition())) {
            DIRTY.add(pos);
        }
    }

    private static void switchLevel(ClientLevel level) {
        if (level != currentLevel) {
            currentLevel = level;
            MARKED.clear();
            DIRTY.clear();
            shells = List.of();
            covered = Set.of();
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
        // A view-center move can evict chunks without a post-removal unload notification.
        boolean changed = MARKED.keySet().removeIf(pos -> loadedChunk(level, pos) == null);
        for (var pos : DIRTY) {
            var cells = scan(level, pos);
            var previous = cells.isEmpty() ? MARKED.remove(pos) : MARKED.put(pos, cells);
            changed |= previous == null ? !cells.isEmpty() : !previous.equals(cells);
        }
        DIRTY.clear();
        if (changed) {
            var marks = new HashMap<Cell, Integer>();
            MARKED.values().forEach(marks::putAll);
            shells = SmoothTankLayout.find(marks);
            var previous = covered;
            covered = SmoothTankTrial.covered(shells);
            var changedSections = new HashSet<SectionPos>();
            for (var pos : previous) {
                if (!covered.contains(pos)) {
                    changedSections.add(SectionPos.of(pos));
                }
            }
            for (var pos : covered) {
                if (!previous.contains(pos)) {
                    changedSections.add(SectionPos.of(pos));
                }
            }
            for (var section : changedSections) {
                if (loadedChunk(level, section.chunk()) != null) {
                    level.setSectionDirtyWithNeighbors(section.x(), section.y(), section.z());
                }
            }
            recomputeNanos = System.nanoTime() - start;
            revision++;
        }
    }

    private static Map<Cell, Integer> scan(ClientLevel level, ChunkPos pos) {
        var chunk = loadedChunk(level, pos);
        if (chunk == null) {
            return Map.of();
        }
        var result = new HashMap<Cell, Integer>();
        chunk.findBlocks(SmoothTankTrial::marked,
                (cell, state) -> result.put(SmoothTankTrial.cell(cell), SmoothTankTrial.paint(state)));
        return result;
    }

    @Nullable
    private static LevelChunk loadedChunk(ClientLevel level, ChunkPos pos) {
        return level.getChunkSource().getChunk(pos.x, pos.z, ChunkStatus.FULL, false);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (!ENABLED || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || shells.isEmpty()) {
            return;
        }
        var game = Minecraft.getInstance();
        var poses = event.getPoseStack();
        poses.pushPose();
        var camera = event.getCamera().getPosition();
        poses.translate(-camera.x, -camera.y, -camera.z);
        var buffers = game.renderBuffers().bufferSource();
        for (var shell : shells) {
            var axis = shell.axis();
            var widest = shell.layers().stream().mapToInt(SmoothTankLayout.Layer::size).max().orElseThrow() / 2.0;
            var bounds = new AABB(axis.x() - widest, shell.baseY(), axis.z() - widest,
                    axis.x() + widest, shell.baseY() + shell.layers().size(), axis.z() + widest);
            if (event.getFrustum().isVisible(bounds)) {
                int light = LevelRenderer.getLightColor(currentLevel, BlockPos.containing(axis.x(),
                        shell.baseY() + shell.layers().size(), axis.z()));
                PartMeshRenderer.renderSmoothTank(shell, SmoothTankRender.transition, poses, buffers, light);
            }
        }
        buffers.endBatch(Sheets.cutoutBlockSheet());
        poses.popPose();
    }
}
