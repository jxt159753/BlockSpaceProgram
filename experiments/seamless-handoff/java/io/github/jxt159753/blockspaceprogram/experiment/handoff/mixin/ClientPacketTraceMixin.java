package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import io.github.jxt159753.blockspaceprogram.client.HandoffClientTrace;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class ClientPacketTraceMixin {
    @Inject(method = "handleRespawn", at = @At(value = "INVOKE", shift = At.Shift.AFTER, target =
            "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V"))
    private void bsp$respawn(CallbackInfo callback) {
        HandoffClientTrace.note("respawn");
    }
}
