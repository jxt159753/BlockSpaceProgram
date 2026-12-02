package io.github.jxt159753.blockspaceprogram.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import java.util.function.UnaryOperator;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class SableShipSounds {
    private SableShipSounds() {}

    @Nullable
    static Frame frame(AssembledShipEntity ship, LocalPlayer player) {
        if (!(Sable.HELPER.getContaining(ship) instanceof ClientSubLevel plot) || !plot.isFinalized()) {
            return null;
        }
        boolean onboard = player.getRootVehicle() == ship || Sable.HELPER.getTrackingOrVehicleSubLevel(player) == plot
                || Sable.HELPER.getContaining(player) == plot;
        if (onboard) {
            // The listener is the last rendered camera. A client tick can advance the plot
            // several meters before the camera moves, especially just before it changes levels.
            var rendered = LiveShipHandoff.renderedPose(ship);
            if (rendered != null) {
                return new Frame(point -> {
                    var world = rendered.toWorld(LiveShipHandoff.vector(point));
                    return new Vec3(world.x, world.y, world.z);
                }, true);
            }
        }
        var pose = plot.renderPose(1);
        var origin = ship.getPosition(1);
        return new Frame(point -> pose.transformPosition(origin.add(point)), onboard);
    }

    record Frame(UnaryOperator<Vec3> toWorld, boolean onboard) {}
}
