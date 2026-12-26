package io.github.jxt159753.blockspaceprogram.assembly.mixin;

import io.github.jxt159753.blockspaceprogram.assembly.SableHullInteractions;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class StandingHandoffMixin {
    @Shadow public ServerPlayer player;

    // Run on the server thread after Sable resolves plot coordinates, before vanilla checks the displacement.
    @ModifyVariable(method = "handleMovePlayer", argsOnly = true, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;updateAwaitingTeleport()Z"))
    private ServerboundMovePlayerPacket resolveStandingArrival(ServerboundMovePlayerPacket packet) {
        return ModList.get().isLoaded("sable") ? SableHullInteractions.resolveArrival(player, packet) : packet;
    }
}
