package io.github.jxt159753.blockspaceprogram.experiment.batch.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.jxt159753.blockspaceprogram.assembly.AssembledShipEntity;
import io.github.jxt159753.blockspaceprogram.assembly.SableShipFlight;
import io.github.jxt159753.blockspaceprogram.experiment.batch.ShipBuildTrace;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SableShipFlight.class, remap = false)
abstract class SableShipFlightMixin {
    @Inject(method = "spawn", at = @At(value = "INVOKE",
            target = "Lio/github/jxt159753/blockspaceprogram/collision/ShipCollisionBody;"
                    + "spawn(Lnet/minecraft/server/level/ServerLevel;Ljava/lang/String;Ljava/util/Map;Ljava/util/Map;"
                    + "Ljava/util/List;Lorg/joml/Vector3dc;Lorg/joml/Quaterniondc;)"
                    + "Lio/github/jxt159753/blockspaceprogram/collision/ShipCollisionBody;"))
    private static void bsp$selectEntryBody(CallbackInfoReturnable<SableShipFlight> callback,
            @Local(argsOnly = true) AssembledShipEntity ship, @Local(argsOnly = true) ServerLevel level) {
        // The replacement has the source ship's UUID. Select its body at the direct spawn call.
        ShipBuildTrace.selectBody(ship.getUUID(), level);
    }
}
