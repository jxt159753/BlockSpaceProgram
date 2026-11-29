package io.github.jxt159753.blockspaceprogram.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import java.util.function.UnaryOperator;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

final class SableExhaustRaycast {
    private SableExhaustRaycast() {}

    @Nullable
    static UnaryOperator<Vec3> worldTransform(AssembledShipEntity ship) {
        if (!(Sable.HELPER.getContaining(ship) instanceof ClientSubLevel plot) || !plot.isFinalized()) {
            return null;
        }
        return plot.logicalPose()::transformPosition;
    }

    static BlockHitResult clip(ClientLevel level, ClipContext ray) {
        // Sable 2.0.6 uses vanilla traversal when projection is disabled.
        ((ClipContextExtension) ray).sable$setDoNotProject(true);
        return level.clip(ray);
    }
}
