package io.github.jxt159753.blockspaceprogram.orbit.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.jxt159753.blockspaceprogram.orbit.RemoteControlSession;
import java.util.OptionalInt;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
abstract class RemotePilotPlayerMixin {
    @WrapOperation(method = "addAdditionalSaveData", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;hasExactlyOnePlayerPassenger()Z"))
    private boolean bspProbeCore$excludeRootVehicle(Entity root, Operation<Boolean> original) {
        return !RemoteControlSession.locked((ServerPlayer) (Object) this) && original.call(root);
    }

    @Inject(method = "openMenu", at = @At("HEAD"), cancellable = true)
    private void bspProbeCore$blockMenu(CallbackInfoReturnable<OptionalInt> cir) {
        if (RemoteControlSession.locked((ServerPlayer) (Object) this)) {
            cir.setReturnValue(OptionalInt.empty());
        }
    }
}
