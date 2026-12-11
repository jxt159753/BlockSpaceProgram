package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import io.github.jxt159753.blockspaceprogram.client.HandoffTransition;
import io.github.jxt159753.blockspaceprogram.client.LiveShipHandoff;
import io.github.jxt159753.blockspaceprogram.client.SableShipCamera;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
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

    @WrapOperation(method = "setup", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/Camera;move(FFF)V"))
    private void bsp$orbitPosition(Camera camera, float distance, float dy, float dz, Operation<Void> original,
            @Share("orbitPosition") LocalRef<Vec3> orbitPosition) {
        if (ModList.get().isLoaded("sable") && SableShipCamera.positionsOrbit(camera)) {
            // Sable has set the center and clipped the zoom along the rotation from ComputeCameraAngles.
            orbitPosition.set(camera.getPosition().add(new Vec3(camera.getLookVector()).scale(distance)));
        } else {
            original.call(camera, distance, dy, dz);
        }
    }

    @Inject(method = "setup", at = @At("RETURN"))
    private void bsp$restoreHandoffPosition(BlockGetter level, Entity entity, boolean detached, boolean mirrored,
            float partialTick, CallbackInfo ci, @Share("orbitPosition") LocalRef<Vec3> orbitPosition) {
        Camera camera = (Camera) (Object) this;
        Vec3 orbit = ModList.get().isLoaded("sable") ? SableShipCamera.proxyOrbitPosition(camera) : null;
        if (orbit == null) {
            orbit = orbitPosition.get();
        }
        if (orbit != null) {
            setPosition(orbit);
        }
        Vec3 position = HandoffTransition.cameraPosition(camera);
        if (position != null) {
            setPosition(position);
        }
    }
}
