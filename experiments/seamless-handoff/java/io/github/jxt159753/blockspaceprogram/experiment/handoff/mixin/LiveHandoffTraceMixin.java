package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.LiveHandoff;
import io.github.jxt159753.blockspaceprogram.client.HandoffClientTrace;
import io.github.jxt159753.blockspaceprogram.client.LiveShipHandoff;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LiveShipHandoff.class)
abstract class LiveHandoffTraceMixin {
    @Inject(method = "receive", at = @At("RETURN"))
    private static void bsp$traceLiveMarker(LiveHandoff payload, CallbackInfoReturnable<Boolean> callback) {
        if (callback.getReturnValue()) {
            HandoffClientTrace.begin(payload.marker());
        }
    }

    @WrapOperation(method = "camera", at = @At(value = "INVOKE", target =
            "Lio/github/jxt159753/blockspaceprogram/client/SableShipCamera;handoffReady(Lnet/minecraft/client/Minecraft;Lio/github/jxt159753/blockspaceprogram/assembly/AssembledShipEntity;Z)Z"))
    private static boolean bsp$delayMatch(Minecraft game, AssembledShipEntity ship, boolean seated,
            Operation<Boolean> original) {
        return HandoffClientTrace.releaseFixtureHold() && original.call(game, ship, seated);
    }
}
