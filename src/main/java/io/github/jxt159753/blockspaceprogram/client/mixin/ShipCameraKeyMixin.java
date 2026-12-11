package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import io.github.jxt159753.blockspaceprogram.client.SableShipCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class ShipCameraKeyMixin {
    @ModifyExpressionValue(method = "handleKeybinds",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;consumeClick()Z", ordinal = 0),
            slice = @Slice(from = @At(value = "FIELD",
                    target = "Lnet/minecraft/client/Options;keyTogglePerspective:Lnet/minecraft/client/KeyMapping;")))
    private boolean blockspaceprogram$cycleShipCamera(boolean perspectiveClick,
            @Share("restorePlayerLook") LocalRef<Runnable> restorePlayerLook) {
        if (!ModList.get().isLoaded("sable")) {
            return perspectiveClick;
        }
        var game = (Minecraft) (Object) this;
        boolean cycling = SableShipCamera.cyclePerspective(game, perspectiveClick);
        if (cycling && SableShipCamera.usesShipView(game) && game.getCameraEntity() == game.player) {
            restorePlayerLook.set(blockspaceprogram$capturePlayerLook(game.player));
        }
        return cycling;
    }

    @Inject(method = "handleKeybinds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;needsUpdate()V", ordinal = 0))
    private void blockspaceprogram$restorePlayerLook(CallbackInfo ci,
            @Share("restorePlayerLook") LocalRef<Runnable> restorePlayerLook) {
        var restore = restorePlayerLook.get();
        if (restore != null) {
            restore.run();
            restorePlayerLook.set(null);
        }
    }

    @Unique
    private static Runnable blockspaceprogram$capturePlayerLook(LocalPlayer player) {
        // Sable changes the player's look when switching between world and ship camera frames.
        // Our camera already changes frames independently, so keep the player's own angles.
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        float headYaw = player.getYHeadRot();
        float bodyYaw = player.yBodyRot;
        float oldYaw = player.yRotO;
        float oldPitch = player.xRotO;
        float oldHeadYaw = player.yHeadRotO;
        float oldBodyYaw = player.yBodyRotO;
        return () -> {
            player.setYRot(yaw);
            player.setXRot(pitch);
            player.setYHeadRot(headYaw);
            player.setYBodyRot(bodyYaw);
            player.yRotO = oldYaw;
            player.xRotO = oldPitch;
            player.yHeadRotO = oldHeadYaw;
            player.yBodyRotO = oldBodyYaw;
        };
    }
}
