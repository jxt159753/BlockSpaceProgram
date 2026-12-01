package io.github.jxt159753.blockspaceprogram.experiment.batch.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.jxt159753.blockspaceprogram.experiment.batch.ShipBuildTrace;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(MinecraftServer.class)
abstract class ServerTickMixin {
    @WrapMethod(method = "tickServer")
    private void bsp$measureBuildTick(BooleanSupplier hasTimeLeft, Operation<Void> original) {
        ShipBuildTrace.startTick();
        long start = System.nanoTime();
        try {
            original.call(hasTimeLeft);
        } finally {
            ShipBuildTrace.finishTick((MinecraftServer) (Object) this, start);
        }
    }
}
