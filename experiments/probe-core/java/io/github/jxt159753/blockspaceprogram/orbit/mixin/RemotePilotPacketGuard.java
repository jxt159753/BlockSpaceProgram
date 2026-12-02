package io.github.jxt159753.blockspaceprogram.orbit.mixin;

import io.github.jxt159753.blockspaceprogram.orbit.RemoteControlSession;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class RemotePilotPacketGuard {
    @Unique private static final String MAIN_THREAD = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread("
            + "Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V";

    @Shadow public ServerPlayer player;
    @Shadow public void ackBlockChangesUpTo(int sequence) {
        throw new AssertionError();
    }

    @Inject(method = {"handleInteract", "handleContainerClick", "handleContainerButtonClick", "handlePlaceRecipe",
            "handleSetCreativeModeSlot", "handlePickItem", "handleSetCarriedItem"}, cancellable = true,
            at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER))
    private void bspProbeCore$blockInteraction(CallbackInfo ci) {
        if (RemoteControlSession.locked(player)) {
            player.containerMenu.sendAllDataToRemote();
            player.connection.send(new ClientboundSetCarriedItemPacket(player.getInventory().selected));
            ci.cancel();
        }
    }

    @Inject(method = "handlePlayerAction", cancellable = true,
            at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER))
    private void bspProbeCore$blockAction(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        if (RemoteControlSession.locked(player)) {
            if (packet.getSequence() >= 0) {
                ackBlockChangesUpTo(packet.getSequence());
            }
            player.containerMenu.sendAllDataToRemote();
            ci.cancel();
        }
    }

    @Inject(method = "handleUseItem", cancellable = true,
            at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER))
    private void bspProbeCore$blockUse(ServerboundUseItemPacket packet, CallbackInfo ci) {
        if (RemoteControlSession.locked(player)) {
            ackBlockChangesUpTo(packet.getSequence());
            ci.cancel();
        }
    }

    @Inject(method = "handleUseItemOn", cancellable = true,
            at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER))
    private void bspProbeCore$blockUseOn(ServerboundUseItemOnPacket packet, CallbackInfo ci) {
        if (RemoteControlSession.locked(player)) {
            ackBlockChangesUpTo(packet.getSequence());
            ci.cancel();
        }
    }

    @Inject(method = {"updateBookContents", "signBook"}, cancellable = true, at = @At("HEAD"))
    private void bspProbeCore$blockBookEdit(CallbackInfo ci) {
        if (RemoteControlSession.locked(player)) {
            ci.cancel();
        }
    }
}
