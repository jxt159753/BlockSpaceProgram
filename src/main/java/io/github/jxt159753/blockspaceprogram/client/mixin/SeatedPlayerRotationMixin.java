package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.jxt159753.blockspaceprogram.client.SeatedPlayerRotation;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LocalPlayer.class)
abstract class SeatedPlayerRotationMixin {
    @WrapWithCondition(method = "tick", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;send(Lnet/minecraft/network/protocol/Packet;)V"))
    private boolean sendMountedRotation(ClientPacketListener listener, Packet<?> packet) {
        return !SeatedPlayerRotation.sendingUnalignedYaw((LocalPlayer) (Object) this);
    }
}
