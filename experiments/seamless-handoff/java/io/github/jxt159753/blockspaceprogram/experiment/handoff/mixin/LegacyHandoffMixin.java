package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import io.github.jxt159753.blockspaceprogram.assembly.AssemblyNetworking.Handoff;
import io.github.jxt159753.blockspaceprogram.client.HandoffClientTrace;
import io.github.jxt159753.blockspaceprogram.client.HandoffTransition;
import io.github.jxt159753.blockspaceprogram.client.LiveHandoff;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HandoffTransition.class)
abstract class LegacyHandoffMixin {
    @Inject(method = "receive", at = @At("HEAD"), cancellable = true)
    private static void bsp$start(Handoff marker, CallbackInfo callback) {
        HandoffClientTrace.begin(marker);
        if (LiveHandoff.begin(marker)) {
            callback.cancel();
        }
    }

    @Inject(method = "screen", at = @At("HEAD"), cancellable = true)
    private static void bsp$screen(boolean enteringOrbit, BooleanSupplier ready, ReceivingLevelScreen.Reason reason,
            CallbackInfoReturnable<ReceivingLevelScreen> callback) {
        var screen = LiveHandoff.screen(enteringOrbit, ready, reason);
        if (screen != null) {
            callback.setReturnValue(screen);
        }
    }
}
