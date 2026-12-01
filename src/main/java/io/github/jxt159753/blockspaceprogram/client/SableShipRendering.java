package io.github.jxt159753.blockspaceprogram.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.ShipDesign;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

final class SableShipRendering {
    private SableShipRendering() {}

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
        var plumes = EnginePlumeRenderer.extendCullingBounds(ship, design, hull);
        var reentry = ReentryFlameRenderer.cullingBounds(ship, hull);
        return (plumes != hull || reentry != hull) && isVisible(frustum, pose, plumes.minmax(reentry).move(ship.position()));
    }

    static int displayModelLight(AssembledShipEntity ship, ShipDesign.Node node, float partialTick, int light) {
        var plot = Sable.HELPER.getContainingClient(ship);
        if (plot == null) {
            return light;
        }
        // Sable attenuates sky light at the shared entity probe, which can sit inside the hull.
        var center = node.point(node.part().geometry().size().scale(0.5)).add(ship.getPosition(partialTick));
        var world = plot.renderPose(partialTick).transformPosition(center);
        int worldLight = LevelRenderer.getLightColor(ship.level(), BlockPos.containing(world));
        return LightTexture.pack(Math.max(LightTexture.block(light), LightTexture.block(worldLight)),
                LightTexture.sky(worldLight));
    }

    private static boolean isVisible(Frustum frustum, Pose3dc pose, AABB plotBounds) {
        var world = new BoundingBox3d(plotBounds).transform(pose).toMojang();
        return frustum.isVisible(world.inflate(0.5));
    }
}
