package io.github.jxt159753.blockspaceprogram.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;

final class HandoffSablePose {
    private HandoffSablePose() {}

    static @Nullable LiveHandoff.Pose renderPose(AssembledShipEntity ship, float partialTick) {
        if (!(Sable.HELPER.getContaining(ship) instanceof ClientSubLevel plot) || !plot.isFinalized()) {
            return null;
        }
        var pose = plot.renderPose(partialTick);
        return new LiveHandoff.Pose(pose.transformPosition(ship.getPosition(partialTick)), new Quaterniond(pose.orientation()));
    }
}
