package io.github.jxt159753.blockspaceprogram.experiment.handoff.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService;
import io.github.jxt159753.blockspaceprogram.client.HandoffClientTrace;
import io.github.jxt159753.blockspaceprogram.client.LiveHandoff;
import java.io.File;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.server.Services;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
abstract class ClientLevelTraceMixin {
    @WrapMethod(method = "setLevel")
    private void bsp$measureSetLevel(ClientLevel level, ReceivingLevelScreen.Reason reason, Operation<Void> original) {
        long start = System.nanoTime();
        original.call(level, reason);
        if (HandoffClientTrace.tracks(level)) {
            HandoffClientTrace.duration("set_level_ms", start);
            HandoffClientTrace.note("level_set");
        }
        LiveHandoff.levelChanged(level);
    }

    @WrapOperation(method = "updateLevelInEngines", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/LevelRenderer;setLevel(Lnet/minecraft/client/multiplayer/ClientLevel;)V"))
    private void bsp$measureRenderer(LevelRenderer renderer, ClientLevel level, Operation<Void> original) {
        long start = System.nanoTime();
        original.call(renderer, level);
        if (level != null && HandoffClientTrace.tracks(level)) {
            HandoffClientTrace.duration("level_renderer_ms", start);
        }
    }

    @WrapOperation(method = "setLevel", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/Services;create(Lcom/mojang/authlib/yggdrasil/YggdrasilAuthenticationService;Ljava/io/File;)Lnet/minecraft/server/Services;"))
    private Services bsp$measureServices(YggdrasilAuthenticationService auth, File directory, Operation<Services> original,
            @Local(argsOnly = true) ClientLevel level) {
        long start = System.nanoTime();
        var services = original.call(auth, directory);
        if (HandoffClientTrace.tracks(level)) {
            HandoffClientTrace.duration("services_ms", start);
        }
        return services;
    }

    @WrapOperation(method = "updateScreenAndTick", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/Minecraft;runTick(Z)V"))
    private void bsp$skipGuiOnlyFrame(Minecraft game, boolean renderWorld, Operation<Void> original,
            @Local(argsOnly = true) Screen screen) {
        if (!LiveHandoff.isLoadingScreen(screen)) {
            original.call(game, renderWorld);
        }
    }

    @WrapOperation(method = "updateScreenAndTick", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/sounds/SoundManager;stop()V"))
    private void bsp$keepEngineLoops(SoundManager sounds, Operation<Void> original, @Local(argsOnly = true) Screen screen) {
        if (LiveHandoff.isLoadingScreen(screen)) {
            LiveHandoff.stopOtherSounds(sounds);
        } else {
            original.call(sounds);
        }
    }

    @WrapOperation(method = "setScreen", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/MouseHandler;releaseMouse()V"))
    private void bsp$keepMouseGrabbed(MouseHandler mouse, Operation<Void> original) {
        if (!LiveHandoff.isLoadingScreen(Minecraft.getInstance().screen)) {
            original.call(mouse);
        }
    }

    @WrapOperation(method = "setScreen", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/KeyMapping;releaseAll()V"))
    private void bsp$keepHeldInputs(Operation<Void> original) {
        if (!LiveHandoff.isLoadingScreen(Minecraft.getInstance().screen)) {
            original.call();
        }
    }
}
