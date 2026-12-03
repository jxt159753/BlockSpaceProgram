package io.github.jxt159753.blockspaceprogram.orbit.mixin;

import io.github.jxt159753.blockspaceprogram.orbit.RemoteControlSession;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
abstract class RemotePilotVisibilityMixin {
    @Inject(method = {"isInvisible", "isInvisibleTo"}, at = @At("HEAD"), cancellable = true)
    private void hideRemotePilot(CallbackInfoReturnable<Boolean> cir) {
        if (RemoteControlSession.active((Entity) (Object) this)) {
            cir.setReturnValue(true);
        }
    }
}
