package io.github.jxt159753.bspascenthitches;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

final class ShipSpin {
    private ShipSpin() {}

    static @Nullable ServerSubLevel body(AssembledShipEntity ship) {
        return Sable.HELPER.getContaining(ship) instanceof ServerSubLevel plot && !plot.isRemoved() ? plot : null;
    }

    static void set(ServerPlayer player, ServerSubLevel plot, String axis, double rate) {
        var container = SubLevelContainer.getContainer(player.serverLevel());
        var pipeline = container.physicsSystem().getPipeline();
        var angular = axis.equals("roll") ? new Vector3d(0, rate, 0) : new Vector3d(rate, 0, 0);
        plot.logicalPose().orientation().transform(angular);
        angular.sub(pipeline.getAngularVelocity(plot, new Vector3d()));
        pipeline.addLinearAndAngularVelocity(plot, new Vector3d(), angular);
        pipeline.wakeUp(plot);
    }

    static double worldBoundsVolume(ServerSubLevel plot) {
        // Use the current physics pose, as the hull impact probe does.
        var bounds = new BoundingBox3d(plot.getPlot().getBoundingBox().toAABB()).transform(plot.logicalPose()).toMojang();
        return bounds.getXsize() * bounds.getYsize() * bounds.getZsize();
    }

    static void sampleRenderPose(AscentTrace trace, LocalPlayer player) {
        var plot = player.getRootVehicle() instanceof AssembledShipEntity ship
                ? Sable.HELPER.getContainingClient(ship) : Sable.HELPER.getTrackingOrVehicleSubLevel(player);
        if (plot instanceof ClientSubLevel clientPlot && clientPlot.isFinalized() && !clientPlot.isRemoved()) {
            // Sable's camera rotation reads this same cached render pose.
            trace.renderPose(System.nanoTime(), clientPlot.getUniqueId(), clientPlot.renderPose().orientation());
        }
    }
}
