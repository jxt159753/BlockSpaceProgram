package io.github.jxt159753.blockspaceprogram.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.WorldWrapping;
import java.util.function.UnaryOperator;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class SableShipSounds {
    private SableShipSounds() {}

    @Nullable
    static Frame frame(AssembledShipEntity ship, LocalPlayer player, WorldWrapping.XAxis wrapping) {
        if (!(Sable.HELPER.getContaining(ship) instanceof ClientSubLevel plot) || !plot.isFinalized()) {
            return null;
        }
        var containing = Sable.HELPER.getContaining(player);
        var tracking = Sable.HELPER.getTrackingOrVehicleSubLevel(player);
        boolean onboard = player.getRootVehicle() == ship || tracking == plot || containing == plot
                || onMovingSegment(ship, tracking) || onMovingSegment(ship, containing);
        var pose = plot.renderPose(1);
        var origin = ship.getPosition(1);
        Vec3 localEye = null;
        if (onboard) {
            // Measure attenuation in ship coordinates using the player's current eye and pose.
            if (containing == plot) {
                localEye = player.getEyePosition().subtract(origin);
            } else {
                var eye = wrapping.nearestCopy(pose.transformPosition(origin), SableShipCamera.worldEyePosition(player));
                localEye = pose.transformPositionInverse(eye).subtract(origin);
            }
            // Place the sound in the rendered frame so its direction agrees with the camera.
            var rendered = LiveShipHandoff.renderedPose(ship);
            if (rendered != null) {
                return new Frame(point -> {
                    var world = rendered.toWorld(LiveShipHandoff.vector(point));
                    return new Vec3(world.x, world.y, world.z);
                }, localEye);
            }
        }
        return new Frame(point -> pose.transformPosition(origin.add(point)), localEye);
    }

    private static boolean onMovingSegment(AssembledShipEntity ship, @Nullable SubLevel plot) {
        if (plot == null) return false;
        for (int segment = 1; ; segment++) {
            var id = ship.jointPlotId(segment);
            if (id == null) return false;
            if (id.equals(plot.getUniqueId())) return true;
        }
    }

    record Frame(UnaryOperator<Vec3> toWorld, @Nullable Vec3 localEye) {
        boolean onboard() {
            return localEye != null;
        }
    }
}
