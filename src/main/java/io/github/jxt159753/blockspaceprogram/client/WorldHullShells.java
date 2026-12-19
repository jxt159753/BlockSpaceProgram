package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.jxt159753.blockspaceprogram.BlockSpaceProgram;
import io.github.jxt159753.blockspaceprogram.client.WorldHullRegions.Visibility;
import io.github.jxt159753.blockspaceprogram.client.mixin.LevelRendererDirtySectionAccessor;
import io.github.jxt159753.blockspaceprogram.part.NoseConeStyles;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = BlockSpaceProgram.MOD_ID, value = Dist.CLIENT)
public final class WorldHullShells {
    private static volatile @Nullable WorldHullRegions regions;
    private static volatile Snapshot snapshot = new Snapshot(null, Visibility.EMPTY);
    private static LongSet immediateRebuilds = LongSet.of();

    private WorldHullShells() {}

    static WorldDockingRings rings() {
        return regions == null ? null : regions.rings;
    }

    static Visibility visibility(BlockAndTintGetter view) {
        var current = snapshot;
        // Part and assembly previews use their own block coordinates and decide visibility themselves.
        return view instanceof PartBlockView || view instanceof ClientLevel level && level != current.level()
                ? Visibility.EMPTY : current.visibility();
    }

    private static @Nullable WorldHullRegions forLevel(@Nullable ClientLevel level) {
        if (snapshot.level() != level) {
            if (regions != null) {
                regions.markers.close();
            }
            regions = level == null ? null : new WorldHullRegions(level);
            snapshot = new Snapshot(level, Visibility.EMPTY);
        }
        return regions;
    }

    public static void blockChanged(ClientLevel level, BlockPos pos, BlockState before, BlockState after) {
        if (Minecraft.getInstance().level == level) {
            forLevel(level).blockChanged(pos, before, after);
        }
    }

    public static void viewRangeChanged(ClientLevel level) {
        if (Minecraft.getInstance().level == level) {
            forLevel(level).viewRangeChanged();
        }
    }

    @SubscribeEvent
    public static void loaded(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ClientLevel level && Minecraft.getInstance().level == level) {
            forLevel(level).chunkChanged(event.getChunk().getPos());
        }
    }

    public static void unloaded(ClientLevel level, ChunkPos chunk) {
        if (regions != null && regions.level == level) {
            regions.chunkChanged(chunk);
        }
    }

    @SubscribeEvent
    public static void tagsUpdated(TagsUpdatedEvent event) {
        if (regions != null && event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.CLIENT_PACKET_RECEIVED) {
            regions.invalidateAll();
        }
    }

    @SubscribeEvent
    public static void disconnected(ClientPlayerNetworkEvent.LoggingOut event) {
        NoseConeStyles.resetClient();
    }

    static void reloadMeshes() {
        if (regions != null) {
            regions.markers.reloadMeshes();
        }
    }

    static Set<BlockPos> noseCells(ClientLevel level, BlockPos pos) {
        return regions != null && regions.level == level ? regions.markers.cells(pos) : Set.of(pos);
    }

    @SubscribeEvent
    public static void beforeFrame(RenderFrameEvent.Pre event) {
        var game = Minecraft.getInstance();
        var cache = forLevel(game.level);
        immediateRebuilds = LongSet.of();
        if (cache == null) {
            return;
        }
        boolean smoothTanks = ShipClientConfig.WORLD_TANK_SHELLS.get();
        boolean fitNoses = ShipClientConfig.WORLD_NOSE_SHELLS.get();
        boolean fitShields = ShipClientConfig.WORLD_HEAT_SHIELDS.get();
        boolean fitMarkers = fitNoses || fitShields;
        var changed = cache.advance(smoothTanks || fitMarkers ? BlockSpaceProgram.maxHullBlocks() : 0, smoothTanks, fitMarkers);
        cache.rings.publish(game.levelRenderer);
        cache.markers.advance(fitNoses, fitShields);
        if (!changed.isEmpty()) {
            immediateRebuilds = changed;
            snapshot = new Snapshot(cache.level, cache.visibility());
            var renderer = (LevelRendererDirtySectionAccessor) game.levelRenderer;
            changed.forEach((long section) -> renderer.bsp$setSectionDirty(
                    SectionPos.x(section), SectionPos.y(section), SectionPos.z(section), true));
        }
    }

    public static boolean replacesTerrainThisFrame(BlockPos sectionOrigin) {
        return immediateRebuilds.contains(SectionPos.asLong(sectionOrigin));
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES && !BlockSpaceProgram.isIrisShadowPass()) {
            draw(event.getPoseStack(), event.getCamera(), event.getFrustum(), false);
        }
    }

    public static void renderShadow(PoseStack poses, Camera camera, Frustum frustum) {
        draw(poses, camera, frustum, true);
    }

    private static void draw(PoseStack poses, Camera camera, Frustum frustum, boolean shadow) {
        var game = Minecraft.getInstance();
        if (regions == null || regions.level != game.level) {
            return;
        }
        var origin = camera.getPosition();
        var buffers = game.renderBuffers().bufferSource();
        boolean drawn = false;
        for (var region : regions.visibleRegions()) {
            for (var shell : region.shells) {
                if (frustum.isVisible(shell.bounds())) {
                    var geometry = shell.geometry();
                    poses.pushPose();
                    poses.translate(geometry.axis().x() - origin.x, geometry.baseY() - origin.y,
                            geometry.axis().z() - origin.z);
                    int light = shadow ? LightTexture.FULL_BRIGHT : shell.light(regions.level);
                    PartMeshRenderer.renderSmoothTank(geometry, poses, buffers, light);
                    poses.popPose();
                    drawn = true;
                }
            }
        }
        if (drawn) {
            buffers.endBatch(Sheets.cutoutBlockSheet());
        }
        regions.markers.draw(poses, camera, frustum, shadow);
    }

    private record Snapshot(@Nullable ClientLevel level, Visibility visibility) {}
}
