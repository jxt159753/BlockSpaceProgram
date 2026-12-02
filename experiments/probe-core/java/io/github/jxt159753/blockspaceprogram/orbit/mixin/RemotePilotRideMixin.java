package io.github.jxt159753.blockspaceprogram.orbit.mixin;

import io.github.jxt159753.blockspaceprogram.orbit.RemoteControlSession;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
abstract class RemotePilotRideMixin {
    @Shadow protected abstract boolean wantsToStopRiding();

    @Inject(method = "rideTick", at = @At("HEAD"), cancellable = true)
    private void bspProbeCore$returnFromSeat(CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player && wantsToStopRiding()
                && RemoteControlSession.endFromSeat(player)) {
            player.setShiftKeyDown(false);
            ci.cancel();
        }
    }
}
