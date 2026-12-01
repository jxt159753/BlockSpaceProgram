package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.jxt159753.blockspaceprogram.experiment.handoff.HandoffServerTrace;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(MinecraftServer.class)
abstract class ServerTickTraceMixin {
    @WrapMethod(method = "tickServer")
    private void bsp$measureHandoffTick(BooleanSupplier hasTimeLeft, Operation<Void> original) {
        long start = System.nanoTime();
        try {
            original.call(hasTimeLeft);
        } finally {
            HandoffServerTrace.finishTick(start);
        }
    }
}
