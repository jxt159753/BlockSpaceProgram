package io.github.jxt159753.blockspaceprogram.orbit.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.jxt159753.blockspaceprogram.orbit.RemoteControlSession;
import java.util.OptionalInt;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
abstract class RemotePilotPlayerMixin {
    @WrapOperation(method = "addAdditionalSaveData", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;hasExactlyOnePlayerPassenger()Z"))
    private boolean excludeRootVehicle(Entity root, Operation<Boolean> original) {
        return !RemoteControlSession.active((ServerPlayer) (Object) this) && original.call(root);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void discardSavedMount(CompoundTag data, CallbackInfo ci) {
        if (RemoteControlSession.active((ServerPlayer) (Object) this)) {
            data.remove("RootVehicle");
        }
    }

    @Inject(method = "openMenu", at = @At("HEAD"), cancellable = true)
    private void blockMenu(CallbackInfoReturnable<OptionalInt> cir) {
        if (RemoteControlSession.active((ServerPlayer) (Object) this)) {
            cir.setReturnValue(OptionalInt.empty());
        }
    }

    @Inject(method = "openHorseInventory", at = @At("HEAD"), cancellable = true)
    private void blockHorseInventory(CallbackInfo ci) {
        if (RemoteControlSession.active((ServerPlayer) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "drop(Z)Z", at = @At("HEAD"), cancellable = true)
    private void blockDrop(CallbackInfoReturnable<Boolean> cir) {
        if (RemoteControlSession.active((ServerPlayer) (Object) this)) {
            cir.setReturnValue(false);
        }
    }
}
