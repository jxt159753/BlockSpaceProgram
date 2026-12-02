package io.github.jxt159753.bspascenthitches.mixin;

import io.github.jxt159753.bspascenthitches.AscentHitches;
import io.github.jxt159753.bspascenthitches.AscentTrace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class ClientFrameMixin {
    @Shadow public ClientLevel level;
    @Unique private AscentTrace ascentHitches$previousTrace;
    @Unique private long ascentHitches$frameStart;
    @Unique private boolean ascentHitches$changedDimension;

    @Inject(method = "runTick", at = @At("HEAD"))
    private void ascentHitches$nextFrame(boolean tick, CallbackInfo callback) {
        var trace = AscentHitches.active();
        long now = System.nanoTime();
        if (trace != null) {
            if (trace == ascentHitches$previousTrace) {
                trace.frame(ascentHitches$frameStart, now, ascentHitches$changedDimension);
            } else {
                trace.beginFrames();
            }
        }
        ascentHitches$previousTrace = trace;
        ascentHitches$frameStart = now;
        ascentHitches$changedDimension = false;
    }

    @Inject(method = "setLevel", at = @At("HEAD"))
    private void ascentHitches$changingDimension(ClientLevel next, ReceivingLevelScreen.Reason reason,
            CallbackInfo callback) {
        if (level != null && next != null && !level.dimension().equals(next.dimension())) {
            ascentHitches$changedDimension = true;
        }
    }
}
