package io.github.jxt159753.blockspaceprogram.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class SableExhaustRaycast {
    private SableExhaustRaycast() {}

    @Nullable
    static ClipContext worldRay(AssembledShipEntity ship, Vec3 from, Vec3 to) {
        if (!(Sable.HELPER.getContaining(ship) instanceof ClientSubLevel plot) || !plot.isFinalized()) {
            return null;
        }
        var pose = plot.logicalPose();
        var ray = ShipExhaustEffects.ray(pose.transformPosition(from), pose.transformPosition(to));
        // Sable 2.0.6 uses vanilla traversal when projection is disabled.
        ((ClipContextExtension) ray).sable$setDoNotProject(true);
        return ray;
    }
}
