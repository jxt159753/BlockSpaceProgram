package io.github.jxt159753.blockspaceprogram.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import io.github.jxt159753.blockspaceprogram.part.ShellMaterial.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

final class SableShipRendering {
    private SableShipRendering() {}

    static void unloadLevel(ClientLevel level) {
        var container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        // Sable 2.0.6 closes each plot's render data on removal but skips removal when the level is replaced.
        for (var plot : List.copyOf(container.getAllSubLevels())) {
            container.removeSubLevel(plot, SubLevelRemovalReason.UNLOADED);
        }
    }

    @Nullable
    static Boolean shouldRender(AssembledShipEntity ship, ShipDesign design, Frustum frustum,
            double cameraX, double cameraY, double cameraZ) {
        var plot = Sable.HELPER.getContainingClient(ship);
        if (plot == null) {
            return null;
        }
        if (ship.noCulling) {
            return true;
        }
        // Sable 2.0.6 uses a fixed box for entities in a plot, bypassing the entity's culling hooks.
        var pose = plot.renderPose();
        var origin = pose.transformPosition(ship.position());
        if (!ship.shouldRenderAtSqrDistance(origin.distanceToSqr(cameraX, cameraY, cameraZ))) {
            return false;
        }

        var hull = ship.localRenderBounds();
        if (isVisible(frustum, pose, ship.getBoundingBoxForCulling())) {
            return true;
        }
        var fairing = PartMeshRenderer.hullAppearance(design).fairingBounds();
        if (fairing != null && isVisible(frustum, pose, fairing.move(ship.position()))) {
            return true;
        }
        var plumes = EnginePlumeRenderer.extendCullingBounds(ship, design, hull);
        var reentry = ReentryFlameRenderer.cullingBounds(ship, hull);
        var panels = SableSolarPanelRenderer.cullingBounds(ship, design, hull);
        return (plumes != hull || reentry != hull || panels != hull)
                && isVisible(frustum, pose, plumes.minmax(reentry).minmax(panels).move(ship.position()));
    }

    static int partLight(AssembledShipEntity ship, ShipDesign.Node node, float partialTick, int light) {
        var part = node.part();
        boolean sampleBounds = node.hull() != null || node.shell() != null && node.shell().kind() == Kind.INTERSTAGE;
        if (!sampleBounds && (part == null || part.displayModel().isEmpty() && part.proceduralTank().isEmpty())) {
            return light;
        }
        var plot = Sable.HELPER.getContainingClient(ship);
        if (plot == null) {
            return light;
        }
        // Sable attenuates sky light at the shared entity probe, which can sit inside the hull.
        var local = sampleBounds ? node.bounds().getCenter() : node.point(part.modelSize().scale(0.5));
        var center = local.add(ship.getPosition(partialTick));
        var world = plot.renderPose(partialTick).transformPosition(center);
        return partLight(ship.level(), BlockPos.containing(world), light);
    }

    static int partLight(Level level, BlockPos position, int light) {
        int worldLight = LevelRenderer.getLightColor(level, position);
        return LightTexture.pack(Math.max(LightTexture.block(light), LightTexture.block(worldLight)),
                LightTexture.sky(worldLight));
    }

    static @Nullable HandoffMotion.Pose handoffPose(AssembledShipEntity ship, float partialTick) {
        var plot = Sable.HELPER.getContainingClient(ship);
        if (plot == null || !plot.isFinalized()) {
            return null;
        }
        var pose = plot.renderPose(partialTick);
        return new HandoffMotion.Pose(LiveShipHandoff.vector(pose.transformPosition(ship.getPosition(partialTick))),
                new Quaterniond(pose.orientation()));
    }

    static @Nullable HandoffMotion.Pose handoffPose(ClientLevel level, UUID id, Vector3dc anchor, float partialTick) {
        var container = SubLevelContainer.getContainer(level);
        if (container == null || !(container.getSubLevel(id) instanceof ClientSubLevel plot) || plot.isRemoved()) {
            return null;
        }
        var pose = plot.renderPose(partialTick);
        return new HandoffMotion.Pose(pose.orientation().transform(anchor, new Vector3d()).add(pose.position()),
                new Quaterniond(pose.orientation()));
    }

    static @Nullable AssembledShipEntity cameraShip(Minecraft game) {
        var player = game.player;
        if (player == null || game.level == null) {
            return null;
        }
        if (player.getVehicle() instanceof AssembledShipEntity ship) {
            return ship;
        }
        var plot = Sable.HELPER.getTrackingOrVehicleSubLevel(player);
        if (plot == null) {
            return null;
        }
        for (var entity : game.level.entitiesForRendering()) {
            if (entity instanceof AssembledShipEntity ship && Sable.HELPER.getContainingClient(ship) == plot) {
                return ship;
            }
        }
        return null;
    }

    static Iterable<?> visiblePlots(Iterable<?> plots, UUID hidden) {
        var visible = new ArrayList<>();
        for (var plot : plots) {
            if (!(plot instanceof ClientSubLevel subLevel)
                    || !subLevel.getUniqueId().equals(hidden)) {
                visible.add(plot);
            }
        }
        return visible;
    }

    private static boolean isVisible(Frustum frustum, Pose3dc pose, AABB plotBounds) {
        var world = new BoundingBox3d(plotBounds).transform(pose).toMojang();
        return frustum.isVisible(world.inflate(0.5));
    }
}
