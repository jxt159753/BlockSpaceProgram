package io.github.jxt159753.blockspaceprogram.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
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
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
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
        for (int i = 1; ship.jointPlotId(i) != null; i++) {
            var container = SubLevelContainer.getContainer(ship.level());
            var part = container == null ? null : container.getSubLevel(ship.jointPlotId(i));
            if (part != null && frustum.isVisible(part.boundingBox().toMojang().inflate(2))) return true;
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
        var plumes = EnginePlumeRenderer.extendCullingBounds(ship, design, hull);
        var reentry = ReentryFlameRenderer.cullingBounds(ship, hull);
        var panels = SableSolarPanelRenderer.cullingBounds(ship, design, hull);
        return (plumes != hull || reentry != hull || panels != hull)
                && isVisible(frustum, pose, plumes.minmax(reentry).minmax(panels).move(ship.position()));
    }

    @Nullable
    static ClientSubLevel segment(AssembledShipEntity ship, int node) {
        var id = ship.jointPlotId(ship.rigidSegment(node));
        if (id != null && ship.level() instanceof ClientLevel level) {
            var container = SubLevelContainer.getContainer(level);
            if (container != null && container.getSubLevel(id) instanceof ClientSubLevel plot
                    && !plot.isRemoved() && plot.isFinalized()) return plot;
        }
        return Sable.HELPER.getContainingClient(ship);
    }

    static Vec3 origin(AssembledShipEntity ship, ClientSubLevel plot, float partialTick) {
        return plot == Sable.HELPER.getContainingClient(ship) ? ship.getPosition(partialTick)
                : Vec3.atLowerCornerOf(plot.getPlot().getCenterBlock());
    }

    static Vec3 world(AssembledShipEntity ship, int node, float partialTick, Vec3 point) {
        var plot = segment(ship, node);
        if (plot == null) return ship.getPosition(partialTick).add(point);
        return plot.renderPose(partialTick).transformPosition(origin(ship, plot, partialTick).add(point));
    }

    static Vec3 local(AssembledShipEntity ship, int node, float partialTick, Vec3 point) {
        if (ship.rigidSegment(node) == 0) return point;
        var root = Sable.HELPER.getContainingClient(ship);
        if (root == null) return point;
        var world = world(ship, node, partialTick, point);
        var local = root.renderPose(partialTick).transformPositionInverse(new Vector3d(world.x, world.y, world.z));
        return new Vec3(local.x, local.y, local.z).subtract(ship.getPosition(partialTick));
    }

    static Quaterniond rotation(AssembledShipEntity ship, int node, float partialTick) {
        var root = Sable.HELPER.getContainingClient(ship);
        var plot = segment(ship, node);
        if (root == null || plot == null || plot == root) return new Quaterniond();
        return root.renderPose(partialTick).orientation().difference(plot.renderPose(partialTick).orientation(), new Quaterniond());
    }

    static void transform(AssembledShipEntity ship, int node, float partialTick, PoseStack poses) {
        if (ship.rigidSegment(node) == 0) return;
        var shift = local(ship, node, partialTick, Vec3.ZERO);
        poses.translate(shift.x, shift.y, shift.z);
        poses.mulPose(new Quaternionf(rotation(ship, node, partialTick)));
    }

    static int partLight(AssembledShipEntity ship, ShipDesign.Node node, int index, float partialTick, int light) {
        var part = node.part();
        boolean sampleBounds = node.hull() != null || node.shell() != null;
        if (!sampleBounds && (part == null || part.displayModel().isEmpty() && part.proceduralTank().isEmpty())) {
            return light;
        }
        var plot = Sable.HELPER.getContainingClient(ship);
        if (plot == null) {
            return light;
        }
        // Sable attenuates sky light at the shared entity probe, which can sit inside the hull.
        var local = sampleBounds ? node.bounds().getCenter() : node.point(part.modelSize().scale(0.5));
        var world = world(ship, index, partialTick, local);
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
        return plot == null ? null : shipInPlot(game.level, plot);
    }

    static @Nullable AssembledShipEntity shipInPlot(ClientLevel level, SubLevel plot) {
        for (var entity : level.entitiesForRendering()) {
            if (entity instanceof AssembledShipEntity ship && Sable.HELPER.getContainingClient(ship) == plot) {
                return ship;
            }
        }
        return null;
    }

    static boolean childrenReady(ClientLevel level, List<UUID> children) {
        if (children.isEmpty()) return true;
        var container = SubLevelContainer.getContainer(level);
        for (var id : children) {
            if (container == null || !(container.getSubLevel(id) instanceof ClientSubLevel plot)
                    || plot.isRemoved() || !plot.isFinalized()) return false;
        }
        return true;
    }

    static Iterable<?> visiblePlots(Iterable<?> plots, UUID hidden, List<UUID> children) {
        var visible = new ArrayList<>();
        for (var plot : plots) {
            if (!(plot instanceof ClientSubLevel subLevel)
                    || !subLevel.getUniqueId().equals(hidden) && !children.contains(subLevel.getUniqueId())) {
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
