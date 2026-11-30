package io.github.jxt159753.blockspaceprogram.assembly.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
abstract class PlayerRideMixin {
    @WrapOperation(method = "rideTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;stopRiding()V"))
    private void dismountHullSeat(Player rider, Operation<Void> original) {
        if (rider instanceof ServerPlayer player && player.getVehicle() instanceof AssembledShipEntity ship
                && ship.tryDismountFromHull(player, () -> original.call(rider))) {
            return;
        }
        original.call(rider);
    }
}
