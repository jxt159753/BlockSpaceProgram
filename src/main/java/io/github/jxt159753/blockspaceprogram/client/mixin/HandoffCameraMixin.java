package io.github.jxt159753.blockspaceprogram.client.mixin;

import io.github.jxt159753.blockspaceprogram.client.HandoffTransition;
import io.github.jxt159753.blockspaceprogram.client.LiveShipHandoff;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class HandoffCameraMixin implements LiveShipHandoff.CameraPosition {
    @Shadow protected abstract void setPosition(Vec3 position);

    @Override
    public void bsp$setHandoffPosition(Vec3 position) {
        setPosition(position);
    }

    @Inject(method = "setup", at = @At("RETURN"))
    private void bsp$restoreHandoffPosition(BlockGetter level, Entity entity, boolean detached, boolean mirrored,
            float partialTick, CallbackInfo ci) {
        Vec3 position = HandoffTransition.cameraPosition((Camera) (Object) this);
        if (position != null) {
            setPosition(position);
        }
    }
}
