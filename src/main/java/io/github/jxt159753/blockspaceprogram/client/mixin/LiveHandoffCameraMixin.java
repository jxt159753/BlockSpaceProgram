package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.jxt159753.blockspaceprogram.client.LiveShipHandoff;
import io.github.jxt159753.blockspaceprogram.client.SableShipCamera;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
abstract class LiveHandoffCameraMixin {
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/Camera;setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V"))
    private void bsp$attachCamera(Camera camera, BlockGetter level, Entity entity, boolean detached, boolean mirrored,
            float tick, Operation<Void> original) {
        original.call(camera, level, entity, detached, mirrored, tick);
        var view = LiveShipHandoff.camera(camera, tick);
        if (view != null) {
            ((LiveShipHandoff.CameraPosition) camera).bsp$setHandoffPosition(view.position());
            var rotation = view.rotation();
            camera.rotation().set(rotation);
            rotation.transform(camera.getLookVector().set(0, 0, -1));
            rotation.transform(camera.getUpVector().set(0, 1, 0));
            rotation.transform(camera.getLeftVector().set(-1, 0, 0));
        }
    }

    @Mixin(MouseHandler.class)
    abstract static class Mouse {
        @WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target =
                "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
        private void bsp$turnCamera(LocalPlayer player, double yaw, double pitch, Operation<Void> original) {
            if (LiveShipHandoff.turn(yaw, pitch)
                    || ModList.get().isLoaded("sable") && SableShipCamera.turnOrbit(Minecraft.getInstance(), yaw, pitch)) {
                return;
            }
            original.call(player, yaw, pitch);
        }
    }

    @Mixin(LocalPlayer.class)
    abstract static class Player {
        @WrapOperation(method = "tick", at = @At(value = "INVOKE", target =
                "Lnet/minecraft/client/player/AbstractClientPlayer;tick()V"))
        private void bsp$holdSeatPosition(LocalPlayer player, Operation<Void> original) {
            // Sable's freeze check and the player's position packets still need the outer tick.
            if (!LiveShipHandoff.holdPlayer(player)) {
                original.call(player);
            }
        }
    }
}
