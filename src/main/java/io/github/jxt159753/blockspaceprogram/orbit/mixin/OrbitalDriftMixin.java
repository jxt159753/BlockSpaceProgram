package io.github.jxt159753.blockspaceprogram.orbit.mixin;

import io.github.jxt159753.blockspaceprogram.orbit.OrbitalRegion;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class OrbitalDriftMixin {
    @Shadow public ServerPlayer player;
    @Shadow private boolean clientIsFloating;

    @Inject(method = "tick", at = @At("HEAD"))
    private void bsp$allowOrbitalDrift(CallbackInfo ci) {
        if (clientIsFloating && OrbitalRegion.inSpace(player) && player.getAttributeValue(Attributes.GRAVITY) == 0) {
            clientIsFloating = false;
        }
    }
}
