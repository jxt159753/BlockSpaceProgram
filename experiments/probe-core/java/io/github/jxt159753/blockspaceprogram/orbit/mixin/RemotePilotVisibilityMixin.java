package io.github.jxt159753.blockspaceprogram.orbit.mixin;

import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.orbit.RemoteControlSession;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
abstract class RemotePilotVisibilityMixin {
    @Inject(method = "isInvisible", at = @At("HEAD"), cancellable = true)
    private void bspProbeCore$invisible(CallbackInfoReturnable<Boolean> cir) {
        if (bspProbeCore$isRemotePilot()) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "isInvisibleTo", at = @At("HEAD"), cancellable = true)
    private void bspProbeCore$invisibleToAll(Player observer, CallbackInfoReturnable<Boolean> cir) {
        if (bspProbeCore$isRemotePilot()) {
            cir.setReturnValue(true);
        }
    }

    @Unique
    private boolean bspProbeCore$isRemotePilot() {
        return (Object) this instanceof Player player && (RemoteControlSession.locked(player)
                || player.getVehicle() instanceof AssembledShipEntity ship && ship.isRemotePilot(player));
    }
}
