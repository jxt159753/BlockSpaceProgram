package io.github.jxt159753.blockspaceprogram.client.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.jxt159753.blockspaceprogram.client.LiveShipHandoff;
import io.github.jxt159753.blockspaceprogram.client.ShipSoundClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class LiveHandoffLevelMixin {
    @Inject(method = "setLevel", at = @At("HEAD"))
    private void bsp$prepareHandoff(ClientLevel level, ReceivingLevelScreen.Reason reason, CallbackInfo callback) {
        LiveShipHandoff.beforeLevelChange(level);
    }

    @Inject(method = "setLevel", at = @At("RETURN"))
    private void bsp$setHandoffSky(ClientLevel level, ReceivingLevelScreen.Reason reason, CallbackInfo callback) {
        LiveShipHandoff.afterLevelChange(level);
    }

    @WrapOperation(method = "updateScreenAndTick", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/Minecraft;runTick(Z)V"))
    private void bsp$skipGuiOnlyFrame(Minecraft game, boolean renderWorld, Operation<Void> original,
            @Local(argsOnly = true) Screen screen) {
        if (!LiveShipHandoff.transparent(screen)) {
            original.call(game, renderWorld);
        }
    }

    @WrapOperation(method = "setScreen", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/MouseHandler;releaseMouse()V"))
    private void bsp$keepMouseGrabbed(MouseHandler mouse, Operation<Void> original) {
        if (!LiveShipHandoff.transparent(Minecraft.getInstance().screen)) {
            original.call(mouse);
        }
    }

    @WrapOperation(method = "updateScreenAndTick", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/sounds/SoundManager;stop()V"))
    private void bsp$keepHandoffSounds(SoundManager sounds, Operation<Void> original, @Local(argsOnly = true) Screen screen) {
        if (LiveShipHandoff.transparent(screen)) {
            ShipSoundClient.resetForHandoff(() -> original.call(sounds));
        } else {
            original.call(sounds);
        }
    }

    @Mixin(ClientPacketListener.class)
    abstract static class Respawn {
        @WrapWithCondition(method = "handleRespawn", at = @At(value = "INVOKE", target =
                "Lnet/minecraft/client/sounds/MusicManager;stopPlaying()V"))
        private boolean bsp$shouldStopMusic(MusicManager music) {
            return !LiveShipHandoff.transparent(Minecraft.getInstance().screen);
        }
    }
}
