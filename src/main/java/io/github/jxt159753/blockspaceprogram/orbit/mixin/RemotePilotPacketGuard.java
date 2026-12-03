package io.github.jxt159753.blockspaceprogram.orbit.mixin;

import io.github.jxt159753.blockspaceprogram.orbit.RemoteControlSession;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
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

    @Shadow public abstract void ackBlockChangesUpTo(int sequence);

    @Inject(method = "handleInteract", cancellable = true,
            at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER))
    private void blockEntityInteraction(ServerboundInteractPacket packet, CallbackInfo ci) {
        if (RemoteControlSession.active(player) || RemoteControlSession.active(packet.getTarget(player.serverLevel()))) {
            ci.cancel();
        }
    }

    @Inject(method = {"handleContainerClick", "handleContainerButtonClick", "handleContainerSlotStateChanged",
            "handlePlaceRecipe", "handleSetCreativeModeSlot", "handlePickItem", "handleSetCarriedItem",
            "handleRenameItem", "handleSelectTrade", "handleSetBeacon"}, cancellable = true,
            at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER))
    private void blockInventoryChange(CallbackInfo ci) {
        if (RemoteControlSession.active(player)) {
            player.containerMenu.sendAllDataToRemote();
            player.connection.send(new ClientboundSetCarriedItemPacket(player.getInventory().selected));
            ci.cancel();
        }
    }

    @Inject(method = "handlePlayerAction", cancellable = true,
            at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER))
    private void blockAction(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        if (RemoteControlSession.active(player)) {
            if (packet.getSequence() >= 0) {
                ackBlockChangesUpTo(packet.getSequence());
            }
            ci.cancel();
        }
    }

    @Inject(method = "handleUseItem", cancellable = true,
            at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER))
    private void blockUse(ServerboundUseItemPacket packet, CallbackInfo ci) {
        if (RemoteControlSession.active(player)) {
            ackBlockChangesUpTo(packet.getSequence());
            ci.cancel();
        }
    }

    @Inject(method = "handleUseItemOn", cancellable = true,
            at = @At(value = "INVOKE", target = MAIN_THREAD, shift = At.Shift.AFTER))
    private void blockUseOn(ServerboundUseItemOnPacket packet, CallbackInfo ci) {
        if (RemoteControlSession.active(player)) {
            ackBlockChangesUpTo(packet.getSequence());
            ci.cancel();
        }
    }

    @Inject(method = {"updateBookContents", "signBook", "updateSignText"}, at = @At("HEAD"), cancellable = true)
    private void blockTextEdits(CallbackInfo ci) {
        if (RemoteControlSession.active(player)) {
            ci.cancel();
        }
    }
}
