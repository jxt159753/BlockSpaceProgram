package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.Handoff;
import io.github.jxt159753.blockspaceprogram.client.HandoffClientTrace;
import io.github.jxt159753.blockspaceprogram.client.HandoffTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HandoffTransition.class)
abstract class LegacyHandoffMixin {
    @Inject(method = "receive", at = @At("HEAD"))
    private static void bsp$start(Handoff marker, CallbackInfo callback) {
        HandoffClientTrace.begin(marker);
    }

}
