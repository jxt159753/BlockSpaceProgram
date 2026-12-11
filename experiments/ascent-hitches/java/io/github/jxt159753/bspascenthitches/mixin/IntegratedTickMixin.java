package io.github.jxt159753.bspascenthitches.mixin;

import io.github.jxt159753.bspascenthitches.AscentHitches;
import io.github.jxt159753.bspascenthitches.AscentTrace;
import java.util.function.BooleanSupplier;
import net.minecraft.client.server.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(IntegratedServer.class)
abstract class IntegratedTickMixin {
    @Unique private AscentTrace ascentHitches$tickTrace;
    @Unique private long ascentHitches$tickStart;

    @Inject(method = "tickServer", at = @At("HEAD"))
    private void ascentHitches$startTick(BooleanSupplier hasTime, CallbackInfo callback) {
        ascentHitches$tickTrace = AscentHitches.active();
        ascentHitches$tickStart = System.nanoTime();
    }

    @Inject(method = "tickServer", at = @At("RETURN"))
    private void ascentHitches$endTick(BooleanSupplier hasTime, CallbackInfo callback) {
        long end = System.nanoTime();
        var trace = ascentHitches$tickTrace;
        if (trace != null && trace == AscentHitches.active()) {
            if (trace.finished(end)) {
                AscentHitches.stop();
            } else {
                trace.tick((IntegratedServer) (Object) this, ascentHitches$tickStart, end);
            }
        }
    }
}
