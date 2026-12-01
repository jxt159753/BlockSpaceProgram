package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.jxt159753.blockspaceprogram.client.LiveHandoff;
import net.minecraft.client.Camera;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
abstract class GameCameraMixin {
    @WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/Camera;setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V"))
    private void bsp$setupCamera(Camera camera, BlockGetter level, Entity entity, boolean detached, boolean mirrored,
            float partialTick, Operation<Void> original) {
        original.call(camera, level, entity, detached, mirrored, partialTick);
        LiveHandoff.setupCamera(camera, partialTick);
    }

    @Mixin(MouseHandler.class)
    abstract static class MouseMixin {
        @WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target =
                "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
        private void bsp$turn(LocalPlayer player, double yaw, double pitch, Operation<Void> original) {
            if (!LiveHandoff.turn(yaw, pitch)) {
                original.call(player, yaw, pitch);
            }
        }
    }
}
